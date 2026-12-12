"""
Agent 大规模评测：在 1000+ 真实卡点上验证处置能力。

与之前 30 条小样本评测的区别：
  - 样本量 1000+，接近生产量级
  - 覆盖 102 个 SKU、1200 条 LOCKED 预占
  - 统计口径区分「成功释放」「正确跳过」「失败」

用法：
  在隔离评测环境设置 FLASH_GATEWAY_URL、FLASH_SERVICE_USERNAME、FLASH_SERVICE_PASSWORD。
  以下命令会实际执行批量处置。
  python eval_agent_scale.py --base http://127.0.0.1:8010 --limit 1000
"""

from __future__ import annotations

import argparse
import asyncio
import json
import os
import time
from typing import Any

import aiohttp


async def call(session: aiohttp.ClientSession, method: str, url: str, **kw) -> dict:
    async with session.request(method, url, **kw) as r:
        return await r.json()


async def get_stats(session: aiohttp.ClientSession, base: str, hours: int = 1) -> dict:
    body = await call(session, "GET", f"{base}/api/agent/stats", params={"hours": hours})
    return body.get("data") or {}


async def get_inventory_snapshot() -> dict[str, int]:
    """通过 WMS 接口读当前锁定量与可用量"""
    import urllib.request

    gateway = os.environ["FLASH_GATEWAY_URL"].rstrip("/")

    def _post(path: str, data=None, token=None):
        req = urllib.request.Request(
            f"{gateway}{path}",
            data=json.dumps(data).encode() if data else b"",
            headers={"Content-Type": "application/json",
                     **({"Authorization": f"Bearer {token}"} if token else {})},
            method="POST",
        )
        with urllib.request.urlopen(req, timeout=30) as r:
            return json.loads(r.read().decode())

    def _get(path: str, token: str):
        req = urllib.request.Request(
            f"{gateway}{path}",
            headers={"Authorization": f"Bearer {token}"},
        )
        with urllib.request.urlopen(req, timeout=30) as r:
            return json.loads(r.read().decode())

    token = _post("/auth/login", {
        "username": os.environ["FLASH_SERVICE_USERNAME"],
        "password": os.environ["FLASH_SERVICE_PASSWORD"],
    })["data"]["token"]
    stats = _get("/wms/inventory/stats", token)["data"]
    return {
        "totalLocked": sum(int(i.get("lockedQty") or 0) for i in stats),
        "totalAvailable": sum(int(i.get("availableQty") or 0) for i in stats),
        "skuCount": len(stats),
        "lockedSkuCount": sum(1 for i in stats if int(i.get("lockedQty") or 0) > 0),
    }


async def main_async(args) -> None:
    result: dict[str, Any] = {"meta": {"base": args.base, "limit": args.limit}}

    before = await get_inventory_snapshot()
    print("=" * 66)
    print("执行前库存快照")
    print("=" * 66)
    print(f"  SKU 总数     : {before['skuCount']}")
    print(f"  有锁定的 SKU : {before['lockedSkuCount']}")
    print(f"  总锁定量     : {before['totalLocked']}")
    print(f"  总可用量     : {before['totalAvailable']}")
    result["before"] = before

    timeout = aiohttp.ClientTimeout(total=7200)
    async with aiohttp.ClientSession(timeout=timeout) as session:
        stats_before = await get_stats(session, args.base, hours=1)
        print(f"\n执行前审计统计: total={stats_before.get('totalActions')} "
              f"success={stats_before.get('success')} released={stats_before.get('releasedQty')}")

        print()
        print("=" * 66)
        print(f"开始批量处置（limit={args.limit}）")
        print("=" * 66)
        t0 = time.perf_counter()
        run = await call(
            session, "POST", f"{args.base}/api/agent/run",
            params={"limit": args.limit, "dryRun": "false"},
        )
        elapsed = time.perf_counter() - t0
        data = run.get("data") or {}

        print(f"  检测卡点  : {data.get('detected')}")
        print(f"  决策数    : {data.get('decisions')}")
        print(f"  执行数    : {data.get('executed')}")
        print(f"  成功      : {data.get('success')}")
        print(f"  失败      : {data.get('failed')}")
        print(f"  跳过      : {data.get('skipped')}")
        print(f"  释放件数  : {data.get('releasedQty')}")
        print(f"  总耗时    : {elapsed:.1f}s")
        print(f"  单均耗时  : {elapsed / max(data.get('executed', 1), 1) * 1000:.0f}ms")

        result["run"] = {
            "detected": data.get("detected"),
            "decisions": data.get("decisions"),
            "executed": data.get("executed"),
            "success": data.get("success"),
            "failed": data.get("failed"),
            "skipped": data.get("skipped"),
            "releasedQty": data.get("releasedQty"),
            "llmUsed": data.get("llmUsed"),
            "llmSteps": data.get("llmSteps"),
            "wallSeconds": round(elapsed, 2),
            "avgMsPerOrder": round(elapsed / max(data.get("executed", 1), 1) * 1000, 1),
        }

        stats_after = await get_stats(session, args.base, hours=1)

    after = await get_inventory_snapshot()
    print()
    print("=" * 66)
    print("执行后库存快照")
    print("=" * 66)
    print(f"  有锁定的 SKU : {after['lockedSkuCount']}")
    print(f"  总锁定量     : {after['totalLocked']}")
    print(f"  总可用量     : {after['totalAvailable']}")
    print(f"  锁定量变化   : {before['totalLocked']} -> {after['totalLocked']} "
          f"({after['totalLocked'] - before['totalLocked']:+d})")
    print(f"  可用量变化   : {before['totalAvailable']} -> {after['totalAvailable']} "
          f"({after['totalAvailable'] - before['totalAvailable']:+d})")

    result["after"] = after
    result["inventoryDelta"] = {
        "lockedDelta": after["totalLocked"] - before["totalLocked"],
        "availableDelta": after["totalAvailable"] - before["totalAvailable"],
    }
    result["statsBefore"] = stats_before
    result["statsAfter"] = stats_after

    with open("agent_scale_results.json", "w", encoding="utf-8") as f:
        json.dump(result, f, ensure_ascii=False, indent=2)
    print("\n结果写入 agent_scale_results.json")


def main() -> None:
    ap = argparse.ArgumentParser()
    ap.add_argument("--base", default="http://127.0.0.1:8010")
    ap.add_argument("--limit", type=int, default=1000)
    args = ap.parse_args()
    asyncio.run(main_async(args))


if __name__ == "__main__":
    main()
