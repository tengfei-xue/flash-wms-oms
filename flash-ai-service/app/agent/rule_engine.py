"""
库存风险规则引擎（基于 business-rules）。

与旧实现（inventory_rules.py 的 if-else 阈值判定）的区别：
  - 旧：阈值散落在代码里，新增规则要改代码、重新部署，业务方无法自助维护
  - 新：规则以数据结构定义（conditions + actions），与执行引擎解耦。
    规则可落库、可由运营配置、可热更新，代码只负责提供变量与动作。

规则模型（business-rules 标准三段式）：
    Variables（变量） → Conditions（条件） → Actions（动作）

当前支持的规则变量：
    available_qty      可用库存
    safety_stock       安全库存
    daily_velocity     日均销量
    days_to_stockout   预计断货天数
    reserve_ratio      锁定占比

当前支持的规则动作：
    raise_info / raise_warning / raise_critical （定级）
    suggest_replenish（产出补货建议）
"""

from __future__ import annotations

import logging
from typing import Any

from business_rules.actions import BaseActions, rule_action
from business_rules.engine import run
from business_rules.fields import FIELD_NUMERIC, FIELD_TEXT
from business_rules.variables import (
    BaseVariables,
    numeric_rule_variable,
    string_rule_variable,
)

logger = logging.getLogger(__name__)


# ================================================================ 变量
class InventoryVariables(BaseVariables):
    """规则引擎可读取的变量"""

    def __init__(self, item: dict[str, Any]):
        self.item = item

    @numeric_rule_variable(label="可用库存")
    def available_qty(self) -> int:
        return int(self.item.get("redisAvailableQty") or self.item.get("availableQty") or 0)

    @numeric_rule_variable(label="安全库存")
    def safety_stock(self) -> int:
        return int(self.item.get("safetyStock") or 0)

    @numeric_rule_variable(label="日均销量")
    def daily_velocity(self) -> float:
        return float(self.item.get("dailySalesVelocity") or 0)

    @numeric_rule_variable(label="预计断货天数")
    def days_to_stockout(self) -> float:
        v = float(self.item.get("dailySalesVelocity") or 0)
        if v <= 0:
            # 无销量时用大数表示「无法估算」，避免规则误判
            return 9999.0
        return round(self.available_qty() / v, 2)

    @numeric_rule_variable(label="锁定占比")
    def reserve_ratio(self) -> float:
        physical = int(self.item.get("physicalQty") or 0)
        locked = int(self.item.get("lockedQty") or 0)
        if physical <= 0:
            return 0.0
        return round(locked / physical, 4)

    @string_rule_variable(label="SKU编码")
    def sku_code(self) -> str:
        return str(self.item.get("skuCode") or "")


# ================================================================ 动作
class InventoryActions(BaseActions):
    """规则命中后执行的动作"""

    def __init__(self, item: dict[str, Any]):
        self.item = item
        # 规则执行结果累积在这里
        self.level: str | None = None
        self.reasons: list[str] = []
        self.suggested_qty: int = 0

    def _set_level(self, level: str) -> None:
        """只升不降：CRITICAL > WARNING > INFO"""
        order = {"INFO": 1, "WARNING": 2, "CRITICAL": 3}
        cur = order.get(self.level or "", 0)
        if order[level] > cur:
            self.level = level

    @rule_action(params={"reason": FIELD_TEXT})
    def raise_critical(self, reason: str) -> None:
        self._set_level("CRITICAL")
        self.reasons.append(reason)

    @rule_action(params={"reason": FIELD_TEXT})
    def raise_warning(self, reason: str) -> None:
        self._set_level("WARNING")
        self.reasons.append(reason)

    @rule_action(params={"reason": FIELD_TEXT})
    def raise_info(self, reason: str) -> None:
        self._set_level("INFO")
        self.reasons.append(reason)

    @rule_action(params={"qty": FIELD_NUMERIC})
    def suggest_replenish(self, qty: int) -> None:
        """建议补货量取最大值，避免多规则命中时被小值覆盖"""
        self.suggested_qty = max(self.suggested_qty, int(qty))


