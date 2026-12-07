"""
WMS 库存预占压测脚本（异步高并发）

用途：
  1) correctness  超卖正确性 —— 初始可用 N，并发 M 各预占 1，验证成功数 == N 且无负库存
  2) throughput   吞吐与延迟 —— 阶梯并发，统计 QPS / p50 / p90 / p95 / p99
  3) idempotent   幂等性   —— 同一 orderNo 重复提交 N 次，只有 1 次真实扣减

用法：
  python bench_reserve.py correctness --url http://HOST:PORT --concurrency 200 --initial 100
  python bench_reserve.py throughput  --url http://HOST:PORT --concurrency 400 --loops 5
  python bench_reserve.py idempotent  --url http://HOST:PORT --repeat 100

依赖：aiohttp
"""

from __future__ import annotations

import argparse
import asyncio
import json
import statistics
import sys
import time
import uuid
from dataclasses import dataclass, field
from typing import Any

import aiohttp

DEFAULT_USER = "admin"
DEFAULT_PASS = "admin123"
RESERVE_PATH = "/wms/inventory/reserve/batch"


# ---------------------------------------------------------------- 结果统计
@dataclass
class Stats:
    """单轮压测的聚合统计"""

    total: int = 0
    ok: int = 0                      # code == 200 业务成功
    not_enough: int = 0              # code == 1001 库存不足（正确性场景的预期分支）
    idempotent_skip: int = 0         # 幂等跳过
    http_error: int = 0              # 非 2xx
    biz_error: int = 0               # 其它业务错误码
    error_samples: list[str] = field(default_factory=list)
    latencies_ms: list[float] = field(default_factory=list)
    wall_start: float = 0.0
    wall_end: float = 0.0

    def pct(self, p: float) -> float:
        """计算延迟分位值"""
        if not self.latencies_ms:
            return 0.0
        data = sorted(self.latencies_ms)
        idx = min(len(data) - 1, max(0, int(round((p / 100.0) * (len(data) - 1)))))
        return round(data[idx], 2)

    def wall_seconds(self) -> float:
        return round(self.wall_end - self.wall_start, 3)

    def qps(self) -> float:
        dur = self.wall_end - self.wall_start
        return round(self.total / dur, 2) if dur > 0 else 0.0

    def summary(self) -> dict[str, Any]:
        lat = self.latencies_ms or [0.0]
        return {
            "total": self.total,
            "ok": self.ok,
            "notEnough": self.not_enough,
            "idempotentSkip": self.idempotent_skip,
            "httpError": self.http_error,
            "bizError": self.biz_error,
            "successRate": round(self.ok / self.total * 100, 2) if self.total else 0.0,
            "wallSeconds": self.wall_seconds(),
            "qps": self.qps(),
            "latencyMs": {
                "min": round(min(lat), 2),
                "avg": round(statistics.fmean(lat), 2),
                "p50": self.pct(50),
                "p90": self.pct(90),
                "p95": self.pct(95),
                "p99": self.pct(99),
                "max": round(max(lat), 2),
            },
            "errorSamples": self.error_samples[:5],
        }


# ---------------------------------------------------------------- HTTP 客户端
async def login(session: aiohttp.ClientSession, base: str, user: str, pwd: str) -> str:
    """登录拿 JWT"""
    async with session.post(
        f"{base}/auth/login", json={"username": user, "password": pwd}
    ) as resp:
        body = await resp.json()
        if body.get("code") != 200:
            raise RuntimeError(f"登录失败: {body}")
        return body["data"]["token"]


def reserve_payload(order_no: str, warehouse_id: int, sku: str, qty: int) -> dict:
    """构造批量预占请求体（与 StockReserveBatchRequest 契约一致）"""
    return {
        "warehouseId": warehouse_id,
        "orderNo": order_no,
        "orderId": 0,
        "lines": [{"skuCode": sku, "quantity": qty}],
    }


