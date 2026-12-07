"""重建 SOP 向量索引（切换到中文 Embedding 模型后必须重建）"""
from __future__ import annotations

import os
import sys
from pathlib import Path

SERVICE_ROOT = Path(__file__).resolve().parents[2] / "flash-ai-service"
sys.path.insert(0, str(SERVICE_ROOT))
os.chdir(SERVICE_ROOT)

from app.core.config import settings  # noqa: E402
from app.rag import chroma_store  # noqa: E402
from app.rag.sop_loader import load_sop_documents  # noqa: E402


def main() -> None:
    docs = load_sop_documents()
    print(f"SOP 文档: {len(docs)} 篇")
    print(f"Embedding 模型: {settings.embedding_model or '(本地默认)'}")
    print(f"Embedding 地址: {settings.embedding_api_base}")

    # 强制重建
    settings.chroma_build_on_start = True
    chroma_store.init_chroma(docs, settings)
    print(f"重建完成，Chroma ready = {chroma_store.is_chroma_ready()}")

    # 验证：正负样本分离度
    print()
    print("=" * 60)
    print("分离度验证")
    print("=" * 60)
    pos = [
        ("商品显示无货，钱已经付了怎么办", "sop_out_of_stock"),
        ("收到的鸡蛋全碎了，要求退货", "sop_damaged_item"),
        ("我下单的是牛奶，送来的是酸奶，发错货了", "sop_wrong_item"),
    ]
    neg = ["你们的会员积分怎么兑换", "我想咨询一下发票怎么开"]

    for q, exp in pos:
        hits = dict(chroma_store.query_chroma(q, top_k=5))
        s = hits.get(exp, 0.0)
        top1 = max(hits.values()) if hits else 0.0
        print(f"  POS {q[:18]:<20} expected_sem={s:.4f} top1={top1:.4f}")

    for q in neg:
        hits = dict(chroma_store.query_chroma(q, top_k=5))
        top1 = max(hits.values()) if hits else 0.0
        print(f"  NEG {q[:18]:<20} top1={top1:.4f}")


if __name__ == "__main__":
    main()
