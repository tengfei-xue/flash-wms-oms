"""
履约异常卡点判定：把"看起来异常"的订单收敛为结构化卡点。

设计原则：
- 只做**判定**，不做决策。判定结果喂给 LLM，由模型决定处置动作。
- 每类卡点都有明确的判定条件与可解释的 reason，便于审计与人工复核。
- 判定逻辑保持纯函数，无 IO，可独立单测。
"""

from __future__ import annotations

from dataclasses import dataclass, field
from datetime import datetime
from enum import Enum
from typing import Any


class CardType(str, Enum):
    """履约卡点类型"""

    RESERVE_EXPIRED = "RESERVE_EXPIRED"      # 预占超时未释放：订单停在待支付，库存被长期锁定
    PAYMENT_TIMEOUT = "PAYMENT_TIMEOUT"      # 支付超时：超过支付窗口仍未支付
    STATUS_STUCK = "STATUS_STUCK"            # 状态机卡滞：履约中间态长时间无推进
    DELIVER_EXCEPTIONAL = "DELIVER_EXCEPTIONAL"  # 配送异常态


class PlanAction(str, Enum):
    """Agent 可执行的处置动作"""

    RELEASE_RESERVE = "RELEASE_RESERVE"  # 释放库存预占（可逆、幂等）
    CANCEL_ORDER = "CANCEL_ORDER"        # 取消订单（需人工确认）
    RETRY_DELIVER = "RETRY_DELIVER"      # 重试配送（可逆）
    NO_ACTION = "NO_ACTION"              # 无需处置


class RiskLevel(str, Enum):
    """动作风险等级"""

    L1_AUTO = "L1_AUTO"          # 低风险、可逆、幂等 → 自动执行
    L2_CONFIRM = "L2_CONFIRM"    # 中风险 → 需策略校验后执行
    L3_MANUAL = "L3_MANUAL"      # 高风险、不可逆 → 仅建议，人工执行


# 支付窗口：超过该时长未支付视为僵死订单（与业务约定一致）
PAYMENT_WINDOW_MINUTES = 30
# 履约中间态停滞阈值
STATUS_STUCK_MINUTES = 120

# 允许自动处置的订单状态（只有这些状态释放预占才安全）
RELEASABLE_ORDER_STATUSES = frozenset({"PENDING_PAYMENT"})
# 中间态（可能卡滞）
IN_FLIGHT_STATUSES = frozenset({"ALLOCATING", "PICKING", "PACKED", "WAITING_RIDER"})


@dataclass
class Card:
    """一个履约卡点"""

    order_no: str
    card_type: CardType
    warehouse_id: int | None = None
    order_status: str = ""
    age_minutes: int = 0
    reserve_qty: int = 0
    sku_codes: list[str] = field(default_factory=list)
    reason: str = ""
    # 由 LLM 填充
    plan_action: PlanAction | None = None
    risk_level: RiskLevel | None = None
    llm_reason: str = ""

    def to_dict(self) -> dict[str, Any]:
        return {
            "orderNo": self.order_no,
            "cardType": self.card_type.value,
            "warehouseId": self.warehouse_id,
            "orderStatus": self.order_status,
            "ageMinutes": self.age_minutes,
            "reserveQty": self.reserve_qty,
            "skuCodes": self.sku_codes,
            "reason": self.reason,
        }


