from app.agent.inventory_rules import (
    calc_days_to_stockout,
    classify_risk,
    evaluate_inventory_risks,
    overall_alert_level,
)


def test_calc_days_to_stockout_zero_velocity():
    assert calc_days_to_stockout(100, 0) is None


def test_calc_days_to_stockout_normal():
    assert calc_days_to_stockout(120, 40) == 3.0


def test_classify_risk_critical():
    assert classify_risk(0.5, 3, 1) == "CRITICAL"


def test_classify_risk_warning():
    assert classify_risk(2.5, 3, 1) == "WARNING"


def test_classify_risk_none():
    assert classify_risk(5.0, 3, 1) is None


def test_evaluate_inventory_risks():
    stats = [
        {
            "warehouseId": 1,
            "skuCode": "SKU001",
            "skuName": "测试商品",
            "availableQty": 80,
            "redisAvailableQty": 80,
            "dailySalesVelocity": 40.0,
        },
        {
            "warehouseId": 1,
            "skuCode": "SKU002",
            "skuName": "安全商品",
            "availableQty": 500,
            "redisAvailableQty": 500,
            "dailySalesVelocity": 10.0,
        },
    ]
    risks = evaluate_inventory_risks(stats, warning_days=3, critical_days=1)
    assert len(risks) == 1
    assert risks[0]["skuCode"] == "SKU001"
    assert risks[0]["riskLevel"] == "WARNING"


def test_evaluate_low_stock_fallback_when_velocity_zero():
    stats = [
        {
            "warehouseId": 1,
            "skuCode": "SKU_STALE",
            "skuName": "滞销见底品",
            "availableQty": 3,
            "redisAvailableQty": 3,
            "dailySalesVelocity": 0,
        },
        {
            "warehouseId": 1,
            "skuCode": "SKU_SAFE",
            "skuName": "无销但库存充足",
            "availableQty": 100,
            "redisAvailableQty": 100,
            "dailySalesVelocity": 0,
        },
    ]
    risks = evaluate_inventory_risks(stats, warning_days=3, critical_days=1)
    assert len(risks) == 1
    assert risks[0]["skuCode"] == "SKU_STALE"
    assert risks[0]["riskLevel"] == "WARNING"
    assert risks[0]["reason"] == "极低库存兜底（近期无销量）"
    assert risks[0]["daysToStockout"] == 0.0


def test_evaluate_sort_critical_before_warning_even_if_days_larger():
    """CRITICAL 必须排在 WARNING（含 days=0 兜底）之前。"""
    stats = [
        {
            "warehouseId": 1,
            "skuCode": "SKU_WARN",
            "skuName": "兜底预警",
            "availableQty": 2,
            "redisAvailableQty": 2,
            "dailySalesVelocity": 0,
        },
        {
            "warehouseId": 1,
            "skuCode": "SKU_CRIT",
            "skuName": "即将断货",
            "availableQty": 40,
            "redisAvailableQty": 40,
            "dailySalesVelocity": 80.0,
        },
    ]
    risks = evaluate_inventory_risks(stats, warning_days=3, critical_days=1)
    assert risks[0]["skuCode"] == "SKU_CRIT"
    assert risks[0]["riskLevel"] == "CRITICAL"
    assert risks[1]["skuCode"] == "SKU_WARN"


def test_overall_alert_level():
    assert overall_alert_level([]) == "INFO"
    assert overall_alert_level([{"riskLevel": "WARNING"}]) == "WARNING"
    assert overall_alert_level([{"riskLevel": "WARNING"}, {"riskLevel": "CRITICAL"}]) == "CRITICAL"
