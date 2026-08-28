""" 预警API路由，负责处理预警相关的API请求 """

from fastapi import APIRouter, Query
from fastapi.responses import JSONResponse

from app.agent.alert_scheduler import AlertLockNotAcquired, run_inventory_alert_with_lock
from app.core.exceptions import DownstreamError
from app.schemas.common import ApiResult
from app.services.alert_service import get_latest_alert, list_alert_history




# 创建预警API路由,前缀为/api/alerts，标签为alerts
router = APIRouter(prefix="/api/alerts", tags=["alerts"])


@router.get("/latest")# 该注解表示该路由是一个GET请求，路径是/api/alerts/latest
async def latest_alert():
    """优先读 Redis 缓存；未命中时抢锁生成一次，避免双节点缓存击穿。"""

    # 尝试从Redis缓存中获取最新的预警信息
    alert = await get_latest_alert()
    if alert is not None:
        return ApiResult.ok(alert.model_dump(by_alias=True))
        
    # 如果Redis缓存中没有最新的预警信息，则抢锁生成一次预警信息
    try:
        alert = await run_inventory_alert_with_lock(wait_for_result=True)
    except AlertLockNotAcquired:
        return JSONResponse(
            status_code=409,
            content=ApiResult.fail(409, "预警正在其他节点生成中，请稍后重试").model_dump(),
        )
    except DownstreamError as exc:
        return JSONResponse(
            status_code=502,
            content=ApiResult.fail(502, f"WMS 不可用: {exc.message}").model_dump(),
        )
    return ApiResult.ok(alert.model_dump(by_alias=True))


@router.post("/run") # 该注解表示该路由是一个POST请求，路径是/api/alerts/run
async def trigger_alert():
    """手动触发库存预警：同样走分布式锁，防止多实例重复烧 LLM。"""
    try:
        # 抢锁生成一次预警信息
        alert = await run_inventory_alert_with_lock(wait_for_result=True)
    except AlertLockNotAcquired:
        return JSONResponse(
            status_code=409,
            content=ApiResult.fail(409, "预警正在其他节点执行中，请稍后重试").model_dump(),
        )
    except DownstreamError as exc:
        return JSONResponse(
            status_code=502,
            content=ApiResult.fail(502, f"WMS 不可用: {exc.message}").model_dump(),
        )
    return ApiResult.ok(alert.model_dump(by_alias=True))


@router.get("/history")
async def alert_history(
    page: int = Query(1, ge=1),
    page_size: int = Query(10, ge=1, le=50, alias="pageSize"),
):
    """分页查询预警历史。"""
    data = await list_alert_history(page=page, page_size=page_size)
    return ApiResult.ok(data)
