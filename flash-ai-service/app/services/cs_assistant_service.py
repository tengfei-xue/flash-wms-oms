import json
import logging
import re

from app.clients.oms_client import OmsClient
from app.core.config import settings
from app.core.exceptions import LlmUnavailableError, NotFoundError
from app.core.llm import get_llm, is_llm_configured
from app.rag.prompts import CS_ASSISTANT_PROMPT
from app.rag.sop_loader import load_sop_documents
from app.rag.sop_retriever import retrieve_sop
from app.schemas.rag import (
    EscalationEmail,
    OrderContext,
    OrderItemContext,
    RagMeta,
    RagSuggestResult,
    Suggestion,
)


""" 客服建议服务，负责生成客服建议 """

# 初始化日志记录器
logger = logging.getLogger(__name__)

# 初始化SOP缓存,用于存储SOP文档内容
_sop_cache: list[dict] | None = None


def get_sop_documents() -> list[dict]:
    """获取SOP文档内容"""
    global _sop_cache
    if _sop_cache is None:
        _sop_cache = load_sop_documents()
    return _sop_cache


def _build_order_context(order: dict, status_logs: list[dict]) -> OrderContext:
    """构建订单上下文"""
    items = [
        OrderItemContext(sku_code=i.get("skuCode", ""), quantity=i.get("quantity", 0))
        for i in order.get("items", [])
    ]
    status = order.get("status", "UNKNOWN")
    if hasattr(status, "value"):
        status = status.value
    total = order.get("totalAmount")
    return OrderContext(
        status=str(status),
        warehouse_id=order.get("warehouseId"),
        total_amount=float(total) if total is not None else None,
        items=items,
        status_logs=status_logs,
    )


def _parse_llm_json(content: str) -> dict | None:
    """解析LLM生成的JSON内容"""
    text = content.strip()
    fence = re.search(r"```(?:json)?\s*([\s\S]*?)```", text)
    if fence:
        text = fence.group(1).strip()
    try:
        return json.loads(text)
    except json.JSONDecodeError:
        return None


def _fallback_suggestion(order_no: str, complaint: str, sops: list[dict]) -> Suggestion:
    """生成客服建议的降级方案"""
    sop_hint = f"请参考 SOP「{sops[0]['title']}」优先处理。" if sops else "请按站点标准流程优先处理。"
    return Suggestion(
        # user_reply: 回复给客户的文本内容
        user_reply=(
            f"非常抱歉给您带来不便。我们已关注到您关于「{complaint[:30]}」的反馈，"
            f"订单 {order_no} 正在加急跟进处理，请您稍候。"
        ),
        # escalation_email: 催促邮件的标题和正文内容，该邮件会发送给商家催促处理
        escalation_email=EscalationEmail(
            subject=f"【催配送】订单 {order_no}",
            body=f"用户投诉：{complaint}\n{sop_hint}并及时回传处理结果。",
        ),
    )


async def generate_cs_suggestion(order_no: str, complaint: str) -> RagSuggestResult:
    """
    客服 RAG 主流程：OMS 订单上下文 + SOP 检索 + LLM 生成。
    订单不存在抛 NotFoundError；OMS 不可用抛 DownstreamError；LLM 失败降级模板。
    Args:
        order_no: 订单号
        complaint: 客户投诉内容
    Returns:
        RagSuggestResult: 基于RAG的客服建议结果
    """
    # 初始化OMS客户端，用于获取订单上下文
    oms_client = OmsClient()
    # 调用OMS客户端的get_order方法，获取订单信息
    order = await oms_client.get_order(order_no)
    try:
        # 调用OMS客户端的get_status_logs方法，获取订单状态日志
        status_logs = await oms_client.get_status_logs(order_no)
    except Exception as exc:
        # 状态日志失败不阻断主流程，降级为空列表
        logger.warning("拉取订单状态日志失败，继续生成建议: %s", exc)
        status_logs = []
    # 根据订单信息和状态日志，构建订单上下文
    order_context = _build_order_context(order, status_logs)
    # 调用SOP检索器，根据客户投诉内容检索相关的SOP文档
    sops = retrieve_sop(complaint, get_sop_documents())
    # 将SOP文档内容拼接成字符串
    sop_text = "\n".join(f"- {s['title']}: {s['content']}" for s in sops) if sops else "（无匹配 SOP，仅依据订单上下文）"

    # 初始化数据生成来源，默认为规则生成
    generation_source = "rules"
    # 初始化LLM模型，默认为None
    llm_model = None
    # 初始化客服建议，默认使用降级方案
    suggestion = _fallback_suggestion(order_no, complaint, sops)

    if is_llm_configured():
        try:
            llm = get_llm()
            llm_model = settings.openai_model
            # 构建客服建议提示词
            prompt = CS_ASSISTANT_PROMPT.format(
                order_context_json=json.dumps(
                    order_context.model_dump(by_alias=True), ensure_ascii=False
                ),
                complaint=complaint,
                sop_text=sop_text,
            )
            # 调用LLM模型，生成客服建议
            response = await llm.ainvoke(prompt)
            # 获取LLM生成的内容
            content = response.content if hasattr(response, "content") else str(response)
            # 解析LLM生成的JSON内容
            parsed = _parse_llm_json(content)
            # 如果解析成功，且包含userReply和escalationEmail字段，则更新客服建议
            if parsed and "userReply" in parsed and "escalationEmail" in parsed:
                email = parsed["escalationEmail"]
                suggestion = Suggestion(
                    user_reply=parsed["userReply"],
                    escalation_email=EscalationEmail(
                        subject=email.get("subject", f"【催配送】订单 {order_no}"),
                        body=email.get("body", ""),
                    ),
                )
                generation_source = "llm" # 更新生成来源为LLM
            else:
                logger.warning("LLM 输出 JSON 解析失败，使用模板降级")
        except LlmUnavailableError:
            pass
        except Exception as exc:
            logger.warning("LLM 客服建议生成失败，使用模板降级: %s", exc)

    return RagSuggestResult(
        order_no=order_no,
        order_context=order_context,
        suggestion=suggestion,
        referenced_sops=[s["title"] for s in sops],
        meta=RagMeta(
            data_source="oms",
            generation_source=generation_source,
            llm_model=llm_model,
        ),
    )
