"""
万级并发压测：压力阶梯 + 崩溃点探测

与旧脚本的区别：
  1. 支持 1000 / 2000 / 5000 / 10000 / 20000 在途并发
  2. 连接复用（keepalive + 有限连接池），避免耗尽 Windows 16384 动态端口
  3. 显式统计「失败类型」：连接错误 / 超时 / 5xx / 业务拒绝，区分「服务端扛不住」与「压测机端口耗尽」
  4. 记录 p99.9 与最大延迟，暴露长尾

用法：
  python bench_stress.py --concurrency 5000 --loops 2 --sku SKU002
  python bench_stress.py --ladder 1000 2000 5000 10000
"""
from __future__ import annotations

import argparse
import asyncio
import json
import statistics
import sys
import time
import uuid
from collections import Counter
from dataclasses import dataclass, field
from typing import Any

import aiohttp

RESERVE_PATH = "/wms/inventory/reserve/batch"


@dataclass
class StressStats:
    """压力测试统计"""

    total: int = 0
    ok: int = 0
    not_enough: int = 0
    http_5xx: int = 0
    http_4xx: int = 0
    conn_error: int = 0
    timeout: int = 0
    other_error: int = 0
    latencies: list[float] = field(default_factory=list)
    error_kinds: Counter = field(default_factory=Counter)
    wall_start: float = 0.0
    wall_end: float = 0.0

    def pct(self, p: float) -> float:
        if not self.latencies:
            return 0.0
        d = sorted(self.latencies)
        i = min(len(d) - 1, max(0, int(round(p / 100.0 * (len(d) - 1)))))
        return round(d[i], 2)

    def as_dict(self) -> dict[str, Any]:
        wall = self.wall_end - self.wall_start
        lat = self.latencies or [0.0]
        success = self.ok + self.not_enough  # 业务正常响应（含库存不足）
        return {
            "total": self.total,
            "ok": self.ok,
            "notEnough": self.not_enough,
            "http5xx": self.http_5xx,
            "http4xx": self.http_4xx,
            "connError": self.conn_error,
            "timeout": self.timeout,
            "otherError": self.other_error,
            "businessSuccessRate": round(success / self.total * 100, 2) if self.total else 0,
            "httpSuccessRate": round((self.ok + self.not_enough) / self.total * 100, 2) if self.total else 0,
            "wallSeconds": round(wall, 3),
            "qps": round(self.total / wall, 2) if wall > 0 else 0,
            "latencyMs": {
                "min": round(min(lat), 2),
                "avg": round(statistics.fmean(lat), 2),
                "p50": self.pct(50),
                "p90": self.pct(90),
                "p95": self.pct(95),
                "p99": self.pct(99),
                "p999": self.pct(99.9),
                "max": round(max(lat), 2),
            },
            "errorKinds": dict(self.error_kinds.most_common(5)),
        }


async def login(session: aiohttp.ClientSession, base: str) -> str:
    async with session.post(
        f"{base}/auth/login", json={"username": "admin", "password": "admin123"}
    ) as r:
        return (await r.json())["data"]["token"]


async def one_request(
    session: aiohttp.ClientSession, base: str, token: str,
    sku: str, stats: StressStats, timeout_s: float,
) -> None:
    """单次预占请求，精细分类失败原因"""
    payload = {
        "warehouseId": 1,
        "orderNo": f"PTST-{uuid.uuid4().hex[:14]}",
        "orderId": 0,
        "lines": [{"skuCode": sku, "quantity": 1}],
    }
    t0 = time.perf_counter()
    stats.total += 1
    try:
        async with session.post(
            f"{base}{RESERVE_PATH}",
            json=payload,
            headers={"Authorization": f"Bearer {token}"},
            timeout=aiohttp.ClientTimeout(total=timeout_s),
        ) as r:
            stats.latencies.append((time.perf_counter() - t0) * 1000)
            if r.status >= 500:
                stats.http_5xx += 1
                stats.error_kinds[f"HTTP_{r.status}"] += 1
                return
            if r.status >= 400:
                stats.http_4xx += 1
                stats.error_kinds[f"HTTP_{r.status}"] += 1
                return
            body = await r.json()
            code = body.get("code")
            if code == 200:
                stats.ok += 1
            elif code == 1001:
                stats.not_enough += 1
            else:
                stats.other_error += 1
                stats.error_kinds[f"CODE_{code}"] += 1
    except asyncio.TimeoutError:
        stats.latencies.append((time.perf_counter() - t0) * 1000)
        stats.timeout += 1
        stats.error_kinds["Timeout"] += 1
    except aiohttp.ClientConnectorError:
        stats.latencies.append((time.perf_counter() - t0) * 1000)
        stats.conn_error += 1
        stats.error_kinds["ConnectorError"] += 1
    except aiohttp.ServerDisconnectedError:
        stats.latencies.append((time.perf_counter() - t0) * 1000)
        stats.conn_error += 1
        stats.error_kinds["ServerDisconnected"] += 1
    except Exception as exc:
        stats.latencies.append((time.perf_counter() - t0) * 1000)
        stats.other_error += 1
        stats.error_kinds[type(exc).__name__] += 1


