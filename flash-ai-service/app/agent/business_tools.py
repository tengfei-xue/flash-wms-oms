"""
Agent 业务工具层：把 WMS / OMS 的真实写接口封装为可调用工具。

与"把接口包一层"的区别在于：每个工具都带**执行保障**——
  1) 前置状态校验：动作只在该订单/库存处于合法状态时执行，挡掉幻觉误调用
  2) 幂等键：同一动作重复调用只生效一次
  3) 执行后回查：不信接口返回 200，必须回查业务状态确认真的变了

这三层是 Agent 能安全写业务的前提，也是与"生成建议"的本质区别。
"""

from __future__ import annotations

import logging
import hashlib
import json
from contextvars import ContextVar
import uuid
from collections import Counter
from dataclasses import dataclass
from typing import Any

from app.clients.base import get_auth_headers, get_http_client
from app.core.config import settings
from app.core.exceptions import DownstreamError
from app.agent.fulfillment_cards import PAYMENT_WINDOW_MINUTES
from app.agent import order_reader

logger = logging.getLogger(__name__)
active_action = ContextVar("active_action", default=None)


@dataclass
class ToolResult:
    """工具执行结果"""

    ok: bool
    action: str
    detail: str = ""
    data: dict[str, Any] | None = None

    def to_dict(self) -> dict[str, Any]:
        return {"ok": self.ok, "action": self.action, "detail": self.detail, "data": self.data or {}}


def unknown(action: str, detail: str) -> ToolResult:
    return ToolResult(False, action, detail, {"verified": None, "status": "UNKNOWN"})


def _rows(resp, label: str) -> list[dict[str, Any]]:
    if resp.status_code != 200:
        raise DownstreamError("wms", f"{label} HTTP {resp.status_code}")
    body = resp.json()
    rows = body.get("data")
    if body.get("code") != 200 or not isinstance(rows, list) or not all(isinstance(row, dict) for row in rows):
        raise DownstreamError("wms", f"{label}失败或数据格式异常")
    return rows


def _targets(rows):
    return Counter((row.get("id"), row.get("reserveNo"), row.get("warehouseId"),
                    row["skuCode"], int(row["reserveQty"])) for row in rows)


def reserve_fingerprint(rows) -> str:
    identities = sorted(json.dumps(key, ensure_ascii=False) for key in _targets(rows).elements())
    return hashlib.sha256(json.dumps(identities).encode()).hexdigest()


# ------------------------------------------------------------------ 只读工具
async def tool_query_order(order_no: str) -> dict[str, Any]:
    """查询订单详情（只读）"""
    client = get_http_client()
    url = f"{settings.flash_oms_base_url.rstrip('/')}/orders/{order_no}"
    resp = await client.get(url, headers=await get_auth_headers())
    if resp.status_code != 200:
        raise DownstreamError("oms", f"查订单 HTTP {resp.status_code}")
    body = resp.json()
    if body.get("code") != 200:
        raise DownstreamError("oms", body.get("message", "查订单失败"))
    return body.get("data") or {}


async def tool_query_inventory(warehouse_id: int, sku_code: str) -> dict[str, Any]:
    """查询单 SKU 库存（只读）"""
    client = get_http_client()
    url = f"{settings.flash_wms_base_url.rstrip('/')}/inventory/stats"
    resp = await client.get(url, headers=await get_auth_headers())
    items = _rows(resp, "查库存")
    for item in items:
        if item.get("skuCode") == sku_code and int(item.get("warehouseId") or 0) == int(warehouse_id):
            return item
    return {}


async def tool_query_reserve(order_no: str) -> list[dict[str, Any]]:
    """查询订单的预占记录（只读），用于执行前后状态核对"""
    client = get_http_client()
    url = f"{settings.flash_wms_base_url.rstrip('/')}/inventory/reserve/order/{order_no}"
    resp = await client.get(url, headers=await get_auth_headers())
    return _rows(resp, "查预占")


