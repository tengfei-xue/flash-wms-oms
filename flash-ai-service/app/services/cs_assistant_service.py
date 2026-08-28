""" 客服建议服务，负责生成客服建议 """
import json
import logging
import re

from app.clients.oms_client import OmsClient
from app.core.config import settings
from app.core.exceptions import LlmUnavailableError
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
from app.repositories.cs_suggestion_repo import insert_cs_suggestion_log
from app.services.cs_session import append_turn, compress_history

# 初始化日志记录器
logger = logging.getLogger(__name__)

# 初始化SOP缓存,用于存储SOP文档内容
_sop_cache: list[dict] | None = None

_ORDER_STATUS_BY_ORDINAL: tuple[str, ...] = (
    "PENDING_PAYMENT",
    "PAID",
    "ALLOCATING",
    "PICKING",
    "PACKED",
    "WAITING_RIDER",
    "DELIVERING",
    "SIGNED",
    "CANCELLED",
    "WMS_PROCESSING",
    "WMS_EXCEPTIONAL",
    "DELIVER_PROCESSING",
    "DELIVER_EXCEPTIONAL",
)


def get_sop_documents() -> list[dict]:
    """获取SOP文档内容"""
    global _sop_cache
    if _sop_cache is None:
        _sop_cache = load_sop_documents()
    return _sop_cache


def _normalize_order_status(status) -> str:
    """将订单状态规范为枚举名字符串"""

    # 兼容枚举对象（若上游已反序列化为带 value 的对象）
    if hasattr(status, "value"):
        status = status.value
    # 瘦详情：status 为 ordinal 整数
    if isinstance(status, int):
        if 0 <= status < len(_ORDER_STATUS_BY_ORDINAL):
            return _ORDER_STATUS_BY_ORDINAL[status]
        logger.warning("无法识别的订单状态 ordinal=%s，回退为 UNKNOWN", status)
        return "UNKNOWN"
    if status is None:
        return "UNKNOWN"
    return str(status)