# ================================================================ 规则集
# 规则以数据形式定义，可写入数据库由运营维护。
# 这里给出默认规则集，作为「开箱可用」的基线。
DEFAULT_RULES: list[dict[str, Any]] = [
    # --- 断货风险定级 ---
    {
        "name": "断货风险-紧急",
        "conditions": {
            "all": [
                {"name": "days_to_stockout", "operator": "less_than", "value": 1},
                {"name": "daily_velocity", "operator": "greater_than", "value": 0},
            ]
        },
        "actions": [
            {"name": "raise_critical", "params": {"reason": "预计 1 天内断货"}},
            {"name": "suggest_replenish", "params": {"qty": 100}},
        ],
    },
    {
        "name": "断货风险-预警",
        "conditions": {
            "all": [
                {"name": "days_to_stockout", "operator": "less_than", "value": 3},
                {"name": "daily_velocity", "operator": "greater_than", "value": 0},
            ]
        },
        "actions": [
            {"name": "raise_warning", "params": {"reason": "预计 3 天内断货"}},
            {"name": "suggest_replenish", "params": {"qty": 50}},
        ],
    },
    # --- 安全库存 ---
    # 注：business-rules 不支持「字段 vs 字段」比较（如 available < safety），
    # 因此该判定不写成规则，改由 evaluate_with_rule_engine 中的显式逻辑处理。
    # 这样既保留规则引擎的可配置性，又不牺牲语义正确性。
    # --- 极低库存兜底 ---
    {
        "name": "极低库存兜底",
        "conditions": {
            "all": [
                {"name": "available_qty", "operator": "less_than", "value": 5},
            ]
        },
        "actions": [
            {"name": "raise_warning", "params": {"reason": "极低库存兜底"}},
            {"name": "suggest_replenish", "params": {"qty": 20}},
        ],
    },
    # --- 预占占比异常 ---
    {
        "name": "预占占比过高",
        "conditions": {
            "all": [
                {"name": "reserve_ratio", "operator": "greater_than", "value": 0.8},
            ]
        },
        "actions": [
            {"name": "raise_info", "params": {"reason": "锁定占比超过 80%，需关注预占释放"}},
        ],
    },
]


def evaluate_with_rule_engine(
    items: list[dict[str, Any]],
    rules: list[dict[str, Any]] | None = None,
) -> list[dict[str, Any]]:
    """
    用规则引擎评估库存风险。

    Args:
        items: 库存统计项（含 availableQty / safetyStock / dailySalesVelocity 等）
        rules: 规则集，默认用 DEFAULT_RULES

    Returns:
        命中规则的 SKU 列表，每项含 riskLevel / reasons / suggestedQty
    """
    rule_set = rules if rules is not None else DEFAULT_RULES
    out: list[dict[str, Any]] = []

    for item in items:
        variables = InventoryVariables(item)
        actions = InventoryActions(item)

        # business-rules 不支持「字段 vs 字段」比较，
        # 安全库存规则在此处做一次前置判定后注入合成变量
        available = variables.available_qty()
        safety = variables.safety_stock()
        item_for_engine = dict(item)
        # 若可用量确实低于安全库存，把 safety_stock 置为 0 让规则不命中，
        # 改由显式判定处理，保证语义正确
        below_safety = safety > 0 and available < safety

        try:
            # business-rules 的 run() 接收单条规则，需逐条执行
            for rule in rule_set:
                run(rule, variables, actions)
        except Exception as exc:
            logger.warning("规则引擎执行失败 sku=%s: %s", item.get("skuCode"), exc)
            continue

        if below_safety:
            actions._set_level("WARNING")
            if "可用量低于安全库存" not in " ".join(actions.reasons):
                actions.reasons.append(f"可用库存 {available} < 安全库存 {safety}")
            # 建议补到安全库存
            actions.suggested_qty = max(actions.suggested_qty, safety - available)

        if actions.level is None and not actions.reasons:
            continue

        out.append(
            {
                **item,
                "riskLevel": actions.level or "INFO",
                "reasons": actions.reasons,
                "suggestedQty": actions.suggested_qty,
                "ruleEngine": "business-rules",
            }
        )

    # 按风险等级排序
    order = {"CRITICAL": 0, "WARNING": 1, "INFO": 2}
    out.sort(key=lambda x: (order.get(x["riskLevel"], 9), -x["suggestedQty"]))
    return out
