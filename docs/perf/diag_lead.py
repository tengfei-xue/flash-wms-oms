"""诊断负面样本被误召的得分结构，用于收紧相对领先规则"""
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
from app.rag.sop_retriever import _keyword_score, filter_by_order_status  # noqa: E402

NEGATIVE = [
    ("能不能开增值税专用发票", "SIGNED"),
    ("我要投诉你们客服态度", "SIGNED"),
    ("你们的会员积分怎么兑换", "SIGNED"),
    ("我想咨询一下发票怎么开", "SIGNED"),
]
POSITIVE = [
    ("外面下大雨了，外卖还能送吗", "DELIVERING", "sop_weather_delay"),
    ("买的是可乐给我送了雪碧", "SIGNED", "sop_wrong_item"),
    ("付完钱后悔了想退", "PAID", "sop_cancel_paid"),
    ("我想把收货地点换到公司", "PACKED", "sop_address_change"),
]


def show(query: str, status: str, expected: str | None) -> None:
    cands = [d for d in filter_by_order_status(load_sop_documents(), status)]
    cand_ids = {str(d.get("id") or d.get("title")): d for d in cands}
    hits = chroma_store.query_chroma(query, top_k=10)  # list[tuple]
    sem = {i: s for i, s in hits if i in cand_ids}

    ranked = sorted(cand_ids.items(), key=lambda kv: sem.get(kv[0], 0.0), reverse=True)
    print(f"\nquery: {query}")
    print(f"  expected: {expected or '(应为空)'}")
    for rank, (did, doc) in enumerate(ranked[:3]):
        s = sem.get(did, 0.0)
        kw = _keyword_score(query, doc)
        lead = ""
        if rank == 0 and len(ranked) > 1:
            lead = f" lead={s - sem.get(ranked[1][0], 0.0):.4f}"
        print(f"  #{rank+1} {did:<28} sem={s:.4f} kw={kw:.1f}{lead}")


def main() -> None:
    settings.chroma_build_on_start = False
    chroma_store.init_chroma(load_sop_documents(), settings)

    print("=" * 70)
    print("负面样本（本应为空，不应召回）")
    print("=" * 70)
    for q, st in NEGATIVE:
        show(q, st, None)

    print()
    print("=" * 70)
    print("正面 hold-out 样本（应召回）")
    print("=" * 70)
    for q, st, exp in POSITIVE:
        show(q, st, exp)


if __name__ == "__main__":
    main()
