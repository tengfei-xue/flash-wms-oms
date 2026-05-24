from datetime import datetime

from app.clients.wms_client import WmsClient
from app.core.llm import get_llm


"""
库存预警 
"""


_latest_alert: dict | None = None


async def run_inventory_alert() -> dict:
    global _latest_alert
    wms_client = WmsClient()
    stats = await wms_client.get_inventory_stats()

    risk_items = []
    for item in stats:
        stock = item.get("redisStock", item.get("stock", 0))
        velocity = item.get("dailySalesVelocity", 0)
        if velocity > 0 and stock / velocity <= 3:
            risk_items.append(item)

    if not risk_items:
        _latest_alert = {
            "generatedAt": datetime.now().isoformat(),
            "level": "INFO",
            "summary": "当前无 3 天内断货风险 SKU",
            "items": [],
        }
        return _latest_alert

    prompt = (
        "你是供应链库存预警分析师。根据以下 SKU 数据，生成简洁的中文预警报告，"
        "包含风险等级、预计断货天数、补货建议：\n"
        f"{risk_items}"
    )

    try:
        llm = get_llm()
        report = await llm.ainvoke(prompt)
        summary = report.content if hasattr(report, "content") else str(report)
    except Exception as exc:
        summary = f"[Mock 预警] 检测到 {len(risk_items)} 个 SKU 可能在 3 天内断货。LLM 调用失败: {exc}"

    _latest_alert = {
        "generatedAt": datetime.now().isoformat(),
        "level": "WARNING",
        "summary": summary,
        "items": risk_items,
    }
    return _latest_alert


def get_latest_alert() -> dict | None:
    return _latest_alert
