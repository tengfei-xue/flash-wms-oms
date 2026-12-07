"""
Chroma 向量库封装：SOP 持久化与语义检索。
使用 chromadb 默认本地 Embedding（无需额外 Embedding API）。
"""

from __future__ import annotations

import logging
from pathlib import Path
from typing import Any

import chromadb
from chromadb.utils import embedding_functions

from app.core.config import Settings, settings

# 模块日志
logger = logging.getLogger(__name__)

# 集合名称：固定，便于多节点共享同一持久化目录
_COLLECTION_NAME = "flash_sop"

# 全局客户端与集合（lifespan 初始化）
_client: chromadb.ClientAPI | None = None
_collection: chromadb.Collection | None = None
# 文档 id -> 原文，便于检索后还原完整 SOP 结构
_doc_index: dict[str, dict[str, Any]] = {}


def _embedding_fn():
    """
    构建 Embedding 函数。

    背景：Chroma 默认的 all-MiniLM-L6-v2 是**英文模型**，用于中文短文本时
    所有 SOP 的相似度都挤在 0.42~0.50 的噪声区间，正负样本无法区分
    （离线评测实测：正面最低 0.484 / 负面最高 0.499，完全重叠）。
    改用中文优化的 Qwen3-Embedding 后，正负样本分离度显著提升。

    通过 OpenAI 兼容接口接入 SiliconFlow 的 Embedding API（复用现有 API Key）。
    """
    if settings.embedding_api_key and settings.embedding_model:
        try:
            return embedding_functions.OpenAIEmbeddingFunction(
                api_key=settings.embedding_api_key,
                api_base=settings.embedding_api_base,
                model_name=settings.embedding_model,
            )
        except Exception as exc:
            logger.warning("远程 Embedding 初始化失败，回退本地默认模型: %s", exc)
    return embedding_functions.DefaultEmbeddingFunction()


def _fill_doc_index(documents: list[dict[str, Any]]) -> None:
    """用传入 SOP 文档填充内存索引（不写 Chroma）。"""
    global _doc_index
    _doc_index = {}
    for doc in documents:
        doc_id = str(doc.get("id") or doc.get("title"))
        _doc_index[doc_id] = doc


def _rebuild_collection(documents: list[dict[str, Any]], persist_dir: Path) -> None:
    """delete + 重建集合并写入向量（仅主节点 / build=true）。"""
    global _collection, _doc_index

    # 删除旧集合后重建，避免脏数据
    try:
        _client.delete_collection(_COLLECTION_NAME)
    except Exception:
        # 集合不存在时忽略
        pass

    # 初始化集合
    _collection = _client.create_collection(
        name=_COLLECTION_NAME,
        embedding_function=_embedding_fn(),
        metadata={"has:space": "cosine"},
    )
    _doc_index = {}

    if not documents:
        logger.warning("Chroma 初始化：无 SOP 文档可索引")
        return

    ids: list[str] = []
    documents_text: list[str] = []
    metadatas: list[dict[str, Any]] = []

    for doc in documents:
        doc_id = str(doc.get("id") or doc.get("title"))
        # 检索文本：标题 + 标签 + 正文
        text = (
            f"{doc.get('title', '')}\n"
            f"{' '.join(doc.get('tags') or [])}\n"
            f"{doc.get('content', '')}"
        )
        ids.append(doc_id)
        documents_text.append(text)
        # Chroma metadata 仅支持扁平标量
        metadatas.append(
            {
                "title": str(doc.get("title") or ""),
                "tags": ",".join(doc.get("tags") or []),
                "scenarios": ",".join(doc.get("scenarios") or []),
            }
        )
        _doc_index[doc_id] = doc

    _collection.add(ids=ids, documents=documents_text, metadatas=metadatas)
    logger.info("Chroma 已索引 %d 篇 SOP，目录=%s", len(ids), persist_dir)


def _attach_existing_collection(documents: list[dict[str, Any]], persist_dir: Path) -> None:
    """只读挂载已有集合：不 delete_collection"""
    global _collection

    try:
        _collection = _client.get_collection(
            name=_COLLECTION_NAME,
            embedding_function=_embedding_fn(),
        )
    except Exception:
        # 集合尚不存在时创建空壳，仍不走全量重建删除路径
        _collection = _client.get_or_create_collection(
            name=_COLLECTION_NAME,
            embedding_function=_embedding_fn(),
            metadata={"has:space": "cosine"},
        )
    # 内存索引仍从当前 SOP 文件填充，供 get_doc_by_id 还原结构
    _fill_doc_index(documents)
    logger.info(
        "Chroma 只读挂载集合 %s（未重建），文档索引 %d 篇，目录=%s",
        _COLLECTION_NAME,
        len(_doc_index),
        persist_dir,
    )


def init_chroma(
    documents: list[dict[str, Any]],
    app_settings: Settings | None = None,
) -> None:
    """初始化 Chroma 持久化目录。"""
    global _client, _collection, _doc_index

    cfg = app_settings or settings
    # 确保持久化目录存在
    persist_dir = Path(cfg.chroma_persist_dir)
    persist_dir.mkdir(parents=True, exist_ok=True)

    # 持久化客户端：多进程可共享同一目录（注意文件锁）
    _client = chromadb.PersistentClient(path=str(persist_dir))

    if cfg.chroma_build_on_start:
        _rebuild_collection(documents, persist_dir)
    else:
        _attach_existing_collection(documents, persist_dir)


def close_chroma() -> None:
    """释放 Chroma 引用（持久化文件由进程退出刷盘）。"""
    global _client, _collection, _doc_index
    _collection = None
    _client = None
    _doc_index = {}
    logger.info("Chroma 引用已释放")


def is_chroma_ready() -> bool:
    """Chroma 集合是否可用。"""
    return _collection is not None


def query_chroma(query: str, top_k: int = 5) -> list[tuple[str, float]]:
    if _collection is None:
        return []
    # 使用Chroma进行语义检索，并获取检索结果
    result = _collection.query(query_texts=[query], n_results=max(top_k, 1))
    ids = (result.get("ids") or [[]])[0]
    # 距离越小越相似
    distances = (result.get("distances") or [[]])[0]
    scored: list[tuple[str, float]] = []
    for doc_id, dist in zip(ids, distances):
        # distance 越小越相似；转为 (0,1] 相似度
        sim = 1.0 / (1.0 + float(dist))
        scored.append((doc_id, sim))
    return scored


def get_doc_by_id(doc_id: str) -> dict[str, Any] | None:
    """按 id 取回完整 SOP 文档。"""
    return _doc_index.get(doc_id)
