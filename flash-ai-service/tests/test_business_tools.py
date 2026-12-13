"""Agent 业务工具层单测：验证三层执行保障"""

from unittest.mock import AsyncMock, MagicMock, patch

import pytest

from app.agent.business_tools import (
    _check_release_consistency,
    execute_action,
    tool_release_reserve,
    tool_retry_deliver,
)
from app.core.exceptions import DownstreamError


@pytest.fixture(autouse=True)
def expired_order():
    with patch("app.agent.order_reader.fetch_order_detail_with_age", return_value={
        "ageMinutes": 31, "orderStatus": "PENDING_PAYMENT",
    }) as lookup:
        yield lookup


@pytest.mark.asyncio
async def test_recent_order_cannot_release(expired_order):
    expired_order.return_value = {"ageMinutes": 1, "orderStatus": "PENDING_PAYMENT"}
    with patch("app.agent.business_tools.tool_query_order", return_value={"status": "PENDING_PAYMENT"}), patch(
        "app.agent.business_tools.tool_query_reserve", return_value=[]
    ), patch("app.agent.business_tools.get_http_client") as client, patch(
        "app.agent.business_tools.get_auth_headers", return_value={}
    ):
        result = await tool_release_reserve("ORD1")
    assert not result.ok and "支付窗口" in result.detail
    client.return_value.post.assert_not_called()


# ---------------------------------------------------------------- 前置状态校验
@pytest.mark.asyncio
async def test_release_rejected_when_order_not_pending_payment():
    """订单不在待支付态 → 拒绝释放（防止幻觉误调用）"""
    with patch(
        "app.agent.business_tools.tool_query_order",
        new=AsyncMock(return_value={"orderNo": "ORD1", "status": "DELIVERING"}),
    ):
        result = await tool_release_reserve("ORD1")
    assert result.ok is False
    assert "前置校验拒绝" in result.detail


@pytest.mark.asyncio
async def test_release_skipped_when_already_released():
    """预占已是 RELEASED → 幂等跳过，不重复回加库存"""
    with patch(
        "app.agent.business_tools.tool_query_order",
        new=AsyncMock(return_value={"orderNo": "ORD1", "status": "PENDING_PAYMENT"}),
    ), patch(
        "app.agent.business_tools.tool_query_reserve",
        new=AsyncMock(return_value=[{"reserveStatus": "RELEASED", "reserveQty": 1}]),
    ):
        result = await tool_release_reserve("ORD1")
    assert result.ok is True
    assert "幂等跳过" in result.detail


@pytest.mark.asyncio
async def test_release_rejected_when_inventory_inconsistent():
    """
    库存锁定量小于待释放量 → 拒绝执行。

    场景：库存被外部重置（对账修复/压测清库）但预占记录未同步衰减，
    此时释放会把 locked_qty 打成负数，破坏三账。
    """
    resp = MagicMock()
    resp.status_code = 200
    resp.json.return_value = {
        "code": 200,
        "data": [{"skuCode": "SKU001", "warehouseId": 1, "lockedQty": 0}]
    }
    with patch(
        "app.agent.business_tools.tool_query_order",
        new=AsyncMock(return_value={"orderNo": "ORD1", "status": "PENDING_PAYMENT", "warehouseId": 1}),
    ), patch(
        "app.agent.business_tools.tool_query_reserve",
        new=AsyncMock(return_value=[{"reserveStatus": "LOCKED", "reserveQty": 5, "skuCode": "SKU001"}]),
    ), patch(
        "app.agent.business_tools.get_auth_headers", new=AsyncMock(return_value={})
    ), patch(
        "app.agent.business_tools.get_http_client"
    ) as client:
        client.return_value.get = AsyncMock(return_value=resp)
        result = await tool_release_reserve("ORD1")
    assert result.ok is False
    assert "不一致" in result.detail or "小于" in result.detail


