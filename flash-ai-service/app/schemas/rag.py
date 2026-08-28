from pydantic import BaseModel, ConfigDict, Field


class RagSuggestRequest(BaseModel):
    model_config = ConfigDict(populate_by_name=True)

    order_no: str = Field(..., alias="orderNo", description="订单号")
    complaint: str = Field(..., description="用户投诉内容")
    session_id: str | None = Field(None, alias="sessionId", description="多轮会话 ID")


class OrderItemContext(BaseModel):
    model_config = ConfigDict(populate_by_name=True)

    sku_code: str = Field(..., alias="skuCode")
    quantity: int


class OrderContext(BaseModel):
    model_config = ConfigDict(populate_by_name=True)

    status: str
    warehouse_id: int | None = Field(None, alias="warehouseId")
    total_amount: float | None = Field(None, alias="totalAmount")
    items: list[OrderItemContext] = Field(default_factory=list)
    status_logs: list[dict] = Field(default_factory=list, alias="statusLogs")


class EscalationEmail(BaseModel):
    subject: str
    body: str


class Suggestion(BaseModel):
    model_config = ConfigDict(populate_by_name=True)

    user_reply: str = Field(..., alias="userReply")
    escalation_email: EscalationEmail = Field(..., alias="escalationEmail")
    need_human_handoff: bool = Field(False, alias="needHumanHandoff")


class RagMeta(BaseModel):
    model_config = ConfigDict(populate_by_name=True)

    data_source: str = Field(..., alias="dataSource")
    generation_source: str = Field(..., alias="generationSource")
    llm_model: str | None = Field(None, alias="llmModel")
    prompt_version: str | None = Field(None, alias="promptVersion")
    session_id: str | None = Field(None, alias="sessionId")


class RagSuggestResult(BaseModel):
    model_config = ConfigDict(populate_by_name=True)

    order_no: str = Field(..., alias="orderNo")
    order_context: OrderContext = Field(..., alias="orderContext")
    suggestion: Suggestion
    referenced_sops: list[str] = Field(..., alias="referencedSops")
    meta: RagMeta
