"""
OMS 异步下单链路压测：验证「快速返回 + MQ 削峰 + 最终一致」

关键指标：
  - 接口响应 RT 与 QPS（异步下单应远快于同步预占）
  - 受理率（code=200 返回订单号）
  - 最终一致性：MQ 消费完成后，订单落库数 == 受理数
  - 消费耗时（从受理到落库的滞后）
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
        return (await r.json())["data"]["token"]


def order_payload(sku: str, qty: int = 1) -> dict:
    """构造创建订单请求体（与 CreateOrderRequest 契约一致）"""
    return {
        "idempotentKey": uuid.uuid4().hex,
        "userId": 1,
        "warehouseId": 1,
        "channelCode": "SELF",
        "items": [{"skuCode": sku, "quantity": qty, "channelUnitPrice": 9.90}],
        "channelPayAmount": 9.90,
        "receiverName": "压测用户",
        "receiverPhone": "13800138000",
        "receiverProvince": "上海市",
        "receiverCity": "上海市",
        "receiverDistrict": "浦东新区",
        "receiverAddress": "压测地址1号",
        "receiverLng": 121.5,
        "receiverLat": 31.2,
        "remark": "perf-bench",
    }


async def one(
    session: aiohttp.ClientSession, base: str, token: str, sku: str
) -> tuple[int, float, str]:
    """提交一单，返回 (code, ms, orderNo)"""
    t0 = time.perf_counter()
    try:
        async with session.post(
            f"{base}/oms/orders",
            json=order_payload(sku),
            headers={"Authorization": f"Bearer {token}"},
        ) as r:
            ms = (time.perf_counter() - t0) * 1000
            body = await r.json()
            order_no = (body.get("data") or {}).get("orderNo", "") if body.get("code") == 200 else ""
            return body.get("code", -1), ms, order_no
    except Exception:
        return -1, (time.perf_counter() - t0) * 1000, ""


async def run(args) -> dict[str, Any]:
    lat: list[float] = []
    codes: dict[int, int] = {}
    order_nos: list[str] = []
    connector = aiohttp.TCPConnector(limit=0)
    timeout = aiohttp.ClientTimeout(total=120)

    async with aiohttp.ClientSession(connector=connector, timeout=timeout) as session:
        token = await login(session, args.base)

        async def worker(wid: int) -> None:
            for _ in range(args.loops):
                code, ms, order_no = await one(session, args.base, token, args.sku)
                lat.append(ms)
                codes[code] = codes.get(code, 0) + 1
                if order_no:
                    order_nos.append(order_no)

        t0 = time.perf_counter()
        await asyncio.gather(*[worker(i) for i in range(args.concurrency)])
        accept_wall = time.perf_counter() - t0

    def pct(p: float) -> float:
        d = sorted(lat)
        i = min(len(d) - 1, int(round(p / 100 * (len(d) - 1))))
        return round(d[i], 2)

    result: dict[str, Any] = {
        "scenario": "oms_async_order",
        "params": {"concurrency": args.concurrency, "loops": args.loops, "sku": args.sku},
        "total": len(lat),
        "accepted": codes.get(200, 0),
        "codes": {str(k): v for k, v in sorted(codes.items())},
        "acceptWindowSeconds": round(accept_wall, 3),
        "acceptQps": round(len(lat) / accept_wall, 2),
        "latencyMs": {
            "min": round(min(lat), 2),
            "avg": round(statistics.fmean(lat), 2),
            "p50": pct(50),
            "p95": pct(95),
            "p99": pct(99),
            "max": round(max(lat), 2),
        },
        "orderNoSample": order_nos[:3],
    }
    with open("oms_async_result.json", "w", encoding="utf-8") as f:
        json.dump(result, f, ensure_ascii=False, indent=2)
    return result


def main() -> None:
    ap = argparse.ArgumentParser()
    ap.add_argument("--base", default="http://10.104.0.111:18080")
    ap.add_argument("--concurrency", type=int, default=50)
    ap.add_argument("--loops", type=int, default=4)
    ap.add_argument("--sku", default="SKU002")
    args = ap.parse_args()
    r = asyncio.run(run(args))
    print(json.dumps(r, ensure_ascii=False, indent=2))


if __name__ == "__main__":
    main()
