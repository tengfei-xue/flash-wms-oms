"""Agent 履约异常自愈相关 API"""

from fastapi import APIRouter
from fastapi.responses import JSONResponse

from app.agent.fulfillment_agent import run_agent
from app.core.exceptions import DownstreamError
from app.repositories import agent_action_repo as repo
from app.schemas.common import ApiResult

router = APIRouter(prefix="/api/agent", tags=["agent"])


@router.post("/run")
async def run(limit: int = 50, dryRun: bool = False):
    """
    触发一次履约异常自愈 Agent。

    - dryRun=true 只检测与决策，不写业务（演练/评测用）
    - dryRun=false 真实执行，写操作落审计表
    """
    try:
        result = await run_agent(limit=limit, dry_run=dryRun)
    except DownstreamError as exc:
        return JSONResponse(
            status_code=502,
            content=ApiResult.fail(502, f"下游不可用: {exc.message}").model_dump(),
        )
    return ApiResult.ok(result.to_dict())


@router.get("/actions")
async def actions(limit: int = 50):
    """查询最近的动作审计记录"""
    try:
        data = await repo.fetch_recent_actions(limit=limit)
    except Exception as exc:
        return JSONResponse(
            status_code=500,
            content=ApiResult.fail(500, f"查询审计失败: {exc}").model_dump(),
        )
    return ApiResult.ok(data)


@router.get("/stats")
async def stats(hours: int = 24):
    """Agent 处置效果统计（自动成功率、人工介入率、释放库存件数）"""
    try:
        data = await repo.action_stats(hours=hours)
    except Exception as exc:
        return JSONResponse(
            status_code=500,
            content=ApiResult.fail(500, f"统计失败: {exc}").model_dump(),
        )
    return ApiResult.ok(data)