# ------------------------------------------------------------------ 一致性校验
async def _check_release_consistency(
    order_no: str, locked: list[dict[str, Any]], warehouse_id: int | None
) -> str | None:
    """
    释放前的一致性校验：确认库存表 locked_qty 足以承接本次释放。

    Returns:
        None 表示校验通过；否则返回拒绝原因。
    """
    if not locked:
        return None
    try:
        client = get_http_client()
        url = f"{settings.flash_wms_base_url.rstrip('/')}/inventory/stats"
        resp = await client.get(url, headers=await get_auth_headers())
        items = _rows(resp, "查库存")
    except Exception:
        return "库存统计不可用，拒绝自动释放"

    # 按 SKU 汇总待释放量
    need: dict[str, int] = {}
    for r in locked:
        sku = str(r.get("skuCode") or "")
        qty = int(r.get("reserveQty") or 0)
        if not sku or qty <= 0 or warehouse_id is None or r.get("warehouseId", warehouse_id) != warehouse_id:
            return "预占数量、SKU 或仓库异常"
        need[sku] = need.get(sku, 0) + qty

    for sku, qty in need.items():
        for item in items:
            if item.get("skuCode") != sku:
                continue
            if warehouse_id is not None and int(item.get("warehouseId") or 0) != int(warehouse_id):
                continue
            locked_qty = int(item.get("lockedQty") or 0)
            if locked_qty < qty:
                return (
                    f"SKU {sku} 当前 lockedQty={locked_qty} 小于待释放 {qty}，"
                    f"库存与预占记录不一致（疑似库存被重置），拒绝释放以避免账实错乱"
                )
            break
        else:
            return f"未找到对应库存：{sku}"
    return None



# ------------------------------------------------------------------ 写工具
async def tool_release_reserve(order_no: str, reason: str = "Agent 自动释放僵死预占") -> ToolResult:
    """
    释放订单的库存预占（L1 自动执行）。

    执行保障：
      - 前置校验一：订单必须处于待支付且已超支付窗口，否则拒绝执行
      - 前置校验二：库存 lockedQty 必须足以承接本次释放（防账实错乱）
      - 幂等：WMS 侧 flash:stock:release:done:{orderNo} 保证重复调用只回加一次
      - 后置回查：释放后重新查询预占状态，确认已变为 RELEASED
    """
    # --- 前置状态校验 ---
    try:
        order = await tool_query_order(order_no)
    except DownstreamError as exc:
        return ToolResult(False, "RELEASE_RESERVE", f"前置校验失败：查单异常 {exc.message}")

    status = str(order.get("status") or "").upper()
    if status not in ("PENDING_PAYMENT",):
        return ToolResult(
            False, "RELEASE_RESERVE",
            f"前置校验拒绝：订单状态为 {status}，仅 PENDING_PAYMENT 可释放预占",
        )

    # 确认确实存在 LOCKED 预占，避免对已释放订单重复操作
    try:
        reserves = await tool_query_reserve(order_no)
    except Exception as exc:
        return ToolResult(False, "RELEASE_RESERVE", f"前置校验失败：查预占异常 {exc}")
    locked = [r for r in reserves if str(r.get("reserveStatus") or "").upper() == "LOCKED"]
    if reserves and all(row.get("reserveStatus") == "RELEASED" for row in reserves):
        return ToolResult(True, "RELEASE_RESERVE", "预占已是释放态，幂等跳过（无需重复执行）", {"skipped": True})

    try:
        snapshot = await order_reader.fetch_order_detail_with_age(order_no)
        if (snapshot.get("orderStatus") != "PENDING_PAYMENT" or order.get("payStatus", 0) != 0
                or snapshot.get("ageMinutes", 0) < PAYMENT_WINDOW_MINUTES):
            return ToolResult(False, "RELEASE_RESERVE", "前置校验拒绝：未超过支付窗口或订单状态已变化")
    except Exception as exc:
        return ToolResult(False, "RELEASE_RESERVE", f"无法确认支付窗口：{exc}")
    if not locked or any(row.get("reserveStatus") not in ("LOCKED", "RELEASED") for row in reserves):
        return ToolResult(False, "RELEASE_RESERVE", "前置校验拒绝：预占缺失或状态冲突")

    # --- 库存一致性前置校验：锁定量必须 >= 待释放量，否则拒绝执行 ---
    # 场景：库存被外部重置（如压测前手工清账）但预占记录未同步衰减，
    # 此时释放会把 locked_qty 打成负数，破坏三账。必须在写前拦住。
    warehouse_id = order.get("warehouseId")
    try:
        consistency_issue = await _check_release_consistency(order_no, locked, warehouse_id)
    except (TypeError, ValueError):
        consistency_issue = "库存字段格式异常"
    if consistency_issue:
        return ToolResult(
            False, "RELEASE_RESERVE",
            f"前置校验拒绝：{consistency_issue}",
            {"rejected": True, "reason": consistency_issue},
        )

    # --- 执行 ---
    client = get_http_client()
    url = f"{settings.flash_wms_base_url.rstrip('/')}/inventory/release"
    if active_action.get():
        from app.repositories.agent_action_repo import save_release_target
        await save_release_target(active_action.get(), reserve_fingerprint(reserves))
    response = await _submit(client, url, {"orderNo": order_no, "reason": reason}, "RELEASE_RESERVE")
    if isinstance(response, ToolResult):
        return response

    # --- 后置回查：不信 200，必须确认状态真的变了 ---
    try:
        after = await tool_query_reserve(order_no)
        still_locked = [r for r in after if str(r.get("reserveStatus") or "").upper() == "LOCKED"]
        if after and still_locked:
            return ToolResult(
                False, "RELEASE_RESERVE",
                "执行返回成功但回查仍有 LOCKED 预占，判定未生效",
                {"verified": False, "stillLocked": len(still_locked)},
            )
        if not after or not all(row.get("reserveStatus") == "RELEASED" for row in after) or _targets(locked) - _targets(after):
            return unknown("RELEASE_RESERVE", "释放已提交，但目标预占缺失或状态冲突，需复核")
    except Exception as exc:
        logger.warning("释放已提交，但回查失败，判定 UNKNOWN，订单 %s: %s", order_no, exc)
        return ToolResult(
            False, "RELEASE_RESERVE",
            "释放已提交，但回查失败，结果未知，需上层复核",
            {"verified": None, "status": "UNKNOWN"},
        )

    qty = response.get("releasedQty")
    if qty == 0:
        return ToolResult(True, "RELEASE_RESERVE", "其他请求已释放", {"skipped": True, "releasedQty": 0})
    return ToolResult(True, "RELEASE_RESERVE", "预占已释放并回查确认",
                      {"verified": True, "releasedQty": qty if type(qty) is int and qty > 0 else 0})


