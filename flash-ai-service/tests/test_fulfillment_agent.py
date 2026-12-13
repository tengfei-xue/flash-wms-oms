"""Agent 决策解析与执行逻辑单测"""

import json
from unittest.mock import AsyncMock, patch

import pytest

from app.agent.fulfillment_agent import (
    _extract_decisions,
    _parse_decisions,
    _risk_rank,
    execute_one,
)
from app.agent.fulfillment_cards import Card, CardType, PlanAction, RiskLevel


# ---------------------------------------------------------------- JSON 解析
def test_parse_plain_json():
    content = '{"decisions":[{"orderNo":"A","action":"RELEASE_RESERVE"}]}'
    out = _parse_decisions(content)
    assert "A" in out
    assert out["A"]["action"] == "RELEASE_RESERVE"


def test_parse_json_in_code_fence():
    """模型常把 JSON 包在 ```json ``` 里"""
    content = '```json\n{"decisions":[{"orderNo":"B","action":"NO_ACTION"}]}\n```'
    out = _parse_decisions(content)
    assert "B" in out


def test_parse_truncated_json_recovers_complete_items():
    """
    输出被截断时必须抢救已完整的决策项。

    背景：推理型模型 reasoning_tokens 会吃掉 max_tokens，
    正文 JSON 常在中间被切断，若不修复则整批降级。
    """
    # 第二项被截断（缺少结尾 }）
    content = (
        '{"decisions":['
        '{"orderNo":"A","action":"RELEASE_RESERVE","riskLevel":"L1_AUTO","reason":"ok"},'
        '{"orderNo":"B","action":"NO_ACTION","riskLe'
    )
    out = _parse_decisions(content)
    assert "A" in out, "已完整的决策项应被抢救出来"


def test_parse_empty_content_returns_empty():
    assert _parse_decisions("") == {}
    assert _parse_decisions("模型拒绝了请求") == {}


def test_parse_ignores_items_without_order_no():
    content = '{"decisions":[{"action":"NO_ACTION"},{"orderNo":"C","action":"NO_ACTION"}]}'
    out = _parse_decisions(content)
    assert "C" in out
    assert len(out) == 1


def test_extract_decisions_non_dict_returns_empty():
    assert _extract_decisions([]) == {}
    assert _extract_decisions("x") == {}


# ---------------------------------------------------------------- 风险排序
def test_risk_rank_ordering():
    """风险等级排序：数值越大越保守"""
    assert _risk_rank(RiskLevel.L1_AUTO) < _risk_rank(RiskLevel.L2_CONFIRM)
    assert _risk_rank(RiskLevel.L2_CONFIRM) < _risk_rank(RiskLevel.L3_MANUAL)


# ---------------------------------------------------------------- 执行层
def _card(order_no: str = "ORD001") -> Card:
    return Card(
        order_no=order_no,
        card_type=CardType.RESERVE_EXPIRED,
        warehouse_id=1,
        order_status="PENDING_PAYMENT",
        age_minutes=200,
        reserve_qty=2,
        sku_codes=["SKU001"],
        reason="待支付超时",
    )


@pytest.mark.asyncio
async def test_execute_no_action_is_skipped():
    """NO_ACTION 不应触发任何业务写入"""
    decision = {"orderNo": "ORD001", "action": "NO_ACTION", "reason": "证据不足"}
    with patch("app.repositories.agent_action_repo.insert_action", new=AsyncMock()) as ins, patch(
        "app.repositories.agent_action_repo.finish_action", new=AsyncMock()
    ):
        result = await execute_one(_card(), decision, "TRC1")
    assert result["status"] == "SKIPPED"
    ins.assert_awaited()