# ---------------------------------------------------------------- 执行后回查
@pytest.mark.asyncio
@pytest.mark.parametrize(
    "recheck",
    [
        pytest.param(Exception("network"), id="query_exception"),
        pytest.param(MagicMock(status_code=503), id="http_503"),
        pytest.param(MagicMock(status_code=200, **{"json.return_value": {"code": 500}}), id="business_error"),
        pytest.param(MagicMock(status_code=200, **{"json.return_value": {"code": 200, "data": None}}), id="null"),
        pytest.param(MagicMock(status_code=200, **{"json.return_value": {"code": 200, "data": []}}), id="missing"),
        pytest.param(MagicMock(status_code=200, **{"json.return_value": {"code": 200, "data": [
            {"reserveStatus": "DEDUCTED", "reserveQty": 1, "skuCode": "SKU001"}
        ]}}), id="deducted"),
    ],
)
async def test_release_submitted_but_recheck_failed_returns_unknown(recheck):
    """释放已提交，但回查异常或 HTTP 非 200 → 结果未知，需复核"""
    reserve_resp = MagicMock(status_code=200)
    reserve_resp.json.return_value = {
        "code": 200,
        "data": [{"reserveStatus": "LOCKED", "reserveQty": 1, "skuCode": "SKU001"}],
    }
    stats_resp = MagicMock(status_code=200)
    stats_resp.json.return_value = {
        "code": 200,
        "data": [{"skuCode": "SKU001", "warehouseId": 1, "lockedQty": 10}]
    }
    post_resp = MagicMock(status_code=200)
    post_resp.json.return_value = {"code": 200}

    with patch(
        "app.agent.business_tools.tool_query_order",
        new=AsyncMock(return_value={"orderNo": "ORD1", "status": "PENDING_PAYMENT", "warehouseId": 1}),
    ), patch(
        "app.agent.business_tools.get_auth_headers", new=AsyncMock(return_value={})
    ), patch("app.agent.business_tools.get_http_client") as client:
        client.return_value.get = AsyncMock(side_effect=[reserve_resp, stats_resp, recheck])
        client.return_value.post = AsyncMock(return_value=post_resp)
        result = await tool_release_reserve("ORD1")

    client.return_value.post.assert_awaited_once()
    assert result.ok is False
    assert result.data["verified"] is None
    assert result.data["status"] == "UNKNOWN"


@pytest.mark.asyncio
async def test_release_fails_verify_when_still_locked():
    """
    接口返回 200 但回查仍有 LOCKED → 判定未生效。

    这是「不信接口返回，只信业务状态」的核心保障。
    """
    post_resp = MagicMock()
    post_resp.status_code = 200
    post_resp.json.return_value = {"code": 200}

    stats_resp = MagicMock()
    stats_resp.status_code = 200
    stats_resp.json.return_value = {
        "code": 200,
        "data": [{"skuCode": "SKU001", "warehouseId": 1, "lockedQty": 99}]
    }

    with patch(
        "app.agent.business_tools.tool_query_order",
        new=AsyncMock(return_value={"orderNo": "ORD1", "status": "PENDING_PAYMENT", "warehouseId": 1}),
    ), patch(
        "app.agent.business_tools.tool_query_reserve",
        new=AsyncMock(
            side_effect=[
                [{"reserveStatus": "LOCKED", "reserveQty": 1, "skuCode": "SKU001"}],  # 执行前
                [{"reserveStatus": "LOCKED", "reserveQty": 1, "skuCode": "SKU001"}],  # 执行后仍锁定
            ]
        ),
    ), patch(
        "app.agent.business_tools.get_auth_headers", new=AsyncMock(return_value={})
    ), patch(
        "app.agent.business_tools.get_http_client"
    ) as client:
        client.return_value.get = AsyncMock(return_value=stats_resp)
        client.return_value.post = AsyncMock(return_value=post_resp)
        result = await tool_release_reserve("ORD1")

    assert result.ok is False
    assert "未生效" in result.detail


