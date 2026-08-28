"""
SOP 检索器：Hybrid = 关键词打分 + Chroma 语义相似度。
按订单状态（scenarios）过滤，无命中返回空列表（禁止硬塞无关 SOP）。
"""

from __future__ import annotations

import logging
from typing import Any

from app.rag import chroma_store

# 模块日志
logger = logging.getLogger(__name__)


def _keyword_score(query: str, doc: dict[str, Any]) -> float:
    """关键词/标签命中打分（硬信号）。"""
    # 查询转小写，便于英文 token；中文保持原样匹配
    query_lower = query.lower()
    score = 0.0
    title = doc.get("title", "")
    tags = doc.get("tags", [])
    content = doc.get("content", "")
    # 标签命中权重最高
    for tag in tags:
        if tag and (tag in query or tag in query_lower):
            score += 3.0
    # 场景词：查询与文档同时出现才加分，降低误伤
    scenario_tokens = ["天气", "延迟", "配送", "爆仓", "拣货", "骑手", "缺货", "换货", "退款", "补偿"]
    for token in scenario_tokens:
        in_query = token in query_lower or token in query
        in_doc = token in title or token in tags or token in content
        if in_query and in_doc:
            score += 1.0
    return score


def filter_by_order_status(
    documents: list[dict[str, Any]],
    order_status: str | None,
) -> list[dict[str, Any]]:
    """按 SOP 场景与订单状态对齐"""
    # 无状态则不过滤
    if not order_status:
        return documents
    status = str(order_status).upper()
    filtered: list[dict[str, Any]] = []
    for doc in documents:
        scenarios = doc.get("scenarios") or []
        # 未声明适用场景：视为通用
        if not scenarios:
            filtered.append(doc)
            continue
        scenario_set = {str(s).upper() for s in scenarios}
        if status in scenario_set:
            filtered.append(doc)
    # 若过滤后为空，回退全量（避免无结果），由打分决定是否引用
    return filtered if filtered else documents


def retrieve_sop(
    query: str,
    documents: list[dict[str, Any]],
    top_k: int = 2,
    order_status: str | None = None,
) -> list[dict[str, Any]]:
    """
    Hybrid 检索主入口。
    1) 订单状态过滤候选集
    2) Chroma 语义分 + 关键词分加权
    3) 分数过低则返回空（不硬塞）
    """
    # 无知识库直接返回
    if not documents:
        return []

    # 先按订单状态收窄候选sop列表
    candidates = filter_by_order_status(documents, order_status)
    # 构建 id -> 文档 映射
    candidate_by_id = {str(d.get("id") or d.get("title")): d for d in candidates}

    # 初始化一个语义得分映射
    sem_map: dict[str, float] = {}
    # 如果Chroma就绪，则进行语义检索
    if chroma_store.is_chroma_ready():
        # 使用Chroma进行语义检索，并获取检索结果
        chroma_hits = chroma_store.query_chroma(query, top_k=max(top_k * 3, 5))
        for doc_id, sim in chroma_hits:
            if doc_id in candidate_by_id:
                sem_map[doc_id] = sim
    else:
        logger.warning("Chroma 未就绪，Hybrid 降级为纯关键词检索")

    scored: list[tuple[float, dict[str, Any]]] = []
    for doc_id, doc in candidate_by_id.items():
        kw = _keyword_score(query, doc)
        sem = sem_map.get(doc_id, 0.0)
        # Hybrid：语义权重大，关键词作硬约束加成
        score = kw * 1.0 + sem * 4.0
        scored.append((score, doc))

    scored.sort(key=lambda x: x[0], reverse=True)
    # 阈值：无关键词且语义极弱则丢弃，避免乱引用
    hits = [doc for score, doc in scored[:top_k] if score > 0.35]
    logger.debug("SOP 检索 query=%s hits=%s", query[:40], [h.get("id") for h in hits])
    return hits