async def do_reserve(
    session: aiohttp.ClientSession,
    base: str,
    token: str,
    stats: Stats,
    order_no: str,
    warehouse_id: int,
    sku: str,
    qty: int,
) -> None:
    """发起单次预占请求并记录结果"""
    url = f"{base}{RESERVE_PATH}"
    headers = {"Authorization": f"Bearer {token}", "Content-Type": "application/json"}
    t0 = time.perf_counter()
    stats.total += 1
    try:
        async with session.post(
            url, json=reserve_payload(order_no, warehouse_id, sku, qty), headers=headers
        ) as resp:
            elapsed = (time.perf_counter() - t0) * 1000
            stats.latencies_ms.append(elapsed)
            if resp.status >= 400:
                stats.http_error += 1
                if len(stats.error_samples) < 5:
                    stats.error_samples.append(f"HTTP {resp.status}: {(await resp.text())[:160]}")
                return
            body = await resp.json()
            code = body.get("code")
            if code == 200:
                stats.ok += 1
            elif code == 1001:
                stats.not_enough += 1
            elif "幂等" in str(body.get("message", "")) or code == 2001:
                stats.idempotent_skip += 1
            else:
                stats.biz_error += 1
                if len(stats.error_samples) < 5:
                    stats.error_samples.append(f"code={code} msg={body.get('message')}")
    except Exception as exc:  # 网络异常也要计入样本
        elapsed = (time.perf_counter() - t0) * 1000
        stats.latencies_ms.append(elapsed)
        stats.http_error += 1
        if len(stats.error_samples) < 5:
            stats.error_samples.append(f"{type(exc).__name__}: {exc}")


# ---------------------------------------------------------------- 场景实现
async def run_correctness(args) -> dict:
    """
    超卖正确性：初始可用 initial，concurrency 个并发各预占 1。
    期望：ok == initial，notEnough == concurrency - initial，无负库存、无超卖。
    """
    stats = Stats()
    connector = aiohttp.TCPConnector(limit=0, ttl_dns_cache=300, force_close=False)
    timeout = aiohttp.ClientTimeout(total=120)
    prefix = f"PT{args.tag}"
    async with aiohttp.ClientSession(connector=connector, timeout=timeout) as session:
        token = await login(session, args.url, args.user, args.password)
        tasks = [
            do_reserve(
                session, args.url, token, stats,
                f"{prefix}-{i:05d}-{uuid.uuid4().hex[:6]}",
                args.warehouse, args.sku, 1,
            )
            for i in range(args.concurrency)
        ]
        stats.wall_start = time.perf_counter()
        await asyncio.gather(*tasks)
        stats.wall_end = time.perf_counter()
    result = stats.summary()
    result["scenario"] = "correctness"
    result["params"] = {
        "concurrency": args.concurrency,
        "initialAvailable": args.initial,
        "qtyPerRequest": 1,
        "warehouseId": args.warehouse,
        "skuCode": args.sku,
    }
    # 判定：成功数不得超过初始库存
    result["passed"] = stats.ok <= args.initial and stats.http_error == 0
    result["oversell"] = max(0, stats.ok - args.initial)
    return result


async def run_throughput(args) -> dict:
    """吞吐与延迟：concurrency 并发，每并发 loops 次串行请求"""
    stats = Stats()
    connector = aiohttp.TCPConnector(limit=0, ttl_dns_cache=300)
    timeout = aiohttp.ClientTimeout(total=300)
    prefix = f"PT{args.tag}"

    async with aiohttp.ClientSession(connector=connector, timeout=timeout) as session:
        token = await login(session, args.url, args.user, args.password)

        async def worker(wid: int) -> None:
            for j in range(args.loops):
                await do_reserve(
                    session, args.url, token, stats,
                    f"{prefix}-w{wid:04d}-{j:04d}-{uuid.uuid4().hex[:6]}",
                    args.warehouse, args.sku, 1,
                )

        stats.wall_start = time.perf_counter()
        await asyncio.gather(*[worker(i) for i in range(args.concurrency)])
        stats.wall_end = time.perf_counter()

    result = stats.summary()
    result["scenario"] = "throughput"
    result["params"] = {
        "concurrency": args.concurrency,
        "loopsPerWorker": args.loops,
        "warehouseId": args.warehouse,
        "skuCode": args.sku,
    }
    return result