async def _submit(client, url: str, payload: dict, action: str) -> dict | ToolResult:
    try:
        headers = await get_auth_headers()
    except Exception as exc:
        return ToolResult(False, action, f"请求未发送：{exc}")
    try:
        resp = await client.post(url, json=payload, headers=headers)
        if resp.status_code != 200:
            return unknown(action, f"提交结果不确定：HTTP {resp.status_code}")
        body = resp.json()
        if not isinstance(body.get("code"), int):
            return unknown(action, "写入响应缺少业务状态")
        if body["code"] in (500, 1014):
            return unknown(action, "下游执行结果不确定，需复核")
        if body["code"] != 200:
            return ToolResult(False, action, f"业务失败：{body.get('message')}")
        quantity = resp.headers.get("X-Released-Qty")
        return {"releasedQty": int(quantity)} if isinstance(quantity, str) and quantity.isdecimal() else {}
    except Exception as exc:
        return unknown(action, f"提交结果不确定：{type(exc).__name__}")


async def delivery_verified(order_no: str) -> bool:
    order = await tool_query_order(order_no)
    if order.get("status") not in ("DELIVERING", "SIGNED"):
        return False
    rows = await tool_query_reserve(order_no)
    return bool(rows) and all(row.get("reserveStatus") == "DEDUCTED" for row in rows)


async def tool_retry_deliver(order_no: str) -> ToolResult:
    """
    重试配送（L2 策略校验后执行）。

    约束：仅 DELIVER_EXCEPTIONAL / DELIVERING 状态可重试，
    且必须确认预占已转为 DEDUCTED（已出库），避免对未出库订单误触发。
    """
    try:
        order = await tool_query_order(order_no)
    except DownstreamError as exc:
        return ToolResult(False, "RETRY_DELIVER", f"前置校验失败：{exc.message}")

    status = str(order.get("status") or "").upper()
    if status not in ("DELIVER_EXCEPTIONAL", "DELIVERING"):
        return ToolResult(
            False, "RETRY_DELIVER",
            f"前置校验拒绝：订单状态为 {status}，仅配送异常/配送中可重试",
        )

    if status == "DELIVER_EXCEPTIONAL":
        url = f"{settings.flash_oms_base_url.rstrip('/')}/orders/{order_no}/deliver"
        response = await _submit(get_http_client(), url, {}, "RETRY_DELIVER")
        if isinstance(response, ToolResult):
            return response
    try:
        if not await delivery_verified(order_no):
            return unknown("RETRY_DELIVER", "配送与出库状态未能确认，需复核")
    except Exception as exc:
        return unknown("RETRY_DELIVER", f"配送回查异常，需复核：{exc}")
    if status == "DELIVERING":
        return ToolResult(True, "RETRY_DELIVER", "已在配送中", {"skipped": True, "verified": True})

    return ToolResult(True, "RETRY_DELIVER", "配送已重试并回查确认", {"verified": True})


