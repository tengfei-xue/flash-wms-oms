"""诊断 RAG 漏召回原因：观察未命中样本的真实得分分布"""
from __future__ import annotations

import sys
from pathlib import Path

SERVICE_ROOT = Path(__file__).resolve().parents[2] / "flash-ai-service"
sys.path.insert(0, str(SERVICE_ROOT))

from app.core.config import settings  # noqa: E402
from app.rag import chroma_store  # noqa: E402
from app.rag.sop_loader import load_sop_documents  # noqa: E402
from app.rag.sop_retriever import _keyword_score, filter_by_order_status  # noqa: E402

# 4 条漏召回样本
CASES = [
    ("商品显示无货，钱已经付了怎么办", "ALLOCATING", "sop_out_of_stock"),
    ("收到的鸡蛋全碎了，要求退货", "SIGNED", "sop_damaged_item"),
    ("我下单的是牛奶，送来的是酸奶，发错货了", "SIGNED", "sop_wrong_item"),
    ("我想取消这个订单", "DELIVERING", "sop_cancel_paid"),
]


def main() -> None:
    settings.chroma_build_on_start = False
    docs = load_sop_documents()
    chroma_store.init_chroma(docs, settings)
    print(f"Chroma ready: {chroma_store.is_chroma_ready()}\n")

    for query, status, expected in CASES:
        print("=" * 70)
        print(f"query: {query}")
        print(f"status: {status}  expected: {expected}")

        candidates = filter_by_order_status(docs, status)
        cand_ids = {str(d.get("id")): d for d in candidates}
        print(f"候选集大小: {len(candidates)} -> {sorted(cand_ids.keys())}")

        # 语义分
        sem = {}
        if chroma_store.is_chroma_ready():
            hits = chroma_store.query_chroma(query, top_k=10)
            sem = {doc_id: sim for doc_id, sim in hits}
            print(f"Chroma 返回 {len(hits)} 条: {[(h[0], round(h[1],3)) for h in hits[:5]]}")
        else:
            print("Chroma 不可用")

        print("  逐候选评分：")
        for doc_id, doc in cand_ids.items():
            kw = _keyword_score(query, doc)
            s = sem.get(doc_id, 0.0)
            score = kw * 1.0 + s * 4.0
            mark = " <== EXPECTED" if doc_id == expected else ""
            print(f"    {doc_id:<28} kw={kw:>4.1f} sem={s:.4f} score={score:>6.3f}{mark}")
        print()


if __name__ == "__main__":
    main()