def _build_order_context(order: dict, status_logs: list[dict]) -> OrderContext:
    """构建订单上下文"""
    
    # 首先获取订单状态
    raw_status = order.get("status", "UNKNOWN")
    # 判断订单详情是否为瘦响应
    is_brief = isinstance(raw_status, int) or (
        order.get("totalAmount") is None and order.get("totalPrice") is not None
    )
    # 如果订单详情为瘦响应，则打印警告
    if is_brief:
        logger.warning(
            "订单详情为瘦响应（status=%s totalPrice=%s），已做兼容映射；请确认走富详情 GET /orders/{orderNo}",
            raw_status,
            order.get("totalPrice"),
        )

    # 将订单状态规范为枚举名字符串
    status = _normalize_order_status(raw_status)

    # 订单总金额
    total = order.get("totalAmount")
    if total is None and order.get("totalPrice") is not None:
        total = order.get("totalPrice")

    items = [
        OrderItemContext(sku_code=i.get("skuCode", ""), quantity=i.get("quantity", 0))
        for i in order.get("items", [])
    ]
    return OrderContext(
        status=status,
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
    if not sops:
        return Suggestion(
            user_reply=(
                f"非常抱歉。关于订单 {order_no} 的问题「{complaint[:30]}」，"
                f"当前知识库暂无匹配标准话术，建议转接人工客服为您跟进。"
            ),
            escalation_email=EscalationEmail(
                subject=f"【人工转接】订单 {order_no}",
                body=f"用户投诉：{complaint}\n系统未命中 SOP，请人工优先处理。",
            ),
            need_human_handoff=True,
        )
    return Suggestion(
        user_reply=(
            f"非常抱歉给您带来不便。我们已关注到您关于「{complaint[:30]}」的反馈，"
            f"订单 {order_no} 正在加急跟进处理，请您稍候。"
        ),
        # escalation_email: 催促邮件的标题和正文内容，该邮件会发送给商家催促处理
        escalation_email=EscalationEmail(
            subject=f"【催配送】订单 {order_no}",
            body=f"用户投诉：{complaint}\n请参考 SOP「{sops[0]['title']}」优先处理并及时回传。",
        ),
        need_human_handoff=False,
    )


async def generate_cs_suggestion(
    order_no: str,
    complaint: str,
    session_id: str | None = None,
) -> RagSuggestResult:
    """生成客服建议
    Args:
        order_no (str): 订单号
        complaint (str): 投诉内容
        session_id (str | None): 会话ID，可选

    Returns:
        RagSuggestResult: 客服建议结果
    """
    oms_client = OmsClient()
    order = await oms_client.get_order(order_no)
    try:
        # 拉取订单状态日志
        status_logs = await oms_client.get_status_logs(order_no)
    except Exception as exc:
        logger.warning("拉取订单状态日志失败，继续生成建议: %s", exc)
        status_logs = []
    # 构建订单上下文
    order_context = _build_order_context(order, status_logs)
    # 根据投诉内容和订单状态检索匹配的SOP
    sops = retrieve_sop(
        complaint,
        get_sop_documents(),
        order_status=order_context.status,
    )
    if not sops:
        logger.info("SOP 未命中 query=%s orderNo=%s status=%s", complaint[:80], order_no, order_context.status)

    history_text = ""
    # 如果会话ID存在，则追加投诉内容到会话历史中
    if session_id:
        history = await append_turn(session_id, "user", f"订单{order_no}: {complaint}")
        history_text = compress_history(history[:-1])  # 不含本轮刚追加的

    sop_text = (
        "\n".join(f"- {s['title']}: {s['content']}" for s in sops)
        if sops
        else "（无匹配 SOP，请明确建议人工转接，勿编造政策）"
    )
    if history_text:
        sop_text = f"历史对话摘要：\n{history_text}\n\n参考 SOP：\n{sop_text}"

    generation_source = "rules"
    llm_model = None
    suggestion = _fallback_suggestion(order_no, complaint, sops)

    if is_llm_configured():
        try:
            llm = get_llm()
            llm_model = settings.openai_model
            # 发给 LLM 的上下文做瘦身：完整 statusLogs 仅保留最近 3 条，降低 token 与延迟
            llm_context = order_context.model_dump(by_alias=True)
            logs = llm_context.get("statusLogs") or []
            if len(logs) > 3:
                llm_context["statusLogs"] = logs[:3]
            prompt = CS_ASSISTANT_PROMPT.format(
                order_context_json=json.dumps(llm_context, ensure_ascii=False),
                complaint=complaint,
                sop_text=sop_text,
            )
            response = await llm.ainvoke(prompt)
            content = response.content if hasattr(response, "content") else str(response)
            parsed = _parse_llm_json(content)
            if parsed and "userReply" in parsed and "escalationEmail" in parsed:
                email = parsed["escalationEmail"]
                suggestion = Suggestion(
                    user_reply=parsed["userReply"],
                    escalation_email=EscalationEmail(
                        subject=email.get("subject", f"【催配送】订单 {order_no}"),
                        body=email.get("body", ""),
                    ),
                    need_human_handoff=not bool(sops),
                )
                generation_source = "llm"
            else:
                logger.warning("LLM 输出 JSON 解析失败，使用模板降级")
        except LlmUnavailableError:
            pass
        except Exception as exc:
            logger.warning("LLM 客服建议生成失败，使用模板降级: %s", exc)

    # 如果会话ID存在，则追加客服建议内容到会话历史中
    if session_id:
        await append_turn(session_id, "assistant", suggestion.user_reply)

    referenced = [s["title"] for s in sops]
    # 落库审计：失败只打日志，不阻断主流程
    try:
        await insert_cs_suggestion_log(
            order_no=order_no,
            complaint=complaint,
            suggestion=suggestion.user_reply,
            referenced_sops=referenced,
            source=generation_source,
        )
    except Exception as exc:
        logger.warning("客服建议落库失败，不影响返回: %s", exc)

    # 返回客服建议结果
    return RagSuggestResult(
        order_no=order_no,
        order_context=order_context,
        suggestion=suggestion,
        referenced_sops=referenced,
        meta=RagMeta(
            data_source="oms",
            generation_source=generation_source,
            llm_model=llm_model,
            prompt_version=settings.cs_prompt_version,
            session_id=session_id,
        ),
    )
