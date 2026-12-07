"""标定语义阈值：对比正面样本与负面样本的语义分分布"""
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
from app.rag.sop_retriever import filter_by_order_status  # noqa: E402

POSITIVE = [
    ("商品显示无货，钱已经付了怎么办", "ALLOCATING", "sop_out_of_stock"),
    ("收到的鸡蛋全碎了，要求退货", "SIGNED", "sop_damaged_item"),
    ("我下单的是牛奶，送来的是酸奶，发错货了", "SIGNED", "sop_wrong_item"),
    ("仓库是不是爆仓了，我的单子排队排了好久", "ALLOCATING", "sop_warehouse_overflow"),
    ("订单等了两个小时还没有骑手接单", "WAITING_RIDER", "sop_rider_shortage"),
]
NEGATIVE = [
    ("你们的会员积分怎么兑换", "SIGNED"),
    ("我想咨询一下发票怎么开", "SIGNED"),
    ("能帮我改一下账户绑定的手机号吗", "SIGNED"),
    ("这个订单能不能用花呗付款", "SIGNED"),
]


def main() -> None:
    settings.chroma_build_on_start = False
    docs = load_sop_documents()
    chroma_store.init_chroma(docs, settings)

    print("=" * 66)
    print("正面样本（正确 SOP 的语义相似度）")
    print("=" * 66)
    pos_scores = []
    for q, st, expected in POSITIVE:
        cands = {str(d.get("id")): d for d in filter_by_order_status(docs, st)}
        hits = dict(chroma_store.query_chroma(q, top_k=10))
        if expected in hits:
            s = hits[expected]
            pos_scores.append(s)
            print(f"  {s:.4f}  {q[:28]:<30} -> {expected}")
        else:
            print(f"  N/A     {q[:28]:<30} -> {expected} 未在候选/命中")

    print()
    print("=" * 66)
    print("负面样本（最高语义分，本应低于阈值）")
    print("=" * 66)
    neg_scores = []
    for q, st in NEGATIVE:
        cands = {str(d.get("id")): d for d in filter_by_order_status(docs, st)}
        hits = chroma_store.query_chroma(q, top_k=10)
        top = [(i, s) for i, s in hits if i in cands][:3]
        if top:
            neg_scores.append(top[0][1])
            print(f"  {q[:28]:<30} top3={[(i, round(s,3)) for i,s in top]}")

    print()
    print("=" * 66)
    if pos_scores and neg_scores:
        print(f"正面最低分 : {min(pos_scores):.4f}")
        print(f"负面最高分 : {max(neg_scores):.4f}")
        gap = min(pos_scores) - max(neg_scores)
        print(f"分离间隔   : {gap:.4f}")
        if gap > 0:
            rec = (min(pos_scores) + max(neg_scores)) / 2
            print(f"建议阈值   : {rec:.3f}")
        else:
            print("⚠ 正面与负面分布重叠，单一语义阈值无法完全分离")
            print(f"  参考：取负面最高分以上 -> {max(neg_scores):.3f}")


if __name__ == "__main__":
    main()