async def run_level(args, concurrency: int, loops: int) -> dict[str, Any]:
    """
    跑一个并发档。
    连接池上限设为 concurrency 的 1/4（最少 200），强制连接复用，
    避免 16384 动态端口被 TIME_WAIT 耗尽造成假性失败。
    """
    pool_limit = max(200, min(concurrency // 2, 2000))
    connector = aiohttp.TCPConnector(
        limit=pool_limit,
        limit_per_host=pool_limit,
        ttl_dns_cache=300,
        enable_cleanup_closed=True,
        force_close=False,   # 关键：复用连接
    )
    stats = StressStats()
    timeout_s = args.timeout

    async with aiohttp.ClientSession(connector=connector) as session:
        token = await login(session, args.base)

        async def worker(_wid: int) -> None:
            for _ in range(loops):
                await one_request(session, args.base, token, args.sku, stats, timeout_s)

        # 全部请求同时发起 = 真实在途并发
        stats.wall_start = time.perf_counter()
        await asyncio.gather(*[worker(i) for i in range(concurrency)])
        stats.wall_end = time.perf_counter()

    out = stats.as_dict()
    out["concurrency"] = concurrency
    out["loopsPerWorker"] = loops
    out["poolLimit"] = pool_limit
    return out


async def main_async(args) -> None:
    results: list[dict[str, Any]] = []
    levels = args.ladder if args.ladder else [args.concurrency]

    for c in levels:
        print("=" * 70)
        print(f"并发档位: {c} 在途请求 (loops={args.loops}, pool={max(200, min(c//2, 2000))})")
        print("=" * 70)
        r = await run_level(args, c, args.loops)
        results.append(r)
        lat = r["latencyMs"]
        print(f"  QPS         : {r['qps']}")
        print(f"  业务成功率  : {r['businessSuccessRate']}%  (ok={r['ok']} 缺货={r['notEnough']})")
        print(f"  失败明细    : 5xx={r['http5xx']} 4xx={r['http4xx']} "
              f"连接错误={r['connError']} 超时={r['timeout']} 其他={r['otherError']}")
        print(f"  延迟        : avg={lat['avg']}ms p50={lat['p50']}ms "
              f"p95={lat['p95']}ms p99={lat['p99']}ms p99.9={lat['p999']}ms max={lat['max']}ms")
        if r["errorKinds"]:
            print(f"  错误类型    : {r['errorKinds']}")
        print()

        # 每档后短暂休眠，让服务端消化积压
        await asyncio.sleep(args.cooldown)

    outfile = args.out or "stress_results.json"
    with open(outfile, "w", encoding="utf-8") as f:
        json.dump({"meta": {"base": args.base, "sku": args.sku,
                            "note": "万级并发压力阶梯，连接复用模式"}, "results": results},
                  f, ensure_ascii=False, indent=2)
    print(f"结果已写入 {outfile}")


def main() -> None:
    ap = argparse.ArgumentParser(description="万级并发压测")
    ap.add_argument("--base", default="http://10.104.0.111:18080")
    ap.add_argument("--concurrency", type=int, default=1000)
    ap.add_argument("--ladder", type=int, nargs="+", default=None,
                    help="多档并发，如 --ladder 1000 2000 5000 10000")
    ap.add_argument("--loops", type=int, default=1)
    ap.add_argument("--sku", default="SKU002")
    ap.add_argument("--timeout", type=float, default=120.0)
    ap.add_argument("--cooldown", type=float, default=8.0)
    ap.add_argument("--out", default="")
    asyncio.run(main_async(ap.parse_args()))


if __name__ == "__main__":
    main()
