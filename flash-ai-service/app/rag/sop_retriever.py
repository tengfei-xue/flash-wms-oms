"""SOP 检索 """
SOP_DOCUMENTS = [
    {
        "id": "sop_weather_delay",
        "title": "天气原因配送延迟",
        "content": (
            "向用户说明因极端天气骑手安全优先，订单仍在配送中；"
            "可提供预计延迟时长，必要时补偿优惠券；避免承诺无法兑现的具体到达时间。"
        ),
    },
    {
        "id": "sop_warehouse_overflow",
        "title": "前置仓爆仓拣货延迟",
        "content": (
            "向用户说明高峰期订单量激增，拣货排队中；"
            "建议客服主动告知当前排队序号或预计出库时间，并记录催单工单。"
        ),
    },
    {
        "id": "sop_rider_shortage",
        "title": "骑手运力不足",
        "content": (
            "说明正在加派骑手，包裹已出库；"
            "可提供安抚话术并发送催配送邮件模板给站点负责人。"
        ),
    },
]


def retrieve_sop(query: str, top_k: int = 2) -> list[dict]:
    query_lower = query.lower()
    scored = []
    for doc in SOP_DOCUMENTS:
        score = sum(1 for token in ["天气", "爆仓", "骑手", "延迟"] if token in query_lower or token in doc["title"])
        scored.append((score, doc))
    scored.sort(key=lambda x: x[0], reverse=True)
    return [doc for score, doc in scored[:top_k] if score > 0] or SOP_DOCUMENTS[:1]
