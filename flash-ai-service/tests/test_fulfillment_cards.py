"""履约卡点判定单测（纯函数，不依赖任何外部服务）"""

from datetime import datetime, timedelta

from app.agent.fulfillment_cards import (
    ACTION_RISK,
    CANDIDATE_ACTIONS,
    PAYMENT_WINDOW_MINUTES,
    STATUS_STUCK_MINUTES,
    CardType,
    PlanAction,
    RiskLevel,
    build_prompt_payload,
    detect_card,
)


def _order(status: str, age_min: int, **extra):
    """构造订单对象，createTime 按 age_min 回推"""
    return {
        "orderNo": "ORD001",
        "orderStatus": status,
        "warehouseId": 1,
        "createTime": datetime.now() - timedelta(minutes=age_min),
        **extra,
    }


# ---------------------------------------------------------------- 卡点识别
def test_pending_payment_with_reserve_over_window_is_reserve_expired():
    """待支付超窗口 + 有锁定 → 僵死预占（最典型场景）"""
    card = detect_card(
        _order("PENDING_PAYMENT", PAYMENT_WINDOW_MINUTES + 10),
        {"reserveQty": 3, "skuCodes": ["SKU001"]},
    )
    assert card is not None
    assert card.card_type == CardType.RESERVE_EXPIRED
    assert card.reserve_qty == 3
    assert card.sku_codes == ["SKU001"]


def test_pending_payment_without_reserve_is_payment_timeout():
    """待支付超窗口但无锁定 → 支付超时（无库存可释放）"""
    card = detect_card(
        _order("PENDING_PAYMENT", PAYMENT_WINDOW_MINUTES + 10),
        {"reserveQty": 0, "skuCodes": []},
    )
    assert card is not None
    assert card.card_type == CardType.PAYMENT_TIMEOUT
    assert card.reserve_qty == 0


def test_pending_payment_within_window_is_not_a_card():
    """未超支付窗口不应误判为卡点"""
    card = detect_card(
        _order("PENDING_PAYMENT", PAYMENT_WINDOW_MINUTES - 5),
        {"reserveQty": 1, "skuCodes": ["SKU001"]},
    )
    assert card is None


def test_in_flight_status_stuck_is_detected():
    """履约中间态长时间无推进 → 状态机卡滞"""
    card = detect_card(_order("PICKING", STATUS_STUCK_MINUTES + 30))
    assert card is not None
    assert card.card_type == CardType.STATUS_STUCK


def test_in_flight_status_within_threshold_is_not_a_card():
    """中间态未超时限不判定卡点"""
    assert detect_card(_order("PICKING", 10)) is None


def test_deliver_exceptional_is_detected():
    """配送异常态无需等待时长直接判定"""
    card = detect_card(_order("DELIVER_EXCEPTIONAL", 1))
    assert card is not None
    assert card.card_type == CardType.DELIVER_EXCEPTIONAL


def test_normal_status_is_not_a_card():
    """正常履约状态不判定卡点"""
    assert detect_card(_order("DELIVERING", 10)) is None
    assert detect_card(_order("SIGNED", 1000)) is None


def test_missing_order_no_returns_none():
    """无订单号直接返回 None，避免脏数据流入"""
    assert detect_card({"orderStatus": "PENDING_PAYMENT"}, None) is None


def test_status_field_fallback():
    """兼容 status / orderStatus 两种字段命名"""
    card = detect_card(
        {
            "orderNo": "ORD9",
            "status": "DELIVER_EXCEPTIONAL",
            "createTime": datetime.now(),
        }
    )
    assert card is not None
    assert card.card_type == CardType.DELIVER_EXCEPTIONAL


# ---------------------------------------------------------------- 风险与候选
def test_release_reserve_is_low_risk_auto():
    """释放预占可逆且幂等 → L1 自动执行"""
    assert ACTION_RISK[PlanAction.RELEASE_RESERVE] == RiskLevel.L1_AUTO


def test_cancel_order_is_high_risk_manual():
    """取消订单不可逆 → L3 仅建议，必须人工"""
    assert ACTION_RISK[PlanAction.CANCEL_ORDER] == RiskLevel.L3_MANUAL


def test_retry_deliver_needs_confirmation():
    """重试配送需策略校验 → L2"""
    assert ACTION_RISK[PlanAction.RETRY_DELIVER] == RiskLevel.L2_CONFIRM


def test_candidate_actions_cover_card_types():
    """每个卡点类型都必须有候选动作，否则 LLM 无从选择"""
    for card_type in CardType:
        assert card_type in CANDIDATE_ACTIONS, f"{card_type} 缺少候选动作"
        assert CANDIDATE_ACTIONS[card_type], f"{card_type} 候选动作为空"


# ---------------------------------------------------------------- Prompt 载荷
def test_build_prompt_payload_is_compact():
    """喂给 LLM 的载荷必须精简，避免 reasoning token 膨胀导致输出截断"""
    card = detect_card(
        _order("PENDING_PAYMENT", 200),
        {"reserveQty": 2, "skuCodes": ["SKU001"]},
    )
    payload = build_prompt_payload([card])
    assert len(payload) == 1
    item = payload[0]
    assert item["orderNo"] == "ORD001"
    assert item["cardType"] == CardType.RESERVE_EXPIRED.value
    assert "candidates" in item
    # 不应携带大字段（如完整订单快照）
    assert "items" not in item
    assert "statusLogs" not in item
