"""所有 Agent 写工具共用的执行与审计边界。"""

import asyncio
import logging
import time
from contextvars import ContextVar

from app.agent import business_tools
from app.agent.fulfillment_cards import ACTION_RISK, PlanAction
from app.repositories import agent_action_repo as repo

logger = logging.getLogger(__name__)
current_trace = ContextVar("agent_trace", default=None)


async def execute(action: str, order_no: str, reason: str = "", *, trace_id=None,
                  card_type="TOOL", risk=None, before=None, warehouse_id=None, sku_code=None,
                  replenishment=None, deadline=None) -> dict:
    action_id = repo.new_action_id()
    trace_id = trace_id or current_trace.get() or repo.new_trace_id()
    if action == "CREATE_REPLENISHMENT":
        risk = "L2_CONFIRM"
    else:
        risk = risk or ACTION_RISK[PlanAction(action)].value
    await repo.insert_action(
        action_id=action_id, trace_id=trace_id, order_no=order_no, card_type=card_type,
        plan_action=action, risk_level=risk, before_state=before, reason=reason,
        warehouse_id=warehouse_id, sku_code=sku_code, status="EXECUTING",
    )
    started = time.perf_counter()
    budget = min(60, deadline - started) if deadline is not None else 60
    token = business_tools.active_action.set(action_id)
    try:
        if budget <= 0:
            result = business_tools.ToolResult(False, action, "批次超时，未发起写入", {"skipped": True})
        else:
            if action == "CREATE_REPLENISHMENT":
                pending = business_tools.create_replenishment_task(
                    warehouse_id=warehouse_id, sku_code=sku_code, reason=reason,
                    trace_id=action_id, **replenishment,
                )
            else:
                pending = business_tools.execute_action(action, order_no, reason)
            result = await asyncio.wait_for(pending, timeout=budget)
    except Exception as exc:
        logger.warning("动作结果未知 %s: %s", action_id, exc)
        result = business_tools.unknown(action, f"执行异常，待复核：{type(exc).__name__}")
    finally:
        business_tools.active_action.reset(token)

    data = result.data or {}
    if data.get("status") == "UNKNOWN":
        status = "UNKNOWN"
    elif data.get("skipped") or data.get("reused"):
        status = "SKIPPED"
    elif result.ok:
        status = "SUCCESS" if data.get("verified") is True else "UNKNOWN"
    else:
        status = "FAILED"
    qty = data.get("releasedQty", 0) if status == "SUCCESS" and action == "RELEASE_RESERVE" else 0
    ok = status == "SUCCESS" or (status == "SKIPPED" and result.ok)
    try:
        await repo.finish_action(
            action_id, status=status, ok=ok, detail=result.detail,
            after_state={**data, "ok": ok, "status": status, "releasedQty": qty},
            elapsed_ms=int((time.perf_counter() - started) * 1000),
        )
    except Exception:
        logger.exception("动作终态落库失败，待复核：%s", action_id)
        status, ok, qty = "UNKNOWN", False, 0
        data = {"status": status, "verified": None}
        result = business_tools.unknown(action, "终态落库失败，待复核")
    return {"orderNo": order_no, "actionId": action_id, "action": action, "reason": reason,
            "status": status, "ok": ok, "detail": result.detail, "data": data, "releasedQty": qty}