@pytest.mark.asyncio
async def test_release_success_after_verify_passes():
    """释放后回查无 LOCKED → 判定成功"""
    post_resp = MagicMock()
    post_resp.status_code = 200
    post_resp.json.return_value = {"code": 200}

    stats_resp = MagicMock()
    stats_resp.status_code = 200
    stats_resp.json.return_value = {
        "code": 200,
        "data": [{"skuCode": "SKU001", "warehouseId": 1, "lockedQty": 10}]
    }

    with patch(
        "app.agent.business_tools.tool_query_order",
        new=AsyncMock(return_value={"orderNo": "ORD1", "status": "PENDING_PAYMENT", "warehouseId": 1}),
    ), patch(
        "app.agent.business_tools.tool_query_reserve",
        new=AsyncMock(
            side_effect=[
                [{"reserveStatus": "LOCKED", "reserveQty": 1, "skuCode": "SKU001"}],
                [{"reserveStatus": "RELEASED", "reserveQty": 1, "skuCode": "SKU001"}],
            ]
        ),
    ), patch(
        "app.agent.business_tools.get_auth_headers", new=AsyncMock(return_value={})
    ), patch(
        "app.agent.business_tools.get_http_client"
    ) as client:
        client.return_value.get = AsyncMock(return_value=stats_resp)
        client.return_value.post = AsyncMock(return_value=post_resp)
        result = await tool_release_reserve("ORD1")

    assert result.ok is True
    assert result.data["verified"] is True


# ---------------------------------------------------------------- 重试配送
@pytest.mark.asyncio
async def test_delivery_submitted_but_recheck_failed_returns_unknown():
    with patch("app.agent.business_tools.tool_query_order", side_effect=[
        {"status": "DELIVER_EXCEPTIONAL"}, Exception("network")
    ]), patch("app.agent.business_tools.get_http_client") as client, patch(
        "app.agent.business_tools.get_auth_headers", return_value={}
    ):
        client.return_value.post = AsyncMock(return_value=MagicMock(status_code=200, **{"json.return_value": {"code": 200}}))
        result = await tool_retry_deliver("ORD1")
    client.return_value.post.assert_awaited_once()
    assert not result.ok and result.data["status"] == "UNKNOWN"


@pytest.mark.asyncio
async def test_retry_deliver_rejected_for_wrong_status():
    """非配送异常态不得重试"""
    with patch(
        "app.agent.business_tools.tool_query_order",
        new=AsyncMock(return_value={"orderNo": "ORD1", "status": "PENDING_PAYMENT"}),
    ):
        result = await tool_retry_deliver("ORD1")
    assert result.ok is False
    assert "前置校验拒绝" in result.detail


# ---------------------------------------------------------------- 分发器
@pytest.mark.asyncio
async def test_execute_action_unknown_returns_failure():
    """未知动作（含高危动作）不执行"""
    result = await execute_action("DROP_TABLE", "ORD1")
    assert result.ok is False
    assert "未知动作" in result.detail


@pytest.mark.asyncio
async def test_execute_action_dispatches_release():
    """合法动作正确分发到对应工具"""
    with patch(
        "app.agent.business_tools.tool_query_order",
        new=AsyncMock(return_value={"orderNo": "ORD1", "status": "DELIVERING"}),
    ):
        result = await execute_action("RELEASE_RESERVE", "ORD1", "测试")
    # 状态不符应被前置校验拒绝，说明确实分派到了 release 工具
    assert "前置校验拒绝" in result.detail


# ---------------------------------------------------------------- 一致性校验
@pytest.mark.asyncio
async def test_consistency_check_passes_when_no_locked():
    """无预占记录时无需校验"""
    assert await _check_release_consistency("ORD1", [], 1) is None


@pytest.mark.asyncio
async def test_consistency_check_rejects_when_stats_unavailable():
    """查不到库存统计时禁止自动释放"""
    with patch(
        "app.agent.business_tools.get_auth_headers", new=AsyncMock(return_value={})
    ), patch("app.agent.business_tools.get_http_client") as client:
        client.return_value.get = AsyncMock(side_effect=Exception("network"))
        out = await _check_release_consistency(
            "ORD1", [{"reserveStatus": "LOCKED", "reserveQty": 1, "skuCode": "SKU001"}], 1
        )
        assert out is not None
