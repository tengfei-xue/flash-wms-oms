from pydantic import BaseModel, ConfigDict, Field


class RiskItem(BaseModel):
    """断货风险SKU"""
    model_config = ConfigDict(populate_by_name=True)

    warehouse_id: int = Field(..., alias="warehouseId")
    sku_code: str = Field(..., alias="skuCode")
    sku_name: str = Field(..., alias="skuName")
    available_qty: int = Field(..., alias="availableQty")
    redis_available_qty: int = Field(..., alias="redisAvailableQty")
    daily_sales_velocity: float = Field(..., alias="dailySalesVelocity")
    days_to_stockout: float = Field(..., alias="daysToStockout")
    risk_level: str = Field(..., alias="riskLevel")
    reason: str | None = Field(None, alias="reason")
    safety_stock: int = Field(0, alias="safetyStock")


class AlertMeta(BaseModel):
    """预警元数据：数据来源与报告生成方式分开，避免语义混淆。"""

    model_config = ConfigDict(populate_by_name=True)

    data_source: str = Field(..., alias="dataSource")
    generation_source: str = Field(..., alias="generationSource")
    llm_model: str | None = Field(None, alias="llmModel")
    rule_threshold_days: int = Field(..., alias="ruleThresholdDays")
    prompt_version: str | None = Field(None, alias="promptVersion")


class AlertResult(BaseModel):
    """预警结果"""

    model_config = ConfigDict(populate_by_name=True)
    # 生成时间
    generated_at: str = Field(..., alias="generatedAt")
    # 预警等级
    level: str
    # 预警摘要
    summary: str
    # 预警详情
    items: list[RiskItem]
    # 预警元数据
    meta: AlertMeta
