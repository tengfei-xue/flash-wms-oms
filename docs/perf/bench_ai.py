"""
AI 服务量化压测：覆盖 LLM 延迟、RAG 端到端、预警任务、规则引擎吞吐。

统计目标：
  1. LLM 单轮对话延迟（冷启动 vs 预热后）
  2. RAG 客服端到端延迟（含 OMS 拉单 + Chroma 检索 + LLM 生成）
  3. RAG 生成来源分布（llm / rules 降级）
  4. 库存预警任务执行延迟（规则链路，不含 LLM）
  5. 规则引擎纯函数吞吐（无 IO，测 CPU 侧能力）
"""
from __future__ import annotations

import argparse
import asyncio
import json
import statistics
import time
from typing import Any

import aiohttp


def pct(data: list[float], p: float) -> float:
    if not data:
        return 0.0
    d = sorted(data)
    i = min(len(d) - 1, max(0, int(round(p / 100 * (len(d) - 1)))))
    return round(d[i], 2)


def stat(lat: list[float]) -> dict[str, Any]:
    if not lat:
        return {}
    return {
        "count": len(lat),
        "minMs": round(min(lat), 2),
        "avgMs": round(statistics.fmean(lat), 2),
        "p50Ms": pct(lat, 50),
        "p90Ms": pct(lat, 90),
        "p95Ms": pct(lat, 95),
        "p99Ms": pct(lat, 99),
        "maxMs": round(max(lat), 2),
    }


async def bench_llm(session: aiohttp.ClientSession, base: str, rounds: int) -> dict:
    """LLM ping 延迟（含冷启动首轮）"""
    lat: list[float] = []
    codes: dict[int, int] = {}
    for i in range(rounds):
        t0 = time.perf_counter()
        async with session.get(f"{base}/api/llm/ping") as r:
            ms = (time.perf_counter() - t0) * 1000
            body = await r.json()
            lat.append(ms)
            codes[body.get("code", -1)] = codes.get(body.get("code", -1), 0) + 1
    warm = lat[1:] if len(lat) > 1 else lat
    return {
        "scenario": "llm_ping",
        "coldStartMs": round(lat[0], 2) if lat else None,
        "warm": stat(warm),
        "all": stat(lat),
        "codes": {str(k): v for k, v in codes.items()},
    }


async def bench_rag(session: aiohttp.ClientSession, base: str, order_no: str,
                    complaints: list[str], concurrency: int) -> dict:
    """RAG 端到端延迟（并发）"""
    lat: list[float] = []
    sources: dict[str, int] = {}
    codes: dict[int, int] = {}
    sem = asyncio.Semaphore(concurrency)

    async def one(c: str, idx: int) -> None:
        async with sem:
            t0 = time.perf_counter()
            payload = {
                "orderNo": order_no,
                "complaint": c,
                "sessionId": f"bench-{idx}",
            }
            try:
                async with session.post(f"{base}/api/rag/suggest", json=payload) as r:
                    ms = (time.perf_counter() - t0) * 1000
                    body = await r.json()
                    lat.append(ms)
                    codes[body.get("code", -1)] = codes.get(body.get("code", -1), 0) + 1
                    src = ((body.get("data") or {}).get("meta") or {}).get("generationSource")
                    if src:
                        sources[src] = sources.get(src, 0) + 1
            except Exception:
                lat.append((time.perf_counter() - t0) * 1000)
                codes[-1] = codes.get(-1, 0) + 1

    t0 = time.perf_counter()
    await asyncio.gather(*[one(c, i) for i, c in enumerate(complaints)])
    wall = time.perf_counter() - t0

    return {
        "scenario": "rag_suggest",
        "concurrency": concurrency,
        "total": len(complaints),
        "wallSeconds": round(wall, 3),
        "qps": round(len(complaints) / wall, 2) if wall else 0,
        "codes": {str(k): v for k, v in codes.items()},
        "generationSource": sources,
        "latency": stat(lat),
    }


async def bench_alert(session: aiohttp.ClientSession, base: str, rounds: int) -> dict:
    """库存预警任务执行延迟（规则链路）"""
    lat: list[float] = []
    codes: dict[int, int] = {}
    for _ in range(rounds):
        t0 = time.perf_counter()
        async with session.post(f"{base}/api/alerts/run") as r:
            ms = (time.perf_counter() - t0) * 1000
            body = await r.json()
            lat.append(ms)
            codes[body.get("code", -1)] = codes.get(body.get("code", -1), 0) + 1
    return {
        "scenario": "alert_run",
        "codes": {str(k): v for k, v in codes.items()},
        "latency": stat(lat),
    }


