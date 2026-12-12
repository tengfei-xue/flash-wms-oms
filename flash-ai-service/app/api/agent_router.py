"""Agent 履约异常自愈相关 API"""

from fastapi import APIRouter
from fastapi.responses import JSONResponse

from app.agent.fulfillment_agent import run_agent
from app.agent.react_agent import diagnose_and_fix, run_react_agent
from app.core.exceptions import DownstreamError
from app.repositories import agent_action_repo as repo
from app.schemas.common import ApiResult

router = APIRouter(prefix="/api/agent", tags=["agent"])


@router.post("/run")
async def run(limit: int = 50, dryRun: bool = False):
    """
    触发一次履约异常自愈 Agent（批量模式，prompt 结构化决策）。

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


@router.post("/react")
async def react(limit: int = 5, dryRun: bool = False):
    """
    触发 LangGraph ReAct Agent（工具调用模式）。

    与 /run 的区别：本接口让模型通过 Function Calling 自主决定
    调哪个工具、传什么参数、是否需要多轮，是完整的 ReAct 范式。
    """
    try:
        result = await run_react_agent(limit=limit, dry_run=dryRun)
    except DownstreamError as exc:
        return JSONResponse(
            status_code=502,
            content=ApiResult.fail(502, f"下游不可用: {exc.message}").model_dump(),
        )
    return ApiResult.ok(result)


@router.post("/react/{order_no}")
async def react_one(order_no: str, allowWrite: bool = True):
    """对单个订单跑一次 ReAct 诊断与处置（含反思自检）"""
    result = await diagnose_and_fix(order_no, allow_write=allowWrite)
    return ApiResult.ok(result)


@router.post("/multi")
async def multi(task: str, dryRun: bool = False):
    """
    多智能体协作（Supervisor + 库存分析师 + 履约修复 + 补货规划）。

    三个专职子智能体各挂自己的工具集，由 Supervisor 决定派谁。
    """
    from app.agent.multi_agent import run_multi_agent

    result = await run_multi_agent(task, dry_run=dryRun)
    return ApiResult.ok(result)


@router.post("/rules/evaluate")
async def rules_evaluate():
    """
    用规则引擎（business-rules）评估当前库存风险。
    规则以数据结构定义，与执行引擎解耦，可由运营配置。
    """
    from app.agent.rule_engine import evaluate_with_rule_engine
    from app.clients.wms_client import WmsClient

    try:
        stats = await WmsClient().get_inventory_stats()
    except Exception as exc:
        return JSONResponse(
            status_code=502,
            content=ApiResult.fail(502, f"WMS 不可用: {exc}").model_dump(),
        )
    hits = evaluate_with_rule_engine(stats)
    return ApiResult.ok({
        "evaluated": len(stats),
        "hitCount": len(hits),
        "rules": "business-rules",
        "results": hits,
    })


@router.get("/rules")
async def rules_list():
    """导出当前生效的规则集（结构化的 conditions + actions）"""
    from app.agent.rule_engine import DEFAULT_RULES

    return ApiResult.ok({"count": len(DEFAULT_RULES), "rules": DEFAULT_RULES})


@router.get("/tools")
async def tools():
    """导出 Agent 可用的 Function Calling 工具 Schema"""
    from app.agent.agent_tools import tool_schemas

    return ApiResult.ok(tool_schemas())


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
