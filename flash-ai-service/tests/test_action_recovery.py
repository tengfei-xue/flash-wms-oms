import asyncio
import json
from unittest.mock import AsyncMock, MagicMock, patch

import pytest

from app.agent import action_executor, action_review, business_tools as tools
from app.repositories import agent_action_repo as repo


@pytest.mark.asyncio
async def test_submitted_release_lost_response_then_retry_and_review():
    locked = {"id": 1, "skuCode": "SKU1", "reserveQty": 2, "reserveStatus": "LOCKED"}
    released = dict(locked, reserveStatus="RELEASED")
    client = MagicMock()
    client.post = AsyncMock(side_effect=TimeoutError())
    with patch.object(repo, "insert_action"), patch.object(repo, "finish_action") as finish, patch.object(
        repo, "save_release_target"
    ) as save, patch.object(tools, "tool_query_order", return_value={"status": "PENDING_PAYMENT", "warehouseId": 1}), patch.object(
        tools.order_reader, "fetch_order_detail_with_age", return_value={"orderStatus": "PENDING_PAYMENT", "ageMinutes": 30}
    ), patch.object(tools, "tool_query_reserve", side_effect=[[locked], [released], [released]]), patch.object(
        tools, "get_http_client", return_value=client
    ), patch.object(tools, "get_auth_headers", return_value={}), patch.object(tools, "_check_release_consistency", return_value=None):
        first = await action_executor.execute("RELEASE_RESERVE", "ORD1")
        second = await action_executor.execute("RELEASE_RESERVE", "ORD1")
        assert first["status"] == "UNKNOWN" and first["ok"] is False
        assert second["status"] == "SKIPPED" and second["releasedQty"] == 0
        assert [call.kwargs["status"] for call in finish.await_args_list] == ["UNKNOWN", "SKIPPED"]
        before = json.dumps({"target": save.await_args.args[1]})
        row = (first["actionId"], "RELEASE_RESERVE", "ORD1", "UNKNOWN", before, None, 1)
        with patch.object(repo, "pending_reviews", return_value=[row]), patch.object(repo, "record_review") as review:
            await action_review.review_pending()
            assert review.await_args.args[3] == "SUCCESS"
    client.post.assert_awaited_once()


@pytest.mark.asyncio
@pytest.mark.parametrize("attempts,expected", [(0, "UNKNOWN"), (2, "MANUAL_REQUIRED")])
async def test_review_never_replays_write(attempts, expected):
    row = ("A", "RETRY_DELIVER", "ORD1", "EXECUTING", None, json.dumps({"reviews": attempts}), 1)
    with patch.object(repo, "pending_reviews", return_value=[row]), patch.object(repo, "record_review") as review, patch.object(
        tools, "delivery_verified", side_effect=TimeoutError()
    ), patch.object(tools, "execute_action") as write:
        await action_review.review_pending()
        assert review.await_args.args[3] == expected
        write.assert_not_awaited()


@pytest.mark.asyncio
async def test_expired_budget_before_and_during_execution():
    with patch.object(repo, "insert_action"), patch.object(repo, "finish_action"), patch.object(
        tools, "execute_action", side_effect=asyncio.TimeoutError()
    ) as write:
        skipped = await action_executor.execute("RELEASE_RESERVE", "ORD1", deadline=0)
        assert skipped["status"] == "SKIPPED"
        write.assert_not_awaited()
        result = await action_executor.execute("RELEASE_RESERVE", "ORD1")
        assert result["status"] == "UNKNOWN"


@pytest.mark.asyncio
async def test_failed_audit_update_never_reports_success():
    result = tools.ToolResult(True, "RELEASE_RESERVE", data={"verified": True, "releasedQty": 4})
    with patch.object(repo, "insert_action"), patch.object(repo, "finish_action", side_effect=TimeoutError()), patch.object(
        tools, "execute_action", return_value=result
    ):
        record = await action_executor.execute("RELEASE_RESERVE", "ORD1")
    assert record["status"] == "UNKNOWN" and record["releasedQty"] == 0
