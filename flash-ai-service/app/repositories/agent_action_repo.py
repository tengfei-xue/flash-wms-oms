"""
Agent 动作审计：记录每一次业务写操作的全链路，支持追溯与效果统计。
"""

from __future__ import annotations

import json
import logging
import uuid
from datetime import datetime, timedelta
from typing import Any

from app.clients.mysql_client import get_mysql_pool

logger = logging.getLogger(__name__)


def new_action_id() -> str:
    """生成动作唯一ID（同时作为幂等键）"""
    return f"ACT{uuid.uuid4().hex[:20].upper()}"


def new_trace_id() -> str:
    """生成任务追踪ID"""
    return f"TRC{uuid.uuid4().hex[:16].upper()}"


def _dump(obj: Any) -> str | None:
    if obj is None:
        return None
    try:
        value = json.dumps(obj, ensure_ascii=False, separators=(",", ":"))
        return value if len(value) <= 512 else '{"truncated":true}'
    except Exception:
        return '{}'


async def insert_action(
    *,
    action_id: str,
    trace_id: str | None,
    order_no: str,
    card_type: str,
    plan_action: str,
    risk_level: str,
    warehouse_id: int | None = None,
    sku_code: str | None = None,
    status: str = "PLANNED",
    before_state: Any = None,
    reason: str | None = None,
    llm_steps: int | None = None,
) -> None:
    """写入一条动作记录（PLANNED 态）"""
    pool = get_mysql_pool()
    async with pool.acquire() as conn:
        async with conn.cursor() as cur:
            await cur.execute(
                """
                INSERT INTO ai_agent_action_log
                (action_id, trace_id, order_no, warehouse_id, sku_code,
                 card_type, plan_action, risk_level, status, before_state, reason, llm_steps)
                VALUES (%s,%s,%s,%s,%s,%s,%s,%s,%s,%s,%s,%s)
                """,
                (action_id, trace_id, order_no, warehouse_id, sku_code,
                 card_type, plan_action, risk_level, status, _dump(before_state),
                 (reason or "")[:512], llm_steps),
            )


async def finish_action(
    action_id: str,
    *,
    status: str,
    ok: bool,
    detail: str = "",
    after_state: Any = None,
    elapsed_ms: int | None = None,
) -> None:
    """记录执行结果，未知状态不等于验证失败。"""
    pool = get_mysql_pool()
    async with pool.acquire() as conn:
        async with conn.cursor() as cur:
            await cur.execute(
                """
                UPDATE ai_agent_action_log
                SET status=%s, verify_result=%s, after_state=%s,
                    error_msg=%s, elapsed_ms=%s
                WHERE action_id=%s AND status IN ('EXECUTING','PLANNED')
                """,
                (status, None if status in ('UNKNOWN', 'SKIPPED') else int(ok), _dump(after_state),
                 None if ok else (detail or "")[:512], elapsed_ms, action_id),
            )
            if cur.rowcount == 0:
                raise RuntimeError("审计动作不存在或已结束")


async def save_release_target(action_id: str, fingerprint: str) -> None:
    async with get_mysql_pool().acquire() as conn:
        async with conn.cursor() as cur:
            await cur.execute(
                "UPDATE ai_agent_action_log SET before_state=JSON_SET(COALESCE(before_state,'{}'), "
                "'$.target',%s) WHERE action_id=%s AND status='EXECUTING'", (fingerprint, action_id),
            )
            if cur.rowcount != 1:
                raise RuntimeError("无法持久化释放目标")


async def pending_reviews():
    async with get_mysql_pool().acquire() as conn:
        async with conn.cursor() as cur:
            await cur.execute("""
                SELECT action_id,plan_action,order_no,status,before_state,after_state,update_time
                FROM ai_agent_action_log
                WHERE (status='UNKNOWN' AND update_time <= NOW() - INTERVAL 1 MINUTE)
                   OR (status='EXECUTING' AND update_time <= NOW() - INTERVAL 3 MINUTE)
                ORDER BY update_time,id LIMIT 30
            """)
            return await cur.fetchall()


