"""只读复核：只确认业务目标，不重发写请求、不推算释放量。"""

import asyncio
import json
import logging

from app.agent import business_tools as tools
from app.repositories import agent_action_repo as repo

logger = logging.getLogger(__name__)


async def _confirmed(action_id, action, order_no, before):
    if action == "RELEASE_RESERVE":
        target = json.loads(before or "{}").get("target")
        if not target:
            return False
        rows = await tools.tool_query_reserve(order_no)
        return (bool(rows) and all(row.get("reserveStatus") == "RELEASED" for row in rows)
                and tools.reserve_fingerprint(rows) == target)
    if action == "RETRY_DELIVER":
        return await tools.delivery_verified(order_no)
    if action == "CREATE_REPLENISHMENT":
        return await repo.replenishment_exists(action_id)
    return False


async def review_pending():
    for action_id, action, order_no, previous, before, after, updated in await repo.pending_reviews():
        attempts = 1
        try:
            attempts += int(json.loads(after or "{}").get("reviews", 0))
            verified = await asyncio.wait_for(_confirmed(action_id, action, order_no, before), timeout=5)
        except Exception as exc:
            logger.warning("复核未确认 %s: %s", action_id, exc)
            verified = False
        status = "SUCCESS" if verified else ("MANUAL_REQUIRED" if attempts >= 3 else "UNKNOWN")
        await repo.record_review(action_id, previous, updated, status, {
            "reviews": attempts, "verified": True if verified else None, "status": status,
        })
