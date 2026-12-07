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

# ---- 检索阈值（离线评测标定）----
# 关键发现：SOP 文本较短，正负样本的 Chroma 语义分分布高度重叠
# （正面最低 0.484，负面最高 0.499），单一语义阈值无法分离。
# 因此判定策略改为「关键词硬约束 + 语义兜底」：
#   1) 有关键词/标签命中 → 直接认可（业务词是最强信号）
#   2) 无关键词命中 → 语义分必须显著高于负面样本上限，才认可
# ---- 检索阈值（离线评测标定，基于 Qwen3 中文 Embedding）----
# 换用中文 Embedding 后正负样本已清晰分离：
#   正面（正确 SOP）语义分 0.527~0.641
#   负面（知识库外）语义分 0.418~0.453
# 取 0.50 作为绝对阈值，落在间隙内且两侧均有安全边际。
# （此前用 Chroma 默认英文模型 all-MiniLM-L6-v2 时，正负样本挤在
#   0.42~0.50 完全重叠，无法用任何阈值分离，故必须换模型而非调参。）
MIN_SEMANTIC_SIM = 0.50
# 关键词命中时额外要求的最低语义分，防止只有标签字面命中但语义无关
MIN_SEMANTIC_SIM_WITH_KEYWORD = 0.30
# 强关键词命中阈值：标签命中(3.0)/同义词命中(2.0) 达到此值即单独成立，
# 不依赖 Chroma 语义分（保证离线、降级、单测场景下仍能正常召回）
STRONG_KEYWORD_SCORE = 2.0

# 场景词：查询与文档同时出现才加分
SCENARIO_TOKENS = [
    "天气", "延迟", "配送", "爆仓", "拣货", "骑手", "缺货",
    "换货", "退款", "补偿", "异常", "催办", "破损", "少件",
    "错发", "漏发", "取消", "地址", "预占", "库存",
]

# 同义词扩展：用户口语 → SOP 业务词
# 背景：离线评测发现用户常用「无货/碎了/发错/取消」等口语，
# 而 SOP 标签写的是「缺货/破损/错发」，字面不匹配导致关键词通道失效，
# 只能靠语义通道，召回不稳定。此表用于补齐口语到业务词的映射。
SYNONYM_MAP: dict[str, str] = {
    "无货": "缺货",
    "没货": "缺货",
    "卖完": "缺货",
    "断货": "缺货",
    "碎了": "破损",
    "坏了": "破损",
    "烂了": "破损",
    "压坏": "破损",
    "发错": "错发",
    "送错": "错发",
    "拿错": "错发",
    "少给": "漏发",
    "少件": "少件",
    "缺东西": "少件",
    "退钱": "退款",
    "退款": "退款",
    "要退货": "破损",
    "退货": "破损",
    "退单": "取消",
    "取消": "取消",
    "不想要": "取消",
    "改地址": "改地址",
    "换地址": "改地址",
    "换地方": "改地址",
    "没人送": "骑手",
    "没骑手": "骑手",
    "接单": "骑手",
    "排队": "爆仓",
    "堆单": "爆仓",
    "卡住": "异常",
    "卡在": "异常",
    "没动": "延迟",
    "没进度": "延迟",
    "催": "催办",
}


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
    for token in SCENARIO_TOKENS:
        in_query = token in query_lower or token in query
        in_doc = token in title or token in tags or token in content
        if in_query and in_doc:
            score += 1.0
    # 同义词扩展：把用户口语映射到 SOP 业务词，弥补标签覆盖不足
    for variant, canonical in SYNONYM_MAP.items():
        if variant not in query and variant not in query_lower:
            continue
        if canonical in title or canonical in tags or canonical in content:
            score += 2.0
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

    # 判定规则（基于中文 Embedding 的正负样本清晰分离）：
    #   1) 关键词/标签强命中（>= STRONG_KEYWORD_SCORE）→ 直接认可。
    #      业务词命中是最强信号，且该路径不依赖 Chroma（离线/降级场景同样可用）。
    #   2) 关键词弱命中 → 语义分需达到 MIN_SEMANTIC_SIM_WITH_KEYWORD
    #   3) 无关键词命中 → 语义分需达到 MIN_SEMANTIC_SIM
    hits: list[dict[str, Any]] = []
    for score, doc in scored[:top_k]:
        doc_id = str(doc.get("id") or doc.get("title"))
        kw = _keyword_score(query, doc)
        sem = sem_map.get(doc_id, 0.0)

        if kw >= STRONG_KEYWORD_SCORE:
            hits.append(doc)
            continue
        if kw > 0 and sem >= MIN_SEMANTIC_SIM_WITH_KEYWORD:
            hits.append(doc)
            continue
        if sem >= MIN_SEMANTIC_SIM:
            hits.append(doc)

    logger.debug("SOP 检索 query=%s hits=%s", query[:40], [h.get("id") for h in hits])
    return hits