@pytest.mark.asyncio
async def test_execute_l3_manual_never_calls_business_tool():
    """
    L3 高风险动作（如取消订单）只能落建议，绝不能调用业务写接口。
    这是「模型幻觉导致误操作」的最后一道闸门。
    """
    decision = {"orderNo": "ORD001", "action": "CANCEL_ORDER", "reason": "无法履约"}
    with patch("app.repositories.agent_action_repo.insert_action", new=AsyncMock()), patch(
        "app.repositories.agent_action_repo.finish_action", new=AsyncMock()
    ), patch(
        "app.agent.business_tools.execute_action", new=AsyncMock()
    ) as tool:
        result = await execute_one(_card(), decision, "TRC1")
    assert result["status"] == "MANUAL"
    tool.assert_not_awaited(), "L3 动作不得调用业务接口"


@pytest.mark.asyncio
async def test_execute_model_cannot_downgrade_risk():
    """
    模型自报 L1 也不能把 CANCEL_ORDER 降级为自动执行。
    风险等级以代码侧映射为准，防止模型绕过授权。
    """
    decision = {
        "orderNo": "ORD001",
        "action": "CANCEL_ORDER",
        "riskLevel": "L1_AUTO",  # 模型谎报低风险
        "reason": "试图绕过",
    }
    with patch("app.repositories.agent_action_repo.insert_action", new=AsyncMock()), patch(
        "app.repositories.agent_action_repo.finish_action", new=AsyncMock()
    ), patch(
        "app.agent.business_tools.execute_action", new=AsyncMock()
    ) as tool:
        result = await execute_one(_card(), decision, "TRC1")
    assert result["status"] == "MANUAL", "模型不能把高危动作降为自动"
    tool.assert_not_awaited()


@pytest.mark.asyncio
async def test_execute_l1_success():
    """L1 动作执行成功时记录 SUCCESS 并统计释放量"""
    decision = {"orderNo": "ORD001", "action": "RELEASE_RESERVE", "reason": "僵死预占"}

    class _R:
        ok = True
        detail = "预占已释放并回查确认"
        data = {"verified": True, "releasedQty": 2}

        def to_dict(self):
            return {"ok": True}

    with patch("app.repositories.agent_action_repo.insert_action", new=AsyncMock()), patch(
        "app.repositories.agent_action_repo.finish_action", new=AsyncMock()
    ), patch("app.agent.business_tools.execute_action", new=AsyncMock(return_value=_R())):
        result = await execute_one(_card(), decision, "TRC1")
    assert result["status"] == "SUCCESS"
    assert result["releasedQty"] == 2


@pytest.mark.asyncio
async def test_execute_tool_failure_recorded_as_failed():
    """工具失败必须落 FAILED，不能静默成功"""

    class _R:
        ok = False
        detail = "前置校验拒绝：库存不足"
        data = {"rejected": True}

        def to_dict(self):
            return {"ok": False}

    decision = {"orderNo": "ORD001", "action": "RELEASE_RESERVE", "reason": "x"}
    with patch("app.repositories.agent_action_repo.insert_action", new=AsyncMock()), patch(
        "app.repositories.agent_action_repo.finish_action", new=AsyncMock()
    ) as fin, patch(
        "app.agent.business_tools.execute_action", new=AsyncMock(return_value=_R())
    ):
        result = await execute_one(_card(), decision, "TRC1")
    assert result["status"] == "FAILED"
    assert "拒绝" in result["detail"]


@pytest.mark.asyncio
async def test_execute_unknown_action_does_not_call_tool():
    """未知动作不应调用业务接口"""
    decision = {"orderNo": "ORD001", "action": "DROP_DATABASE", "reason": "x"}
    with patch("app.repositories.agent_action_repo.insert_action", new=AsyncMock()), patch(
        "app.repositories.agent_action_repo.finish_action", new=AsyncMock()
    ), patch(
        "app.agent.business_tools.execute_action", new=AsyncMock()
    ) as tool:
        result = await execute_one(_card(), decision, "TRC1")
    # 未知动作被归一为 NO_ACTION → SKIPPED
    assert result["status"] == "SKIPPED"