async def bench_ops(session: aiohttp.ClientSession, base: str) -> dict:
    """运营辅助接口延迟（异常订单 / 补货草稿 / 仓报）"""
    results: dict[str, Any] = {}
    for name, path in [
        ("exception_orders", "/api/ops/exception-orders"),
        ("replenishment_draft", "/api/ops/replenishment-draft"),
        ("warehouse_report", "/api/ops/warehouse-report"),
    ]:
        lat: list[float] = []
        codes: dict[int, int] = {}
        for _ in range(3):
            t0 = time.perf_counter()
            async with session.get(f"{base}{path}") as r:
                ms = (time.perf_counter() - t0) * 1000
                body = await r.json()
                lat.append(ms)
                codes[body.get("code", -1)] = codes.get(body.get("code", -1), 0) + 1
        results[name] = {"codes": {str(k): v for k, v in codes.items()}, "latency": stat(lat)}
    return {"scenario": "ops_endpoints", "endpoints": results}


async def main_async(args) -> None:
    complaint_pool = [
        "订单一直没有送达，已经超时两个小时了",
        "骑手打电话说找不到地址，让我下楼取，但我要求送货上门",
        "收到的商品有破损，要求退款或者换货",
        "下雨天配送延迟，这个可以理解，但是希望能提前通知",
        "仓库爆仓了，我的订单显示拣货中已经一整天没动",
        "商品缺货，但是已经付款了，什么时候能补货",
        "配送地址填错了，能改一下吗",
        "骑手态度很差，要求投诉",
        "生鲜商品送到已经不新鲜了，要求补偿",
        "取消订单后一直没有退款到账",
    ]
    complaints = complaint_pool * (args.rag_total // len(complaint_pool) + 1)
    complaints = complaints[: args.rag_total]

    out: dict[str, Any] = {"meta": {"base": args.base, "note": "AI 服务量化压测"}}
    connector = aiohttp.TCPConnector(limit=0)
    timeout = aiohttp.ClientTimeout(total=300)

    async with aiohttp.ClientSession(connector=connector, timeout=timeout) as session:
        print("=" * 62); print("1. LLM 单轮延迟（含冷启动）"); print("=" * 62)
        r1 = await bench_llm(session, args.base, args.llm_rounds)
        out["llm"] = r1
        print(f"  冷启动: {r1['coldStartMs']}ms")
        print(f"  预热后: avg={r1['warm'].get('avgMs')}ms p50={r1['warm'].get('p50Ms')}ms "
              f"p95={r1['warm'].get('p95Ms')}ms p99={r1['warm'].get('p99Ms')}ms")

        print(); print("=" * 62); print("2. 库存预警任务延迟（规则链路）"); print("=" * 62)
        r2 = await bench_alert(session, args.base, 5)
        out["alert"] = r2
        print(f"  {r2['latency']}")

        print(); print("=" * 62); print("3. 运营辅助接口延迟"); print("=" * 62)
        r3 = await bench_ops(session, args.base)
        out["ops"] = r3
        for name, v in r3["endpoints"].items():
            print(f"  {name:<20} avg={v['latency'].get('avgMs')}ms codes={v['codes']}")

        print(); print("=" * 62)
        print(f"4. RAG 客服端到端（并发 {args.rag_concurrency}，共 {args.rag_total} 次）")
        print("=" * 62)
        r4 = await bench_rag(session, args.base, args.order_no, complaints, args.rag_concurrency)
        out["rag"] = r4
        print(f"  QPS={r4['qps']} 总耗时={r4['wallSeconds']}s")
        print(f"  延迟: {r4['latency']}")
        print(f"  生成来源: {r4['generationSource']}  业务码: {r4['codes']}")

    with open("ai_bench_results.json", "w", encoding="utf-8") as f:
        json.dump(out, f, ensure_ascii=False, indent=2)
    print("\n结果写入 ai_bench_results.json")


def main() -> None:
    ap = argparse.ArgumentParser()
    ap.add_argument("--base", default="http://127.0.0.1:8010")
    ap.add_argument("--llm-rounds", type=int, default=10)
    ap.add_argument("--rag-total", type=int, default=20)
    ap.add_argument("--rag-concurrency", type=int, default=4)
    ap.add_argument("--order-no", default="ORDC0146EF54DA944D2")
    args = ap.parse_args()
    asyncio.run(main_async(args))


if __name__ == "__main__":
    main()
