"""运营只读操作接口"""
from fastapi import APIRouter
from fastapi.responses import JSONResponse

from app.core.exceptions import DownstreamError
from app.schemas.common import ApiResult
from app.services.ops_service import (
    build_replenishment_draft,
    scan_exception_orders,
    warehouse_daily_report,
)

# 创建库存相关API路由,前缀为/api/ops，标签为ops
router = APIRouter(prefix="/api/ops", tags=["ops"])


@router.get("/exception-orders")
async def exception_orders():
    """ 拉取履约中订单列表作为「需关注」异常候选 """
    try:
        data = await scan_exception_orders()
    except DownstreamError as exc:
        return JSONResponse(
            status_code=502,
            content=ApiResult.fail(502, f"OMS 不可用: {exc.message}").model_dump(),
        )
    return ApiResult.ok(data)


@router.get("/replenishment-draft")
async def replenishment_draft():
    """ 按最新预警生成补货建议草稿（须人工确认后由 WMS/Admin 执行） """
    try:
        data = await build_replenishment_draft()
    except DownstreamError as exc:
        return JSONResponse(
            status_code=502,
            content=ApiResult.fail(502, f"WMS 不可用: {exc.message}").model_dump(),
        )
    return ApiResult.ok(data)


@router.get("/warehouse-report")
async def warehouse_report():
    """ 拉取仓库日报 """
    try:
        data = await warehouse_daily_report()
    except DownstreamError as exc:
        return JSONResponse(
            status_code=502,
            content=ApiResult.fail(502, f"下游不可用: {exc.message}").model_dump(),
        )
    return ApiResult.ok(data)
