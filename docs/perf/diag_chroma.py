"""验证 Chroma 集合实际内容与查询能力"""
from __future__ import annotations

import sys
from pathlib import Path

SERVICE_ROOT = Path(__file__).resolve().parents[2] / "flash-ai-service"
sys.path.insert(0, str(SERVICE_ROOT))

import chromadb  # noqa: E402
from chromadb.utils import embedding_functions  # noqa: E402

from app.core.config import settings  # noqa: E402

persist = Path(settings.chroma_persist_dir)
print(f"persist_dir = {persist.resolve()}")
print(f"exists = {persist.exists()}")

client = chromadb.PersistentClient(path=str(persist))
print(f"\ncollections: {[c.name for c in client.list_collections()]}")

try:
    col = client.get_collection(
        name="flash_sop", embedding_function=embedding_functions.DefaultEmbeddingFunction()
    )
    cnt = col.count()
    print(f"集合内条数 = {cnt}")
    if cnt:
        peek = col.peek(limit=3)
        print(f"样例 ids = {peek.get('ids')}")
        # 直接查询，看是否返回
        res = col.query(query_texts=["商品缺货怎么办"], n_results=3)
        print(f"\n查询 '商品缺货怎么办' -> ids={res.get('ids')}")
        print(f"distances={res.get('distances')}")
except Exception as exc:
    print(f"get_collection 失败: {type(exc).__name__}: {exc}")