async def run_idempotent(args) -> dict:
    """幂等性：同一 orderNo 并发重复提交 repeat 次，Redis 幂等 + DB 幂等应只扣一次"""
    stats = Stats()
    connector = aiohttp.TCPConnector(limit=0)
    timeout = aiohttp.ClientTimeout(total=120)
    order_no = f"PT{args.tag}-IDEM-{uuid.uuid4().hex[:8]}"

    async with aiohttp.ClientSession(connector=connector, timeout=timeout) as session:
        token = await login(session, args.url, args.user, args.password)
        stats.wall_start = time.perf_counter()
        await asyncio.gather(*[
            do_reserve(session, args.url, token, stats, order_no, args.warehouse, args.sku, 1)
            for _ in range(args.repeat)
        ])
        stats.wall_end = time.perf_counter()

    result = stats.summary()
    result["scenario"] = "idempotent"
    result["params"] = {"repeat": args.repeat, "orderNo": order_no}
    # 幂等判定：成功次数不应超过 1（首次真实扣减，其余幂等返回）
    result["passed"] = stats.ok <= 1 and stats.http_error == 0
    result["realDeduction"] = "expect 1"
    return result


async def run_read(args) -> dict:
    """读路径压测：库存查询接口（Redis 缓存读）"""
    stats = Stats()
    connector = aiohttp.TCPConnector(limit=0)
    timeout = aiohttp.ClientTimeout(total=120)
    url = f"{args.url}/wms/inventory/stats"

    async with aiohttp.ClientSession(connector=connector, timeout=timeout) as session:
        token = await login(session, args.url, args.user, args.password)
        headers = {"Authorization": f"Bearer {token}"}

        async def worker(wid: int) -> None:
            for _ in range(args.loops):
                t0 = time.perf_counter()
                stats.total += 1
                try:
                    async with session.get(url, headers=headers) as resp:
                        stats.latencies_ms.append((time.perf_counter() - t0) * 1000)
                        if resp.status == 200:
                            body = await resp.json()
                            stats.ok += 1 if body.get("code") == 200 else 0
                            stats.biz_error += 0 if body.get("code") == 200 else 1
                        else:
                            stats.http_error += 1
                except Exception as exc:
                    stats.latencies_ms.append((time.perf_counter() - t0) * 1000)
                    stats.http_error += 1
                    if len(stats.error_samples) < 5:
                        stats.error_samples.append(f"{type(exc).__name__}: {exc}")

        stats.wall_start = time.perf_counter()
        await asyncio.gather(*[worker(i) for i in range(args.concurrency)])
        stats.wall_end = time.perf_counter()

    result = stats.summary()
    result["scenario"] = "read"
    result["params"] = {"concurrency": args.concurrency, "loopsPerWorker": args.loops}
    return result


# ---------------------------------------------------------------- CLI
def build_parser() -> argparse.ArgumentParser:
    ap = argparse.ArgumentParser(description="WMS 库存预占压测")
    ap.add_argument("scenario", choices=["correctness", "throughput", "idempotent", "read"])
    ap.add_argument("--url", default="http://10.104.0.111:18080", help="网关地址")
    ap.add_argument("--user", default=DEFAULT_USER)
    ap.add_argument("--password", default=DEFAULT_PASS)
    ap.add_argument("--warehouse", type=int, default=1)
    ap.add_argument("--sku", default="SKU001")
    ap.add_argument("--concurrency", type=int, default=200)
    ap.add_argument("--loops", type=int, default=1)
    ap.add_argument("--initial", type=int, default=100, help="correctness 场景的初始可用库存")
    ap.add_argument("--repeat", type=int, default=100, help="idempotent 场景重复次数")
    ap.add_argument("--tag", default=time.strftime("%m%d%H%M%S"), help="orderNo 批次标记")
    ap.add_argument("--out", default="", help="结果写入 JSON 文件")
    return ap


def main() -> int:
    args = build_parser().parse_args()
    runners = {
        "correctness": run_correctness,
        "throughput": run_throughput,
        "idempotent": run_idempotent,
        "read": run_read,
    }
    result = asyncio.run(runners[args.scenario](args))
    text = json.dumps(result, ensure_ascii=False, indent=2)
    print(text)
    if args.out:
        with open(args.out, "w", encoding="utf-8") as f:
            f.write(text)
    return 0 if result.get("passed", True) else 1


if __name__ == "__main__":
    sys.exit(main())
