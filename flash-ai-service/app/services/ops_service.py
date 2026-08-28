"""运营只读能力：异常单扫描、补货草稿、仓日报（均不写交易）。"""

import logging
from datetime import datetime

from app.agent.inventory_rules import aggregate_by_warehouse
from app.clients.oms_client import OmsClient
from app.core.config import settings
from app.services.alert_service import get_latest_alert, run_inventory_alert

logger = logging.getLogger(__name__)

# 真正异常态：文案强调优先人工处理（非「履约中关注」）
_EXCEPTIONAL_STATUSES = frozenset({"WMS_EXCEPTIONAL", "DELIVER_EXCEPTIONAL"})


def _scan_reason_for_status(status: str) -> str:
    """按状态区分扫描原因文案。"""
    if status in _EXCEPTIONAL_STATUSES:
        return f"订单处于异常态 {status}，建议优先人工处理"
    # 履约中状态：仅作关注候选（OMS 暂无精确超时字段）
    return f"状态处于 {status}，建议人工关注履约时效"


async def scan_exception_orders(page_size: int = 50) -> dict:
    """
    按配置状态拉取需关注订单（异常态 + 履约中关注态）。
    OMS 暂无超时/SLA 字段时，以状态集合为口径（只读）。
    """
    oms = OmsClient()
    statuses = [s.strip() for s in settings.exception_order_statuses.split(",") if s.strip()]
    all_records: list[dict] = []
    for status in statuses:
        try:
            # 按状态分页拉取订单（只读）
            page = await oms.page_orders(page_num=1, page_size=page_size, status=status)
            records = page.get("records") or []
            for r in records:
                if isinstance(r, dict):
                    r = dict(r)
                    r["scanReason"] = _scan_reason_for_status(status)
                    all_records.append(r)
        except Exception as exc:
            logger.warning("扫描状态 %s 失败: %s", status, exc)
    return {
        "generatedAt": datetime.now().strftime("%Y-%m-%d %H:%M:%S"),
        "statuses": statuses,
        "count": len(all_records),
        "orders": all_records,
        # 说明边界：当前无精确超时字段，勿理解为已做 SLA 超时检测
        "note": "只读扫描，不修改订单状态；精确超时需 OMS 补充字段后可增强",
    }


async def build_replenishment_draft() -> dict:
    """按最新预警生成补货建议草稿（须人工确认后由 WMS/Admin 执行）。"""
    alert = await get_latest_alert()
    if alert is None:
        alert = await run_inventory_alert()
    drafts = []
    for item in alert.items:
        data = item.model_dump(by_alias=True)
        available = data.get("redisAvailableQty", 0)
        velocity = float(data.get("dailySalesVelocity") or 0)
        safety = int(data.get("safetyStock") or 0)
        # 建议补到：覆盖 7 天销量与安全库存的较大者
        cover = int(velocity * 7) if velocity > 0 else max(safety, 10)
        suggest_qty = max(cover - available, 0)
        # 如果建议补货量小于等于 0 且风险等级为 WARNING 或 CRITICAL，则建议补货量为安全库存与当前库存的差值，但不低于 5
        if suggest_qty <= 0 and data.get("riskLevel") in ("WARNING", "CRITICAL"):
            suggest_qty = max(safety - available, 5)
        drafts.append(
            {
                "warehouseId": data.get("warehouseId"),
                "skuCode": data.get("skuCode"),
                "skuName": data.get("skuName"),
                "riskLevel": data.get("riskLevel"),
                "currentAvailable": available,
                "safetyStock": safety,
                "suggestedQty": suggest_qty,
                "reason": data.get("reason") or f"预计 {data.get('daysToStockout')} 天断货",
            }
        )
    return {
        "generatedAt": datetime.now().strftime("%Y-%m-%d %H:%M:%S"),
        "sourceAlertLevel": alert.level,
        "drafts": drafts,
        "note": "草稿仅供人工确认，AI 不会调用入库/调库存接口",
    }


async def warehouse_daily_report() -> dict:
    alert = await get_latest_alert()
    if alert is None:
        alert = await run_inventory_alert()
    items = [i.model_dump(by_alias=True) for i in alert.items]
    return {
        "generatedAt": datetime.now().strftime("%Y-%m-%d %H:%M:%S"),
        "alertLevel": alert.level,
        "summary": alert.summary,
        "warehouses": aggregate_by_warehouse(items),
    }
