"""
Agent 工具定义（LangChain @tool / Function Calling）。

设计要点：
  1) 使用 langchain_core.tools.@tool 装饰器，工具的 docstring 与参数类型注解
     会被自动转换为 OpenAI function calling 的 JSON Schema，由模型自主选择调用。
  2) 只读工具直接返回业务数据；写工具返回结构化结果，且内部保留
     前置校验 / 幂等 / 执行后回查三层保障。
  3) 单独拆文件，避免与业务逻辑耦合，便于单测与 Schema 校验。
"""

from __future__ import annotations

import json
import logging
from typing import Any

from langchain_core.tools import tool

from app.agent import business_tools
from app.agent.order_reader import fetch_candidate_orders

logger = logging.getLogger(__name__)


# ================================================================ 只读工具
@tool
async def query_order(order_no: str) -> str:
    """查询指定订单的详情，返回订单状态、金额、仓库、商品行，
    以及订单创建时间与已存活分钟数（用于判定是否超过支付窗口）。

    Args:
        order_no: 订单号，例如 ORD737257BB30804AC7
    """
    from app.agent.order_reader import fetch_order_detail_with_age

    try:
        data = await business_tools.tool_query_order(order_no)
    except Exception as exc:
        return json.dumps({"ok": False, "error": str(exc)}, ensure_ascii=False)

    # 订单接口未暴露 createTime，从业务库补全存活时长，
    # 否则模型无法验证「是否超过支付窗口」这一关键判据（反思节点曾指出该缺陷）
    age_info = {}
    try:
        age_info = await fetch_order_detail_with_age(order_no) or {}
    except Exception:
        pass

    slim = {
        "orderNo": data.get("orderNo"),
        "status": data.get("status"),
        "warehouseId": data.get("warehouseId"),
        "totalAmount": data.get("totalAmount"),
        "createTime": age_info.get("createTime"),
        "ageMinutes": age_info.get("ageMinutes"),
        "items": [
            {"skuCode": i.get("skuCode"), "quantity": i.get("quantity")}
            for i in (data.get("items") or [])
        ],
    }
    return json.dumps({"ok": True, "order": slim}, ensure_ascii=False)


@tool
async def query_reserve(order_no: str) -> str:
    """查询指定订单的库存预占记录，返回每条预占的状态与数量。
    判断库存是否被该订单锁定的关键依据。

    Args:
        order_no: 订单号
    """
    try:
        rows = await business_tools.tool_query_reserve(order_no)
    except Exception as exc:
        return json.dumps({"ok": False, "error": str(exc)}, ensure_ascii=False)
    locked = [r for r in rows if str(r.get("reserveStatus") or "").upper() == "LOCKED"]
    return json.dumps(
        {
            "ok": True,
            "total": len(rows),
            "lockedCount": len(locked),
            "lockedQty": sum(int(r.get("reserveQty") or 0) for r in locked),
            "records": [
                {
                    "skuCode": r.get("skuCode"),
                    "reserveQty": r.get("reserveQty"),
                    "reserveStatus": r.get("reserveStatus"),
                }
                for r in rows[:10]
            ],
        },
        ensure_ascii=False,
    )


@tool
async def query_inventory(warehouse_id: int, sku_code: str) -> str:
    """查询某仓库某 SKU 的三账库存（物理/锁定/可用）。

    Args:
        warehouse_id: 仓库 ID
        sku_code: SKU 编码，例如 SKU002
    """
    try:
        data = await business_tools.tool_query_inventory(warehouse_id, sku_code)
    except Exception as exc:
        return json.dumps({"ok": False, "error": str(exc)}, ensure_ascii=False)
    if not data:
        return json.dumps({"ok": False, "error": "库存记录不存在"}, ensure_ascii=False)
    return json.dumps({"ok": True, "inventory": data}, ensure_ascii=False)