def _age_minutes(created: datetime | str | None) -> int:
    """计算订单已存活分钟数"""
    if created is None:
        return 0
    if isinstance(created, str):
        for fmt in ("%Y-%m-%d %H:%M:%S", "%Y-%m-%dT%H:%M:%S"):
            try:
                created = datetime.strptime(created[:19], fmt)
                break
            except ValueError:
                continue
        else:
            return 0
    return max(0, int((datetime.now() - created).total_seconds() // 60))


def detect_card(order: dict[str, Any], reserve: dict[str, Any] | None = None) -> Card | None:
    """
    判定单个订单是否为卡点。

    Args:
        order: OMS 订单对象（含 orderNo / orderStatus / warehouseId / createTime）
        reserve: 该订单的预占记录（含 reserveQty / skuCodes），可为空

    Returns:
        Card 或 None（正常订单）
    """
    order_no = order.get("orderNo") or order.get("order_no") or ""
    if not order_no:
        return None

    status = str(
        order.get("orderStatus") or order.get("order_status") or order.get("status") or ""
    ).upper()
    warehouse_id = order.get("warehouseId") or order.get("warehouse_id")
    age = _age_minutes(order.get("createTime") or order.get("create_time"))
    reserve_qty = int((reserve or {}).get("reserveQty") or (reserve or {}).get("reserve_qty") or 0)
    sku_codes = list((reserve or {}).get("skuCodes") or (reserve or {}).get("sku_codes") or [])

    # 场景一：待支付超时 + 库存被锁 → 僵死预占
    if status in RELEASABLE_ORDER_STATUSES and age >= PAYMENT_WINDOW_MINUTES:
        if reserve_qty > 0:
            return Card(
                order_no=order_no,
                card_type=CardType.RESERVE_EXPIRED,
                warehouse_id=warehouse_id,
                order_status=status,
                age_minutes=age,
                reserve_qty=reserve_qty,
                sku_codes=sku_codes,
                reason=f"订单停留待支付 {age} 分钟，仍有 {reserve_qty} 件库存处于锁定态",
            )
        return Card(
            order_no=order_no,
            card_type=CardType.PAYMENT_TIMEOUT,
            warehouse_id=warehouse_id,
            order_status=status,
            age_minutes=age,
            reason=f"订单停留待支付 {age} 分钟，超过支付窗口但无库存锁定",
        )

    # 场景二：履约中间态停滞 → 状态机卡滞
    if status in IN_FLIGHT_STATUSES and age >= STATUS_STUCK_MINUTES:
        return Card(
            order_no=order_no,
            card_type=CardType.STATUS_STUCK,
            warehouse_id=warehouse_id,
            order_status=status,
            age_minutes=age,
            reserve_qty=reserve_qty,
            sku_codes=sku_codes,
            reason=f"订单处于 {status} 已 {age} 分钟，超过履约时限未见推进",
        )

    # 场景三：配送异常态
    if status == "DELIVER_EXCEPTIONAL":
        return Card(
            order_no=order_no,
            card_type=CardType.DELIVER_EXCEPTIONAL,
            warehouse_id=warehouse_id,
            order_status=status,
            age_minutes=age,
            reserve_qty=reserve_qty,
            sku_codes=sku_codes,
            reason="配送环节进入异常态，需重试或转人工",
        )

    return None


# 卡点类型 → 候选处置动作（供 LLM 选择，不在代码里硬编码唯一答案）
CANDIDATE_ACTIONS: dict[CardType, list[PlanAction]] = {
    CardType.RESERVE_EXPIRED: [PlanAction.RELEASE_RESERVE, PlanAction.CANCEL_ORDER, PlanAction.NO_ACTION],
    CardType.PAYMENT_TIMEOUT: [PlanAction.CANCEL_ORDER, PlanAction.NO_ACTION],
    CardType.STATUS_STUCK: [PlanAction.RETRY_DELIVER, PlanAction.NO_ACTION],
    CardType.DELIVER_EXCEPTIONAL: [PlanAction.RETRY_DELIVER, PlanAction.NO_ACTION],
}


# 动作 → 默认风险等级（不可逆动作强制人工）
ACTION_RISK: dict[PlanAction, RiskLevel] = {
    PlanAction.RELEASE_RESERVE: RiskLevel.L1_AUTO,   # 可逆 + 幂等，自动执行
    PlanAction.RETRY_DELIVER: RiskLevel.L2_CONFIRM,  # 需策略校验
    PlanAction.CANCEL_ORDER: RiskLevel.L3_MANUAL,    # 不可逆，仅建议
    PlanAction.NO_ACTION: RiskLevel.L1_AUTO,
}


def build_prompt_payload(cards: list[Card]) -> list[dict[str, Any]]:
    """把卡点列表压成给 LLM 的紧凑载荷，避免 token 膨胀"""
    payload: list[dict[str, Any]] = []
    for c in cards:
        payload.append(
            {
                "orderNo": c.order_no,
                "cardType": c.card_type.value,
                "orderStatus": c.order_status,
                "ageMinutes": c.age_minutes,
                "reserveQty": c.reserve_qty,
                "reason": c.reason,
                "candidates": [a.value for a in CANDIDATE_ACTIONS.get(c.card_type, [PlanAction.NO_ACTION])],
            }
        )
    return payload
