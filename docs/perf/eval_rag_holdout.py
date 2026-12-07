"""
RAG 检索泛化性验证（hold-out 集合）。

目的：上面的 eval_set 在调同义词表时被参考过，存在过拟合风险。
本脚本使用**全新的、调参时未使用过**的 query 做独立验证，
确保 100% Recall 不是靠记住测试集取得的。

这些 query 刻意采用不同的表达方式（更口语、更简短、含错别字）。
"""

from __future__ import annotations

import json
import os
import statistics
import sys
from pathlib import Path

SERVICE_ROOT = Path(__file__).resolve().parents[2] / "flash-ai-service"
sys.path.insert(0, str(SERVICE_ROOT))
os.chdir(SERVICE_ROOT)

from app.core.config import settings  # noqa: E402
from app.rag import chroma_store  # noqa: E402
from app.rag.sop_loader import load_sop_documents  # noqa: E402
from app.rag.sop_retriever import retrieve_sop  # noqa: E402

# 全新 hold-out 样本：调参过程中从未使用
HOLDOUT = [
    # 天气（换表达）
    ("外面下大雨了，外卖还能送吗", "DELIVERING", {"sop_weather_delay", "sop_rider_shortage"}),
    # 骑手（换表达）
    ("半天没骑手接，是不是没人送", "WAITING_RIDER", {"sop_rider_shortage"}),
    # 爆仓（换表达）
    ("商家说仓库忙不过来，要等很久", "PICKING", {"sop_warehouse_overflow"}),
    # 缺货（换表达）
    ("下单后告诉我没货了怎么办", "ALLOCATING", {"sop_out_of_stock"}),
    # 破损（换表达）
    ("送来的水果压坏了", "SIGNED", {"sop_damaged_item"}),
    # 错发（换表达）
    ("买的是可乐给我送了雪碧", "SIGNED", {"sop_wrong_item"}),
    # 退款（换表达）
    ("超时这么久有什么补偿吗", "SIGNED", {"sop_refund_policy"}),
    # 取消（换表达）
    ("付完钱后悔了想退", "PAID", {"sop_cancel_paid"}),
    # 改地址（换表达）
    ("我想把收货地点换到公司", "PACKED", {"sop_address_change"}),
    # 配送异常（换表达）
    ("订单在配送环节出问题了，派送失败", "DELIVER_EXCEPTIONAL", {"sop_deliver_exception"}),
    # WMS 异常（换表达）
    ("库存锁定出错了，订单发不出去", "WMS_EXCEPTIONAL", {"sop_wms_exception"}),
    # 负面样本（知识库外）
    ("能不能开增值税专用发票", "SIGNED", set()),
    ("我要投诉你们客服态度", "SIGNED", set()),
]


def main() -> None:
    settings.chroma_build_on_start = False
    docs = load_sop_documents()
    chroma_store.init_chroma(docs, settings)

    recalls = {1: 0, 2: 0, 3: 0}
    rr_list: list[float] = []
    neg_ok = 0
    neg_total = 0
    details: list[dict] = []

    for q, status, relevant in HOLDOUT:
        hits = retrieve_sop(q, docs, top_k=3, order_status=status)
        hit_ids = [str(h.get("id")) for h in hits]
        details.append({"query": q, "status": status, "hitIds": hit_ids,
                        "relevant": sorted(relevant)})

        if not relevant:
            neg_total += 1
            if not hit_ids:
                neg_ok += 1
                print(f"  [OK ] 负面正确空返回: {q}")
            else:
                print(f"  [FP!] 负面误召: {q} -> {hit_ids}")
            continue

        for k in (1, 2, 3):
            if relevant & set(hit_ids[:k]):
                recalls[k] += 1
        rr = 0.0
        for pos, hid in enumerate(hit_ids, 1):
            if hid in relevant:
                rr = 1.0 / pos
                break
        rr_list.append(rr)
        flag = "OK " if rr > 0 else "MISS"
        print(f"  [{flag}] RR={rr:.2f} {q[:24]:<26} -> {hit_ids}")

    n = len([h for h in HOLDOUT if h[2]])
    print()
    print("=" * 60)
    print("Hold-out 泛化验证结果")
    print("=" * 60)
    for k in (1, 2, 3):
        print(f"  Recall@{k} : {recalls[k] / n * 100:.2f}%  ({recalls[k]}/{n})")
    print(f"  MRR       : {statistics.fmean(rr_list):.4f}")
    print(f"  负面样本  : {neg_ok}/{neg_total} 正确空返回")

    out = {
        "positiveSamples": n,
        "negativeSamples": neg_total,
        "recall@1": round(recalls[1] / n * 100, 2),
        "recall@2": round(recalls[2] / n * 100, 2),
        "recall@3": round(recalls[3] / n * 100, 2),
        "mrr": round(statistics.fmean(rr_list), 4),
        "negativeEmptyAccuracy": round(neg_ok / neg_total * 100, 2) if neg_total else 0.0,
        "details": details,
    }
    with open("rag_holdout_results.json", "w", encoding="utf-8") as f:
        json.dump(out, f, ensure_ascii=False, indent=2)
    print("\n写入 rag_holdout_results.json")


if __name__ == "__main__":
    main()