@tool
async def scan_stuck_orders(limit: int = 10) -> str:
    """扫描履约异常订单，返回卡点列表（预占超时/支付超时/状态机卡滞）。
    这是 Agent 发现待处置对象的入口。
    注意：返回中 truncated=true 表示结果可能被 limit 截断，
    未出现的订单不能据此判定为「不是卡点」。

    Args:
        limit: 最多返回条数，默认 10
    """
    try:
        # 多取一条用于判断是否被截断
        orders = await fetch_candidate_orders(limit=limit + 1)
    except Exception as exc:
        return json.dumps({"ok": False, "error": str(exc)}, ensure_ascii=False)

    from app.agent.fulfillment_cards import detect_card

    cards = []
    for o in orders:
        card = detect_card(o, o)
        if card is not None:
            cards.append(card.to_dict())

    truncated = len(cards) > limit
    shown = cards[:limit]
    return json.dumps(
        {
            "ok": True,
            "count": len(shown),
            "truncated": truncated,
            "note": (
                f"结果已按 limit={limit} 截断，未出现的订单不代表不是卡点"
                if truncated
                else "已返回全部匹配卡点"
            ),
            "cards": shown,
        },
        ensure_ascii=False,
    )


# ================================================================ 写工具
@tool
async def release_reserve(order_no: str, reason: str = "Agent 自动释放僵死预占") -> str:
    """释放订单的库存预占，把锁定的库存回补为可售。
    适用于订单停留在待支付超时、库存被长期锁定的场景。
    该动作可逆且幂等：重复调用只会回补一次。

    Args:
        order_no: 订单号
        reason: 处置理由，用于审计记录
    """
    result = await business_tools.tool_release_reserve(order_no, reason)
    return json.dumps(result.to_dict(), ensure_ascii=False)


@tool
async def retry_deliver(order_no: str) -> str:
    """重试配送。适用于配送异常态或配送环节卡滞的订单。
    仅当订单处于配送异常或配送中状态时才会执行，其余状态会被前置校验拒绝。

    Args:
        order_no: 订单号
    """
    result = await business_tools.tool_retry_deliver(order_no)
    return json.dumps(result.to_dict(), ensure_ascii=False)


@tool
async def create_replenishment(
    warehouse_id: int,
    sku_code: str,
    suggested_qty: int,
    current_qty: int = 0,
    risk_level: str = "WARNING",
    reason: str = "",
) -> str:
    """创建补货任务，落一条真实的待办单据供采购跟进。
    适用于库存低于安全水位或预计断货的情况。同仓同 SKU 已有待处理任务时会复用，不会重复创建。

    Args:
        warehouse_id: 仓库 ID
        sku_code: SKU 编码
        suggested_qty: 建议补货数量，必须大于 0
        current_qty: 当前可用库存，用于任务留痕
        risk_level: 风险等级，INFO / WARNING / CRITICAL
        reason: 补货理由
    """
    result = await business_tools.create_replenishment_task(
        warehouse_id=warehouse_id,
        sku_code=sku_code,
        suggested_qty=suggested_qty,
        current_qty=current_qty,
        risk_level=risk_level,
        reason=reason,
    )
    return json.dumps(result.to_dict(), ensure_ascii=False)


# ================================================================ 工具集
# 只读工具：任何场景都可交给模型自由调用
READONLY_TOOLS = [query_order, query_reserve, query_inventory, scan_stuck_orders]

# 写工具：受分级授权约束，仅在 L1/L2 场景挂载给模型
WRITE_TOOLS = [release_reserve, retry_deliver]

# 补货工具：独立挂载，用于库存风险场景
REPLENISH_TOOLS = [create_replenishment]

# 全量工具集（ReAct 场景）
ALL_TOOLS = READONLY_TOOLS + WRITE_TOOLS + REPLENISH_TOOLS


def tool_schemas() -> list[dict[str, Any]]:
    """
    导出 OpenAI function calling 格式的 Schema，用于排查与文档。

    返回形如：
        [{"type":"function","function":{"name":..., "description":..., "parameters":...}}]
    """
    out: list[dict[str, Any]] = []
    for t in ALL_TOOLS:
        # 取 docstring 首段作为工具描述（不含 Args 部分）
        desc = (t.description or "").strip()
        desc = desc.split("\n\nArgs:")[0].replace("\n", " ").strip()

        params: dict[str, Any] = {"type": "object", "properties": {}, "required": []}
        schema = t.args_schema.model_json_schema() if t.args_schema else {}
        for name, prop in (schema.get("properties") or {}).items():
            params["properties"][name] = {
                "type": prop.get("type", "string"),
                "description": prop.get("title", name),
            }
            if "default" in prop:
                params["properties"][name]["default"] = prop["default"]
        params["required"] = schema.get("required", [])

        out.append(
            {
                "type": "function",
                "function": {"name": t.name, "description": desc, "parameters": params},
            }
        )
    return out
