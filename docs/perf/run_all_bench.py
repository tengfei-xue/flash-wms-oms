#!/usr/bin/env python3
"""阶梯并发压测编排器：自动重置基线 -> 跑各并发档 -> 采集结果"""
from __future__ import annotations

import json
import subprocess
import sys
import time

MYSQL = r"D:\soft\bin\mysql.exe"
REDIS = r"D:\soft\Redis\redis-cli.exe"
DB = ["-h", "YOUR_HOST", "-P", "3307", "-u", "root", "-pYOUR_DB_PASSWORD"]
RDS = ["-h", "YOUR_HOST", "-p", "6379", "-a", "YOUR_REDIS_PASSWORD", "--no-auth-warning"]
BASE = "http://YOUR_HOST:18080"
INITIAL = 100_000  # 吞吐场景用大库存避免"库存不足"干扰


def sql(stmt: str) -> str:
    r = subprocess.run(
        [MYSQL, *DB, "--skip-column-names", "-e", f"USE flash_wms_oms; {stmt}"],
        capture_output=True, text=True, encoding="utf-8", errors="replace",
    )
    return r.stdout.strip()


def reset_baseline(available: int) -> None:
    """重置 SKU001 三账为 available，并清空历史压测数据"""
    sql("DELETE FROM wms_inventory_reserve WHERE order_no LIKE 'PT%';")
    sql("DELETE FROM wms_inventory_flow WHERE biz_no LIKE 'PT%';")
    sql(
        f"UPDATE wms_inventory SET physical_qty={available}, locked_qty=0, "
        f"available_qty={available}, version=version+1, update_time=NOW() "
        f"WHERE warehouse_id=1 AND sku_code='SKU001';"
    )


def sync_redis() -> None:
    """调 API 同步 Redis（应用侧权威）"""
    import urllib.request

    def post(path: str, data=None, token=None):
        req = urllib.request.Request(
            f"{BASE}{path}",
            data=json.dumps(data).encode() if data else b"",
            headers={"Content-Type": "application/json",
                     **({"Authorization": f"Bearer {token}"} if token else {})},
            method="POST",
        )
        with urllib.request.urlopen(req, timeout=30) as r:
            return json.loads(r.read().decode())

    token = post("/auth/login", {"username": "admin", "password": "admin123"})["data"]["token"]
    post("/wms/inventory/redis/sync", token=token)


def verify_after(label: str, expect_success: int | None = None) -> dict:
    out = sql(
        "SELECT sku_code,physical_qty,locked_qty,available_qty,"
        "(physical_qty=available_qty+locked_qty) FROM wms_inventory "
        "WHERE warehouse_id=1 AND sku_code='SKU001';"
    )
    parts = out.split("\t")
    row = {
        "label": label,
        "physical": int(parts[1]) if len(parts) > 4 else None,
        "locked": int(parts[2]) if len(parts) > 4 else None,
        "available": int(parts[3]) if len(parts) > 4 else None,
        "balanceOk": parts[4] == "1" if len(parts) > 4 else None,
    }
    locked_sum = sql(
        "SELECT COALESCE(SUM(reserve_qty),0) FROM wms_inventory_reserve "
        "WHERE warehouse_id=1 AND sku_code='SKU001' AND reserve_status='LOCKED' AND order_no LIKE 'PT%';"
    )
    row["lockedSum"] = int(locked_sum or 0)
    if expect_success is not None:
        row["noOversell"] = row["lockedSum"] <= expect_success
    return row


def run_bench(scenario: str, concurrency: int, loops: int = 1, initial: int = 100) -> dict:
    cmd = [
        sys.executable, "bench_reserve.py", scenario,
        "--url", BASE, "--concurrency", str(concurrency),
        "--loops", str(loops), "--initial", str(initial),
        "--sku", "SKU001", "--tag", f"s{concurrency}-{int(time.time()) % 100000}",
    ]
    r = subprocess.run(cmd, capture_output=True, text=True, encoding="utf-8", errors="replace")
    if r.returncode not in (0, 1):
        return {"error": r.stderr[-500:], "scenario": scenario}
    try:
        return json.loads(r.stdout)
    except json.JSONDecodeError:
        return {"error": "parse", "raw": r.stdout[-500:]}


def main() -> int:
    results: dict = {"meta": {"base": BASE, "initialForCorrectness": 100,
                              "note": "本机→远端服务器网络压测，含网络 RTT"}}
    ladders = [50, 100, 200, 400, 800]

    # ---- A. 超卖正确性：多档并发均验证 0 超卖
    print("=" * 60)
    print("A. 超卖正确性（初始 100，各档并发各预占 1）")
    print("=" * 60)
    correctness = []
    for c in ladders:
        reset_baseline(100)
        sync_redis()
        res = run_bench("correctness", c, initial=100)
        chk = verify_after(f"correctness-{c}", expect_success=100)
        res["dbVerify"] = chk
        res["passed"] = bool(res.get("passed")) and chk.get("noOversell")
        correctness.append(res)
        print(f"  [{c:>3} 并发] ok={res.get('ok')} notEnough={res.get('notEnough')} "
              f"oversell={res.get('oversell')} lockedSum={chk.get('lockedSum')} "
              f"balanceOK={chk.get('balanceOk')} => {'PASS' if res['passed'] else 'FAIL'}")
    results["correctness"] = correctness

    # ---- B. 吞吐性能：大库存，阶梯并发
    print()
    print("=" * 60)
    print(f"B. 吞吐性能（初始 {INITIAL}，各档并发 × 10 次循环）")
    print("=" * 60)
    throughput = []
    for c in ladders:
        reset_baseline(INITIAL)
        sync_redis()
        res = run_bench("throughput", c, loops=10)
        throughput.append(res)
        lat = res.get("latencyMs", {})
        print(f"  [{c:>3} 并发] QPS={res.get('qps')} avg={lat.get('avg')}ms "
              f"p95={lat.get('p95')}ms p99={lat.get('p99')}ms ok={res.get('ok')}/{res.get('total')}")
    results["throughput"] = throughput

    # ---- C. 幂等性
    print()
    print("=" * 60)
    print("C. 幂等性（同一 orderNo 并发重复 100 次）")
    print("=" * 60)
    reset_baseline(1000)
    sync_redis()
    idem = run_bench("idempotent", 1)
    chk = verify_after("idempotent")
    idem["dbVerify"] = chk
    idem["realDeduction"] = chk.get("lockedSum")
    idem["passed"] = chk.get("lockedSum") == 1
    results["idempotent"] = idem
    print(f"  ok={idem.get('ok')} 实际扣减={chk.get('lockedSum')} => "
          f"{'PASS (仅扣1次)' if idem['passed'] else 'FAIL'}")

    # ---- D. 读路径
    print()
    print("=" * 60)
    print("D. 读路径性能（/wms/inventory/stats，阶梯并发 × 20）")
    print("=" * 60)
    reset_baseline(INITIAL)
    sync_redis()
    reads = []
    for c in [50, 100, 200, 400]:
        res = run_bench("read", c, loops=20)
        reads.append(res)
        lat = res.get("latencyMs", {})
        print(f"  [{c:>3} 并发] QPS={res.get('qps')} avg={lat.get('avg')}ms "
              f"p95={lat.get('p95')}ms p99={lat.get('p99')}ms ok={res.get('ok')}/{res.get('total')}")
    results["read"] = reads

    with open("bench_results.json", "w", encoding="utf-8") as f:
        json.dump(results, f, ensure_ascii=False, indent=2)
    print("\n结果已写入 bench_results.json")
    return 0


if __name__ == "__main__":
    sys.exit(main())