async def record_review(action_id, previous, updated, status, data):
    async with get_mysql_pool().acquire() as conn:
        async with conn.cursor() as cur:
            await cur.execute("""
                UPDATE ai_agent_action_log SET status=%s,after_state=%s,verify_result=%s,
                  update_time=NOW(),error_msg=IF(%s='SUCCESS',NULL,COALESCE(error_msg,'执行中断，待复核'))
                WHERE action_id=%s AND status=%s AND update_time=%s
            """, (status, _dump(data), 1 if status == 'SUCCESS' else None, status, action_id, previous, updated))


async def replenishment_exists(action_id):
    async with get_mysql_pool().acquire() as conn:
        async with conn.cursor() as cur:
            await cur.execute("SELECT 1 FROM wms_replenishment_task WHERE trace_id=%s AND deleted=0 LIMIT 1",
                              (action_id,))
            return bool(await cur.fetchone())


async def fetch_recent_actions(limit: int = 50) -> list[dict[str, Any]]:
    """查询最近的动作记录（审计展示用）"""
    pool = get_mysql_pool()
    async with pool.acquire() as conn:
        async with conn.cursor() as cur:
            await cur.execute(
                """
                SELECT action_id, trace_id, order_no, card_type, plan_action,
                       risk_level, status, verify_result, reason, error_msg,
                       elapsed_ms, create_time
                FROM ai_agent_action_log
                ORDER BY id DESC LIMIT %s
                """,
                (limit,),
            )
            rows = await cur.fetchall()
            cols = ["actionId", "traceId", "orderNo", "cardType", "planAction",
                    "riskLevel", "status", "verifyResult", "reason", "errorMsg",
                    "elapsedMs", "createTime"]
            out = []
            for r in rows:
                d = dict(zip(cols, r))
                if isinstance(d.get("createTime"), datetime):
                    d["createTime"] = d["createTime"].strftime("%Y-%m-%d %H:%M:%S")
                out.append(d)
            return out


async def action_stats(hours: int = 24) -> dict[str, Any]:
    """
    统计窗口内的 Agent 处置效果，用于效果汇报。

    核心指标：
      - 自动处置成功单数
      - 失败单数
      - 人工介入率 = 需人工动作 / 总卡点数
    """
    since = datetime.now() - timedelta(hours=hours)
    pool = get_mysql_pool()
    async with pool.acquire() as conn:
        async with conn.cursor() as cur:
            await cur.execute(
                """
                SELECT status, COUNT(*) FROM ai_agent_action_log
                WHERE create_time >= %s GROUP BY status
                """,
                (since,),
            )
            by_status = {r[0]: int(r[1]) for r in await cur.fetchall()}

            await cur.execute(
                """
                SELECT risk_level, COUNT(*) FROM ai_agent_action_log
                WHERE create_time >= %s GROUP BY risk_level
                """,
                (since,),
            )
            by_risk = {r[0]: int(r[1]) for r in await cur.fetchall()}

            # 累计释放的库存件数（成功执行的 RELEASE_RESERVE）
            await cur.execute(
                """
                SELECT COALESCE(SUM(CASE WHEN JSON_VALID(after_state)
                  THEN CAST(JSON_EXTRACT(after_state,'$.releasedQty') AS SIGNED) ELSE 0 END),0)
                FROM ai_agent_action_log
                WHERE create_time >= %s AND plan_action='RELEASE_RESERVE' AND status='SUCCESS'
                """,
                (since,),
            )
            released_row = await cur.fetchone()
            released_qty = int(released_row[0]) if released_row and released_row[0] else 0

    total = sum(by_status.values())
    success = by_status.get("SUCCESS", 0)
    failed = by_status.get("FAILED", 0)
    manual = by_risk.get("L3_MANUAL", 0) + by_status.get("MANUAL_REQUIRED", 0)

    return {
        "windowHours": hours,
        "totalActions": total,
        "success": success,
        "failed": failed,
        "unknown": by_status.get("UNKNOWN", 0),
        "executing": by_status.get("EXECUTING", 0),
        "manualRequired": manual,
        "skipped": by_status.get("SKIPPED", 0),
        "byRiskLevel": by_risk,
        "releasedQty": released_qty,
        "autoSuccessRate": round(success / total * 100, 2) if total else 0.0,
        "manualInterventionRate": round(manual / total * 100, 2) if total else 0.0,
    }
