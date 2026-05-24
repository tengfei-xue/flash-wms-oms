from fastapi import APIRouter

from app.agent.inventory_alert import get_latest_alert, run_inventory_alert

"""
库存预警路由 ，获取库存预警信息
"""
router = APIRouter(prefix="/api/alerts", tags=["alerts"])


@router.get("/latest")
async def latest_alert():
    alert = get_latest_alert()
    if alert is None:
        alert = await run_inventory_alert()
    return {"code": 200, "message": "ok", "data": alert}


@router.post("/run")
async def trigger_alert():
    alert = await run_inventory_alert()
    return {"code": 200, "message": "ok", "data": alert}
