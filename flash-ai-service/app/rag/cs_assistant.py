from app.clients.oms_client import OmsClient
from app.core.llm import get_llm
from app.rag.sop_retriever import retrieve_sop

"""
CS建议生成，根据订单信息和用户投诉，生成安抚话术和催单邮件模板
"""


async def generate_cs_suggestion(order_no: str, complaint: str) -> dict:
    oms_client = OmsClient()
    order = await oms_client.get_order(order_no)
    if order is None:
        order = {
            "orderNo": order_no,
            "status": "DELIVERING",
            "delayReason": "配送延迟",
        }

    sops = retrieve_sop(complaint)
    sop_text = "\n".join(f"- {s['title']}: {s['content']}" for s in sops)

    prompt = (
        "你是即时零售客服助手。结合订单上下文和标准 SOP，生成：\n"
        "1) 安抚话术（给用户）\n"
        "2) 催单邮件模板（给站点/物流）\n\n"
        f"订单信息: {order}\n"
        f"用户投诉: {complaint}\n"
        f"参考 SOP:\n{sop_text}"
    )

    try:
        llm = get_llm()
        response = await llm.ainvoke(prompt)
        content = response.content if hasattr(response, "content") else str(response)
        return {
            "orderNo": order_no,
            "suggestion": content,
            "referencedSops": [s["title"] for s in sops],
            "source": "llm",
        }
    except Exception as exc:
        return {
            "orderNo": order_no,
            "suggestion": (
                f"【Mock 安抚话术】非常抱歉让您久等了，您的订单 {order_no} 因配送高峰正在加急处理中，"
                f"我们已为您升级催单优先级。\n\n"
                f"【Mock 催单邮件】主题：订单 {order_no} 催配送\n"
                f"内容：用户投诉配送延迟，请站点优先安排骑手并完成回传。\n\n"
                f"(LLM 未配置或调用失败: {exc})"
            ),
            "referencedSops": [s["title"] for s in sops],
            "source": "mock",
        }
