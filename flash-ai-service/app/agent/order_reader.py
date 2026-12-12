"""
履约卡点数据采集：直接读库获取订单与预占信息。

为什么读库而不走 OMS 接口：
  OMS 列表接口为瘦响应（无 createTime），详情接口同样未暴露 createTime，
  而卡点判定的核心依据正是"订单存活时长"。接口无法提供，
  因此该采集层直连业务库只读查询，避免为 Agent 单独改 Java 侧 DTO。
"""

from __future__ import annotations

import logging
from datetime import datetime
from typing import Any

from app.clients.mysql_client import get_mysql_pool

logger = logging.getLogger(__name__)

# 需要扫描的订单状态（可能卡滞的履约阶段）
SCAN_STATUSES = (
    "PENDING_PAYMENT",
    "ALLOCATING",
    "PICKING",
    "PACKED",
    "WAITING_RIDER",
    "DELIVER_EXCEPTIONAL",
    "WMS_EXCEPTIONAL",
)


async def fetch_order_detail_with_age(order_no: str) -> dict[str, Any]:
    """
    查询单个订单的创建时间与存活分钟数。

    背景：OMS 的订单详情接口未暴露 createTime，导致 Agent 无法验证
    「订单是否超过支付窗口」这一关键判据（由反思节点发现并指出）。
    此处直接读业务库补全该字段。

    Returns:
        {"createTime": "...", "ageMinutes": int, "orderStatus": str}
    """
    pool = get_mysql_pool()
    sql = """
        SELECT order_no, order_status, create_time
        FROM oms_order
        WHERE order_no = %s AND deleted = 0
        LIMIT 1
    """
    async with pool.acquire() as conn:
        async with conn.cursor() as cur:
            await cur.execute(sql, (order_no,))
            row = await cur.fetchone()

    if not row:
        return {}

    _, status, create_time = row
    age = 0
    if isinstance(create_time, datetime):
        age = max(0, int((datetime.now() - create_time).total_seconds() // 60))

    return {
        "orderNo": row[0],
        "orderStatus": status,
        "createTime": create_time.strftime("%Y-%m-%d %H:%M:%S") if isinstance(create_time, datetime) else str(create_time),
        "ageMinutes": age,
    }


async def fetch_candidate_orders(limit: int = 200) -> list[dict[str, Any]]:
    """
    拉取候选订单（含创建时间与预占汇总）。

    Returns:
        每项包含 orderNo / orderStatus / warehouseId / createTime / ageMinutes /
        reserveQty / skuCodes
    """
    pool = get_mysql_pool()
    placeholders = ",".join(["%s"] * len(SCAN_STATUSES))
    sql = f"""
        SELECT o.order_no, o.order_status, o.warehouse_id, o.create_time,
               COALESCE(r.reserve_qty, 0)  AS reserve_qty,
               COALESCE(r.sku_codes, '')   AS sku_codes
        FROM oms_order o
        LEFT JOIN (
            SELECT order_no,
                   SUM(reserve_qty) AS reserve_qty,
                   GROUP_CONCAT(DISTINCT sku_code) AS sku_codes
            FROM wms_inventory_reserve
            WHERE reserve_status = 'LOCKED'
            GROUP BY order_no
        ) r ON r.order_no = o.order_no
        WHERE o.order_status IN ({placeholders})
          AND o.deleted = 0
        ORDER BY o.create_time ASC
        LIMIT %s
    """
    async with pool.acquire() as conn:
        async with conn.cursor() as cur:
            await cur.execute(sql, (*SCAN_STATUSES, limit))
            rows = await cur.fetchall()

    now = datetime.now()
    out: list[dict[str, Any]] = []
    for row in rows:
        order_no, status, warehouse_id, create_time, reserve_qty, sku_codes = row
        age = 0
        if isinstance(create_time, datetime):
            age = max(0, int((now - create_time).total_seconds() // 60))
        out.append(
            {
                "orderNo": order_no,
                "orderStatus": status,
                "warehouseId": warehouse_id,
                "createTime": create_time,
                "ageMinutes": age,
                "reserveQty": int(reserve_qty or 0),
                "skuCodes": [s for s in (sku_codes or "").split(",") if s],
            }
        )
    return out