# 动作名 → 工具函数映射（供 Agent 调度）
ACTION_TOOLS = {
    "RELEASE_RESERVE": tool_release_reserve,
    "RETRY_DELIVER": tool_retry_deliver,
}


# ------------------------------------------------------------------ 补货任务
async def create_replenishment_task(
    warehouse_id: int,
    sku_code: str,
    suggested_qty: int,
    current_qty: int = 0,
    risk_level: str = "WARNING",
    reason: str = "",
    trace_id: str = "",
) -> ToolResult:
    """
    创建补货任务（真实落库，非文字建议）。

    执行保障：
      - 数量校验：建议补货量必须 > 0
      - 幂等：同一 (warehouse, sku) 若已有 PENDING 任务则复用，不重复创建
      - 后置回查：写入后查回记录确认存在
    """
    if suggested_qty <= 0:
        return ToolResult(False, "CREATE_REPLENISHMENT",
                          f"建议补货量必须大于 0，实际 {suggested_qty}")

    from app.clients.mysql_client import get_mysql_pool

    pool = get_mysql_pool()
    try:
        async with pool.acquire() as conn:
            async with conn.cursor() as cur:
                # 幂等：同仓同 SKU 已有待处理任务则复用
                await cur.execute(
                    """
                    SELECT task_no, suggested_qty FROM wms_replenishment_task
                    WHERE warehouse_id=%s AND sku_code=%s AND status='PENDING' AND deleted=0
                    LIMIT 1
                    """,
                    (warehouse_id, sku_code),
                )
                exist = await cur.fetchone()
                if exist:
                    task_no, qty = exist[0], exist[1]
                    return ToolResult(
                        True, "CREATE_REPLENISHMENT",
                        f"已存在待处理补货任务 {task_no}（建议量 {qty}），幂等复用",
                        {"taskNo": task_no, "suggestedQty": qty, "reused": True},
                    )

                task_no = "RPL" + uuid.uuid4().hex[:16].upper()
                await cur.execute(
                    """
                    INSERT INTO wms_replenishment_task
                    (task_no, warehouse_id, sku_id, sku_code, suggested_qty,
                     current_qty, risk_level, source, status, reason, trace_id)
                    VALUES (%s,%s,%s,%s,%s,%s,%s,'AGENT','PENDING',%s,%s)
                    ON DUPLICATE KEY UPDATE task_no=task_no
                    """,
                    (task_no, warehouse_id, None, sku_code, suggested_qty,
                     current_qty, risk_level, (reason or "")[:512], trace_id or None),
                )
                # 后置回查
                await cur.execute(
                    "SELECT task_no, status, suggested_qty FROM wms_replenishment_task "
                    "WHERE warehouse_id=%s AND sku_code=%s AND status='PENDING' AND deleted=0",
                    (warehouse_id, sku_code),
                )
                back = await cur.fetchone()
                if not back:
                    return unknown("CREATE_REPLENISHMENT", "写入后回查未找到记录，需复核")
                if back[0] != task_no:
                    return ToolResult(True, "CREATE_REPLENISHMENT", "并发补货任务已存在，幂等复用",
                                      {"taskNo": back[0], "suggestedQty": back[2], "reused": True})
                return ToolResult(
                    True, "CREATE_REPLENISHMENT",
                    f"已创建补货任务 {back[0]}（状态 {back[1]}，建议补 {suggested_qty} 件）",
                    {"taskNo": back[0], "status": back[1],
                     "suggestedQty": suggested_qty, "verified": True},
                )
    except Exception as exc:
        logger.warning("创建补货任务失败: %s", exc)
        return unknown("CREATE_REPLENISHMENT", f"补货落库异常，需复核：{type(exc).__name__}")


async def execute_action(action: str, order_no: str, reason: str = "") -> ToolResult:
    """统一执行入口：根据动作名分发到具体工具"""
    fn = ACTION_TOOLS.get(action)
    if fn is None:
        return ToolResult(False, action, f"未知动作 {action}，或该动作需人工执行")
    if action == "RELEASE_RESERVE":
        return await fn(order_no, reason or "Agent 自动释放僵死预占")
    return await fn(order_no)
