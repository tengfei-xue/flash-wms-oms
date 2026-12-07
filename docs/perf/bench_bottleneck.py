"""
瓶颈归因实验：验证吞吐瓶颈来自「仓库级 Redisson 锁」而非全局。

实验设计：
  E1 同仓同 SKU   —— 全部打到 warehouse=1/SKU001（同 key、同锁）
  E2 同仓不同 SKU —— 一半 SKU001、一半 SKU002（同锁、不同 key）
  E3 对比 QPS 与 P99

预期：
  若 E2 与 E1 QPS 接近 => 瓶颈在仓级锁（锁粒度 = 整个仓库）
  若 E2 QPS 明显高于 E1 => 瓶颈在单 SKU 竞争
"""
from __future__ import annotations

import argparse
import asyncio
import json
import statistics
import time
import uuid
from typing import Any

import aiohttp


async def login(session: aiohttp.ClientSession, base: str) -> str:
    async with session.post(
        f"{base}/auth/login", json={"username": "admin", "password": "admin123"}
    ) as r:
        body = await r.json()
        return body["data"]["token"]


async def one(
    session: aiohttp.ClientSession, base: str, token: str, sku: str, tag: str
) -> tuple[int, float]:
    """单次预占，返回 (业务码, 耗时ms)"""
    order_no = f"PT{tag}-{uuid.uuid4().hex[:12]}"
    payload = {
        "warehouseId": 1,
        "orderNo": order_no,
        "orderId": 0,
        "lines": [{"skuCode": sku, "quantity": 1}],
    }
    t0 = time.perf_counter()
    try:
        async with session.post(
            f"{base}/wms/inventory/reserve/batch",
            json=payload,
            headers={"Authorization": f"Bearer {token}"},
        ) as r:
            elapsed = (time.perf_counter() - t0) * 1000
            body = await r.json()
            return body.get("code", -1), elapsed
    except Exception:
        return -1, (time.perf_counter() - t0) * 1000


async def run_case(
    base: str, concurrency: int, loops: int, skus: list[str], tag: str
) -> dict[str, Any]:
    """跑一组并发，返回 QPS / 延迟分位"""
    connector = aiohttp.TCPConnector(limit=0)
    timeout = aiohttp.ClientTimeout(total=600)
    lat: list[float] = []
    codes: dict[int, int] = {}

    async with aiohttp.ClientSession(connector=connector, timeout=timeout) as session:
        token = await login(session, base)

        async def worker(wid: int) -> None:
            sku = skus[wid % len(skus)]  # 轮询分配 SKU
            for _ in range(loops):
                code, ms = await one(session, base, token, sku, tag)
                lat.append(ms)
                codes[code] = codes.get(code, 0) + 1

        t0 = time.perf_counter()
        await asyncio.gather(*[worker(i) for i in range(concurrency)])
        wall = time.perf_counter() - t0

    def pct(p: float) -> float:
        d = sorted(lat)
        i = min(len(d) - 1, int(round(p / 100 * (len(d) - 1))))
        return round(d[i], 2)

    return {
        "concurrency": concurrency,
        "loops": loops,
        "skus": skus,
        "total": len(lat),
        "wallSeconds": round(wall, 3),
        "qps": round(len(lat) / wall, 2),
        "avgMs": round(statistics.fmean(lat), 2),
        "p50Ms": pct(50),
        "p95Ms": pct(95),
        "p99Ms": pct(99),
        "codes": {str(k): v for k, v in sorted(codes.items())},
    }


async def main_async(args) -> dict:
    results: dict[str, Any] = {"meta": {"base": args.base, "note": "瓶颈归因实验"}}

    print("=" * 62)
    print("E1 同仓同 SKU（warehouse=1 / 全部 SKU001）")
    print("=" * 62)
    e1 = []
    for c in args.ladders:
        r = await run_case(args.base, c, args.loops, ["SKU001"], f"E1c{c}")
        e1.append(r)
        print(f"  [{c:>3}] QPS={r['qps']:>7} avg={r['avgMs']:>7}ms "
              f"p99={r['p99Ms']:>7}ms codes={r['codes']}")
    results["E1_sameSku"] = e1

    print()
    print("=" * 62)
    print("E2 同仓不同 SKU（warehouse=1 / SKU001+SKU002 轮询）")
    print("=" * 62)
    e2 = []
    for c in args.ladders:
        r = await run_case(args.base, c, args.loops, ["SKU001", "SKU002"], f"E2c{c}")
        e2.append(r)
        print(f"  [{c:>3}] QPS={r['qps']:>7} avg={r['avgMs']:>7}ms "
              f"p99={r['p99Ms']:>7}ms codes={r['codes']}")
    results["E2_diffSku"] = e2

    # 归因结论
    print()
    print("=" * 62)
    print("归因对比")
    print("=" * 62)
    for a, b in zip(e1, e2):
        ratio = b["qps"] / a["qps"] if a["qps"] else 0
        verdict = "仓级锁瓶颈" if ratio < 1.3 else "单SKU竞争为主"
        print(f"  并发{a['concurrency']:>3}: 同SKU={a['qps']:>7}QPS  "
              f"异SKU={b['qps']:>7}QPS  倍数={ratio:.2f}x  -> {verdict}")

    with open("bottleneck_attribution.json", "w", encoding="utf-8") as f:
        json.dump(results, f, ensure_ascii=False, indent=2)
    print("\n结果写入 bottleneck_attribution.json")
    return results


def main() -> None:
    ap = argparse.ArgumentParser()
    ap.add_argument("--base", default="http://10.104.0.111:18080")
    ap.add_argument("--ladders", type=int, nargs="+", default=[50, 100, 200])
    ap.add_argument("--loops", type=int, default=10)
    args = ap.parse_args()
    asyncio.run(main_async(args))


if __name__ == "__main__":
    main()
