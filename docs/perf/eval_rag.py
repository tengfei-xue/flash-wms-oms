"""
RAG 检索质量评测：Recall@K / MRR / 负面样本误召率。

直接调用 app.rag.sop_retriever（不走 HTTP），避免 LLM 噪声干扰，
只衡量「检索」这一环的质量。

指标口径：
  Recall@K   —— 正确 SOP 是否出现在 Top-K 里，命中任一即算召回
  MRR        —— 正确 SOP 首次出现位置的倒数均值（衡量排序质量）
  Precision@K—— Top-K 中有多少是正确的
  EmptyAcc   —— 负面样本（知识库外）正确返回空的比例
"""

from __future__ import annotations

import json
import os
import statistics
import sys
from pathlib import Path

# 把项目根加入 import 路径
SERVICE_ROOT = Path(__file__).resolve().parents[2] / "flash-ai-service"
sys.path.insert(0, str(SERVICE_ROOT))

# 关键：Chroma 持久化目录配置为相对路径 "./data/chroma_sop"，
# 若脚本在 docs/perf 下运行会连到空目录导致检索全空。
# 必须切到 flash-ai-service 工作目录，与线上服务保持一致。
os.chdir(SERVICE_ROOT)

from app.rag.sop_loader import load_sop_documents  # noqa: E402
from app.rag.sop_retriever import retrieve_sop  # noqa: E402

from rag_eval_set import EVAL_SET  # noqa: E402


def init_chroma_for_eval() -> bool:
    """
    初始化 Chroma 向量库（只读加载已有索引）。

    必须初始化，否则 retrieve_sop 会退化为纯关键词检索，
    测出的 Recall 不反映真实的 Hybrid 能力。
    """
    try:
        from app.core.config import settings
        from app.rag.chroma_store import init_chroma, is_chroma_ready

        if is_chroma_ready():
            return True
        # 只读加载，不重建索引（避免每次评测重算 embedding）
        settings.chroma_build_on_start = False
        init_chroma(load_sop_documents(), settings)
        return is_chroma_ready()
    except Exception as exc:
        print(f"[WARN] Chroma 初始化失败，将退化为纯关键词检索: {exc}")
        return False


def ids_of(hits: list[dict]) -> list[str]:
    return [str(h.get("id")) for h in hits]


def evaluate(top_k_values: tuple[int, ...] = (1, 2, 3)) -> dict:
    docs = load_sop_documents()
    print(f"已加载 SOP 知识库：{len(docs)} 篇")

    chroma_ok = init_chroma_for_eval()
    print(f"Chroma 向量检索: {'已启用（Hybrid 模式）' if chroma_ok else '未启用（纯关键词降级）'}\n")

    per_sample: list[dict] = []
    recall_hits: dict[int, int] = {k: 0 for k in top_k_values}
    precision_sum: dict[int, float] = {k: 0.0 for k in top_k_values}
    rr_list: list[float] = []
    empty_correct = 0
    empty_total = 0
    empty_wrong = 0

    for i, sample in enumerate(EVAL_SET, 1):
        query = sample["query"]
        status = sample.get("order_status")
        relevant = set(sample.get("relevant") or [])
        expect_empty = bool(sample.get("expect_empty"))

        # 取较大 K 以计算 MRR 与多档 Recall
        max_k = max(top_k_values)
        hits = retrieve_sop(query, docs, top_k=max_k, order_status=status)
        hit_ids = ids_of(hits)

        record = {
            "idx": i,
            "query": query,
            "orderStatus": status,
            "hitIds": hit_ids,
            "relevant": sorted(relevant),
            "expectEmpty": expect_empty,
        }

        if expect_empty:
            empty_total += 1
            if not hit_ids:
                empty_correct += 1
                record["result"] = "correct_empty"
            else:
                empty_wrong += 1
                record["result"] = "false_positive"
            per_sample.append(record)
            continue

        # 分档 Recall / Precision
        for k in top_k_values:
            top = hit_ids[:k]
            if relevant & set(top):
                recall_hits[k] += 1
            if top:
                precision_sum[k] += len(relevant & set(top)) / len(top)

        # MRR：第一个命中位置
        rr = 0.0
        for pos, hid in enumerate(hit_ids, 1):
            if hid in relevant:
                rr = 1.0 / pos
                break
        rr_list.append(rr)

        record["rr"] = round(rr, 4)
        record["result"] = "hit" if rr > 0 else "miss"
        per_sample.append(record)

    valid = [s for s in EVAL_SET if not s.get("expect_empty")]
    n = len(valid)

    metrics = {
        "sopCount": len(docs),
        "evalSamples": len(EVAL_SET),
        "positiveSamples": n,
        "negativeSamples": empty_total,
        **{f"recall@{k}": round(recall_hits[k] / n * 100, 2) for k in top_k_values},
        **{f"precision@{k}": round(precision_sum[k] / n * 100, 2) for k in top_k_values},
        "mrr": round(statistics.fmean(rr_list), 4) if rr_list else 0.0,
        "negativeEmptyAccuracy": round(empty_correct / empty_total * 100, 2) if empty_total else 0.0,
        "falsePositiveCount": empty_wrong,
    }

    print("=" * 64)
    print("RAG 检索质量评测结果")
    print("=" * 64)
    for k in top_k_values:
        print(f"  Recall@{k}    : {metrics[f'recall@{k}']}%")
    for k in top_k_values:
        print(f"  Precision@{k} : {metrics[f'precision@{k}']}%")
    print(f"  MRR          : {metrics['mrr']}")
    print(f"  负面样本空返回准确率: {metrics['negativeEmptyAccuracy']}% "
          f"({empty_correct}/{empty_total}，误召 {empty_wrong})")

    # 失败样本明细，便于调优
    misses = [s for s in per_sample if s.get("result") == "miss"]
    if misses:
        print(f"\n未召回样本（{len(misses)} 条）：")
        for s in misses:
            print(f"  [{s['idx']}] {s['query']}")
            print(f"      状态={s['orderStatus']} 期望={s['relevant']} 实际={s['hitIds']}")

    fps = [s for s in per_sample if s.get("result") == "false_positive"]
    if fps:
        print(f"\n负面样本误召（{len(fps)} 条）：")
        for s in fps:
            print(f"  [{s['idx']}] {s['query']} → 误召 {s['hitIds']}")

    result = {"metrics": metrics, "samples": per_sample}
    with open("rag_eval_results.json", "w", encoding="utf-8") as f:
        json.dump(result, f, ensure_ascii=False, indent=2)
    print("\n明细写入 rag_eval_results.json")
    return result


if __name__ == "__main__":
    evaluate()
