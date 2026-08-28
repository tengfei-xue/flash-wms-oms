from typing import Any

from app.core.config import settings


""" 库存预警规则引擎，负责计算库存预警等级和摘要 """


# 风险等级
RISK_INFO = "INFO"
RISK_WARNING = "WARNING"
RISK_CRITICAL = "CRITICAL"

# 低库存阈值
LOW_STOCK_ABSOLUTE_THRESHOLD = 5
# 低库存兜底原因
LOW_STOCK_FALLBACK_REASON = "极低库存兜底（近期无销量）"
BELOW_SAFETY_STOCK_REASON = "低于安全库存"

# 风险等级排序
_LEVEL_SORT_ORDER = {
    RISK_CRITICAL: 0,
    RISK_WARNING: 1,
    RISK_INFO: 2,
}


def calc_days_to_stockout(available_qty: int, daily_velocity: float) -> float | None:
    """计算预计断货天数；velocity=0 时无法估算，返回 None。"""
    if daily_velocity <= 0:
        return None
    return round(available_qty / daily_velocity, 2)


def classify_risk(days_to_stockout: float | None, warning_days: int, critical_days: int) -> str | None:
    """按断货天数分级；None 表示不计入风险列表。"""
    if days_to_stockout is None:
        return None
    if days_to_stockout <= critical_days:
        return RISK_CRITICAL
    if days_to_stockout <= warning_days:
        return RISK_WARNING
    return None



def evaluate_inventory_risks(
    stats: list[dict[str, Any]],
    warning_days: int | None = None,
    critical_days: int | None = None,
    low_stock_threshold: int = LOW_STOCK_ABSOLUTE_THRESHOLD,
) -> list[dict[str, Any]]:
    """
        从 WMS stats 中筛选断货风险 SKU。
        Args:
            stats: WMS 库存统计数据列表
            warning_days: 预警天数
            critical_days: 严重预警天数
            low_stock_threshold: 低库存阈值
        Returns:
            list[dict[str, Any]]: 断货风险SKU列表
        """

    # 获取预警天数和严重预警天数
    default_warn = warning_days if warning_days is not None else settings.alert_risk_threshold_days
    default_crit = critical_days if critical_days is not None else settings.alert_critical_threshold_days

    # 初始化一个空列表，用于存储断货风险SKU
    risks: list[dict[str, Any]] = []
    for item in stats:
        warehouse_id = item.get("warehouseId")

        # 优先获取redis缓存的库存数量，如果redis缓存的库存数量为空，则获取WMS的可用库存数量
        available = int(item.get("redisAvailableQty", item.get("availableQty", 0))) 
        # 获取日均销量
        velocity = float(item.get("dailySalesVelocity", 0)) 
        # 获取安全库存
        safety_stock = int(item.get("safetyStock", 0) or 0)
        # 计算预计断货天数
        days = calc_days_to_stockout(available, velocity)
        # 根据预计断货天数，判断风险等级
        level = classify_risk(days, default_warn, default_crit)
        # 初始化一个空字符串，用于存储风险原因
        reason: str | None = None

        # 可用量低于安全库存：至少 WARNING
        if safety_stock > 0 and available < safety_stock:
            if level is None or _LEVEL_SORT_ORDER[level] > _LEVEL_SORT_ORDER[RISK_WARNING]:
                level = RISK_WARNING
            reason = BELOW_SAFETY_STOCK_REASON
            # 预计断货天数为 None 时，设为 0.0
            if days is None:
                days = 0.0

        # 低库存兜底
        if level is None and velocity <= 0 and available < low_stock_threshold:
            level = RISK_WARNING
            days = 0.0
            reason = LOW_STOCK_FALLBACK_REASON

        if level is None:
            continue

        risk: dict[str, Any] = {
            "warehouseId": warehouse_id,
            "skuCode": item.get("skuCode"),
            "skuName": item.get("skuName", item.get("skuCode")),
            "availableQty": item.get("availableQty", 0),
            "redisAvailableQty": available,
            "dailySalesVelocity": velocity,
            "daysToStockout": days if days is not None else 0.0,
            "riskLevel": level,
            "safetyStock": safety_stock,
        }
        if reason:
            risk["reason"] = reason
        risks.append(risk)

    # 按风险等级和预计断货天数排序
    risks.sort(
        key=lambda x: (
            _LEVEL_SORT_ORDER.get(x["riskLevel"], 9),
            x["daysToStockout"] if x["daysToStockout"] is not None else float("inf"),
        )
    )
    return risks


def overall_alert_level(risk_items: list[dict[str, Any]]) -> str:
    """根据断货风险SKU列表，计算整体预警等级"""
    if not risk_items: # 如果断货风险SKU列表为空，则返回INFO等级
        return RISK_INFO
    if any(item["riskLevel"] == RISK_CRITICAL for item in risk_items): # 如果断货风险SKU列表中存在CRITICAL等级的SKU，则返回CRITICAL等级
        return RISK_CRITICAL    
    return RISK_WARNING # 否则返回WARNING等级


def build_rules_summary(risk_items: list[dict[str, Any]]) -> str:
    """根据断货风险SKU列表，构建规则摘要"""
    if not risk_items:
        return "当前无断货风险 SKU"
    count = len(risk_items)
    top = risk_items[0]
    if top.get("reason") in (LOW_STOCK_FALLBACK_REASON, BELOW_SAFETY_STOCK_REASON):
        detail = (
            f"最紧迫为 {top['skuCode']}（{top['skuName']}），"
            f"可用库存 {top['redisAvailableQty']}，原因：{top['reason']}。"
        )
    else:
        detail = (
            f"最紧迫为 {top['skuCode']}（{top['skuName']}），"
            f"预计 {top['daysToStockout']} 天内断货，建议优先补货。"
        )
    return f"检测到 {count} 个 SKU 存在断货风险；{detail}"


def aggregate_by_warehouse(risk_items: list[dict[str, Any]]) -> list[dict[str, Any]]:
    """仓维度运营日报聚合
        Args:
            risk_items: 断货风险SKU列表
        Returns:
            list[dict[str, Any]]: 仓库维度聚合结果列表
    """
    # 首先创建一个空字典，用于存储每个仓库的聚合结果
    buckets: dict[Any, dict[str, Any]] = {}
    for item in risk_items:
        wid = item.get("warehouseId")

        bucket = buckets.setdefault(
            wid,
            {"warehouseId": wid, "criticalCount": 0, "warningCount": 0, "topSkus": []},
        )
        if item["riskLevel"] == RISK_CRITICAL:
            bucket["criticalCount"] += 1
        else:
            bucket["warningCount"] += 1
        # 将当前SKU添加到仓库的topSkus列表中，最多添加5个
        if len(bucket["topSkus"]) < 5:
            bucket["topSkus"].append(
                {
                    "skuCode": item.get("skuCode"),
                    "skuName": item.get("skuName"),
                    "riskLevel": item.get("riskLevel"),
                    "daysToStockout": item.get("daysToStockout"),
                }
            )
    return list(buckets.values())
