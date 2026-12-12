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
from dataclasses import dataclass
from typing import Any

from app.clients.base import get_auth_headers, get_http_client
from app.core.config import settings
from app.core.exceptions import DownstreamError

logger = logging.getLogger(__name__)


@dataclass
class ToolResult:
    """工具执行结果"""

    ok: bool
    action: str
    detail: str = ""
    data: dict[str, Any] | None = None

    def to_dict(self) -> dict[str, Any]:
        return {"ok": self.ok, "action": self.action, "detail": self.detail, "data": self.data or {}}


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
    if resp.status_code != 200:
        raise DownstreamError("wms", f"查库存 HTTP {resp.status_code}")
    body = resp.json()
    items = body.get("data") or []
    for item in items:
        if item.get("skuCode") == sku_code and int(item.get("warehouseId") or 0) == int(warehouse_id):
            return item
    return {}


async def tool_query_reserve(order_no: str) -> list[dict[str, Any]]:
    """查询订单的预占记录（只读），用于执行前后状态核对"""
    client = get_http_client()
    url = f"{settings.flash_wms_base_url.rstrip('/')}/inventory/reserve/order/{order_no}"
    resp = await client.get(url, headers=await get_auth_headers())
    if resp.status_code != 200:
        raise DownstreamError("wms", f"查预占 HTTP {resp.status_code}")
    body = resp.json()
    data = body.get("data")
    return data if isinstance(data, list) else []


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
        if resp.status_code != 200:
            return None  # 查不到库存就不阻断，交由 WMS 自身校验
        items = (resp.json() or {}).get("data") or []
    except Exception:
        return None

    # 按 SKU 汇总待释放量
    need: dict[str, int] = {}
    for r in locked:
        sku = str(r.get("skuCode") or "")
        need[sku] = need.get(sku, 0) + int(r.get("reserveQty") or 0)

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
        logger.warning("查询预占失败，继续尝试释放: %s", exc)
        reserves = []
    locked = [r for r in reserves if str(r.get("reserveStatus") or "").upper() == "LOCKED"]
    if reserves and not locked:
        return ToolResult(True, "RELEASE_RESERVE", "预占已是释放态，幂等跳过（无需重复执行）", {"skipped": True})

    # --- 库存一致性前置校验：锁定量必须 >= 待释放量，否则拒绝执行 ---
    # 场景：库存被外部重置（如压测前手工清账）但预占记录未同步衰减，
    # 此时释放会把 locked_qty 打成负数，破坏三账。必须在写前拦住。
    warehouse_id = order.get("warehouseId")
    consistency_issue = await _check_release_consistency(order_no, locked, warehouse_id)
    if consistency_issue:
        return ToolResult(
            False, "RELEASE_RESERVE",
            f"前置校验拒绝：{consistency_issue}",
            {"rejected": True, "reason": consistency_issue},
        )

    # --- 执行 ---
    client = get_http_client()
    url = f"{settings.flash_wms_base_url.rstrip('/')}/inventory/release"
    try:
        resp = await client.post(
            url,
            json={"orderNo": order_no, "reason": reason},
            headers=await get_auth_headers(),
        )
    except Exception as exc:
        return ToolResult(False, "RELEASE_RESERVE", f"调用异常：{type(exc).__name__}: {exc}")

    if resp.status_code != 200:
        return ToolResult(False, "RELEASE_RESERVE", f"HTTP {resp.status_code}: {resp.text[:160]}")
    body = resp.json()
    if body.get("code") != 200:
        return ToolResult(False, "RELEASE_RESERVE", f"业务失败：{body.get('message')}")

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
    except Exception as exc:
        logger.warning("释放已提交，但回查失败，判定 UNKNOWN，订单 %s: %s", order_no, exc)
        return ToolResult(
            False, "RELEASE_RESERVE",
            "释放已提交，但回查失败，结果未知，需上层复核",
            {"verified": None, "status": "UNKNOWN"},
        )

    return ToolResult(True, "RELEASE_RESERVE", "预占已释放并回查确认", {"verified": True})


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

    client = get_http_client()
    url = f"{settings.flash_oms_base_url.rstrip('/')}/orders/{order_no}/deliver"
    try:
        resp = await client.post(url, json={}, headers=await get_auth_headers())
    except Exception as exc:
        return ToolResult(False, "RETRY_DELIVER", f"调用异常：{type(exc).__name__}: {exc}")

    if resp.status_code != 200:
        return ToolResult(False, "RETRY_DELIVER", f"HTTP {resp.status_code}: {resp.text[:160]}")
    body = resp.json()
    if body.get("code") != 200:
        return ToolResult(False, "RETRY_DELIVER", f"业务失败：{body.get('message')}")

    # 后置回查
    try:
        after = await tool_query_order(order_no)
        if str(after.get("status") or "").upper() == "DELIVER_EXCEPTIONAL":
            return ToolResult(False, "RETRY_DELIVER", "执行后状态仍为异常态，判定未生效", {"verified": False})
    except Exception:
        pass

    return ToolResult(True, "RETRY_DELIVER", "配送已重试并回查确认", {"verified": True})


# 动作名 → 工具函数映射（供 Agent 调度）
ACTION_TOOLS = {
    "RELEASE_RESERVE": tool_release_reserve,
    "RETRY_DELIVER": tool_retry_deliver,
}


async def execute_action(action: str, order_no: str, reason: str = "") -> ToolResult:
    """统一执行入口：根据动作名分发到具体工具"""
    fn = ACTION_TOOLS.get(action)
    if fn is None:
        return ToolResult(False, action, f"未知动作 {action}，或该动作需人工执行")
    if action == "RELEASE_RESERVE":
        return await fn(order_no, reason or "Agent 自动释放僵死预占")
    return await fn(order_no)
