from typing import Any


""" SOP 检索器，负责根据客户投诉内容检索相关的SOP文档 """


def retrieve_sop(query: str, documents: list[dict[str, Any]], top_k: int = 2) -> list[dict[str, Any]]:
    """
    v1 关键词检索：按标签/标题/正文命中数打分。
    无命中时返回空列表，禁止硬塞无关 SOP（合规底线）。
    """
    if not documents:
        return []

    # 将用户投诉内容转换为小写
    query_lower = query.lower()
    # 初始化一个空列表，用于存储SOP文档得分
    scored: list[tuple[int, dict[str, Any]]] = []

    for doc in documents:
        score = 0
        title = doc.get("title", "")
        tags = doc.get("tags", [])
        content = doc.get("content", "")

        # 查询词与文档标签/标题直接匹配（主信号）
        for tag in tags:
            if tag and (tag in query or tag in query_lower):
                score += 3
        if title and any(part and part in query for part in title.replace("/", " ").split() if len(part) >= 2):
            score += 2
        # 标签词出现在查询中
        for tag in tags:
            if tag and tag in content and tag in query:
                score += 1

        # 常见场景词：仅当「查询与文档标题/标签同时命中」才加分，避免误伤
        scenario_tokens = ["天气", "延迟", "配送", "爆仓", "拣货", "骑手", "缺货", "换货", "退款", "补偿"]
        for token in scenario_tokens:
            in_query = token in query_lower or token in query
            in_doc = token in title or token in tags or token in content
            if in_query and in_doc:
                score += 1

        scored.append((score, doc))

    scored.sort(key=lambda x: x[0], reverse=True)
    return [doc for score, doc in scored[:top_k] if score > 0]
