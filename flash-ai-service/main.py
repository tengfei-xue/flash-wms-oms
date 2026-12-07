import asyncio
import logging
from contextlib import asynccontextmanager
from datetime import datetime

from fastapi import FastAPI
from fastapi.responses import JSONResponse

from app.agent.alert_scheduler import (
    run_inventory_alert_with_lock,
    shutdown_alert_scheduler,
    start_alert_scheduler,
)
from app.api.alert_router import router as alert_router
from app.api.agent_router import router as agent_router
from app.api.ops_router import router as ops_router
from app.api.rag_router import router as rag_router
from app.api.ws_router import router as ws_router
from app.clients.base import close_http_client, init_http_client
from app.clients.mysql_client import close_mysql, init_mysql
from app.clients.redis_client import close_redis, get_redis, init_redis
from app.core.config import settings
from app.core.exceptions import LlmUnavailableError, NotFoundError
from app.core.llm import is_llm_configured
from app.core.logging import setup_logging
from app.core.middleware import AuthMiddleware, RateLimitMiddleware, RequestIdMiddleware
from app.rag.chroma_store import close_chroma, init_chroma, is_chroma_ready
from app.rag.sop_loader import load_sop_documents
from app.schemas.common import ApiResult
from app.services.alert_service import get_latest_alert

setup_logging()
logger = logging.getLogger(__name__)


@asynccontextmanager
async def lifespan(app: FastAPI):
    """生命周期管理函数，用于初始化和关闭应用程序资源"""
    # 1) HTTP 连接池：下游 OMS/WMS/Webhook 复用
    await init_http_client()
    # 2) Redis：分布式锁 + 最新预警缓存 + 会话
    await init_redis()
    # 3) MySQL：预警历史持久化
    await init_mysql()
    # 4) Chroma：加载 SOP；是否重建由 settings.chroma_build_on_start 控制（HA 副本宜 false）
    #    首次启动需从 AWS 下载 ~79MB ONNX 模型，网络慢时会超时；失败不阻塞 /health 与其它接口
    try:
        init_chroma(load_sop_documents(), settings)
    except Exception as exc:
        logger.warning(
            "Chroma 初始化失败（RAG 暂不可用，/health 仍可访问）: %s。"
            "首次启动需下载约 79MB ONNX 模型，网络慢易超时；可换网络后重启，"
            "或手动下载到 %%USERPROFILE%%\\.cache\\chroma\\onnx_models\\all-MiniLM-L6-v2\\onnx.tar.gz",
            exc,
        )
    # 5) 定时预警调度
    start_alert_scheduler()
    # 启动后异步跑一次，不阻塞就绪探针
    asyncio.create_task(run_inventory_alert_with_lock())
    # 这里使用yield来等待异步任务完成
    yield
    # 6) 关闭预警调度，停止异步任务
    shutdown_alert_scheduler()
    # 7) 关闭 Chroma
    close_chroma()
    # 8) 关闭 MySQL
    await close_mysql()
    # 9) 关闭 Redis
    await close_redis()
    # 10) 关闭 HTTP 连接池
    await close_http_client()


def create_app() -> FastAPI:
    """创建 FastAPI 应用实例"""
    app = FastAPI(
        title="Flash AI Service",
        description="闪流即时零售 AI 增强模块",
        version="1.0.0",
        lifespan=lifespan,
    )
    # 添加中间件
    app.add_middleware(RequestIdMiddleware)
    app.add_middleware(RateLimitMiddleware)
    app.add_middleware(AuthMiddleware)

    # 添加基础路由
    app.include_router(alert_router)
    app.include_router(rag_router)
    app.include_router(ws_router)
    app.include_router(ops_router)
    app.include_router(agent_router)

    # 添加健康检查路由
    @app.get("/health")
    async def health():
        # 健康检查：区分进程存活与依赖可用
        redis_ok = False
        mysql_ok = False
        # Chroma 就绪仅作字段暴露；失败不单独否决 UP
        chroma_ok = False
        latest_at = None
        try:
            await get_redis().ping()
            redis_ok = True
            alert = await get_latest_alert()
            if alert is not None:
                latest_at = alert.generated_at
        except Exception:
            redis_ok = False
        try:
            from app.clients.mysql_client import get_mysql_pool

            pool = get_mysql_pool()
            async with pool.acquire() as conn:
                async with conn.cursor() as cur:
                    await cur.execute("SELECT 1")
                    await cur.fetchone()
            mysql_ok = True
        except Exception:
            mysql_ok = False
        try:
            chroma_ok = bool(is_chroma_ready())
        except Exception:
            chroma_ok = False
        # Redis 与 MySQL 决定 UP/DEGRADED；chroma 仅报告，不否决
        status = "UP" if (redis_ok and mysql_ok) else "DEGRADED"
        return {
            "status": status,
            "redis": redis_ok,
            "mysql": mysql_ok,
            "chroma": chroma_ok,
            "llmConfigured": is_llm_configured(),
            "latestAlertAt": latest_at,
            "checkedAt": datetime.now().strftime("%Y-%m-%d %H:%M:%S"),
        }

    @app.get("/api/llm/ping")
    async def llm_ping():
        """LLM 健康检查"""
        if not is_llm_configured():
            return JSONResponse(
                status_code=503,
                content=ApiResult.fail(503, "LLM 未配置 OPENAI_API_KEY").model_dump(),
            )
        try:
            from app.core.llm import get_llm

            llm = get_llm()
            await llm.ainvoke("回复 OK")
            return ApiResult.ok({"status": "ok"})
        except LlmUnavailableError as exc:
            return JSONResponse(
                status_code=503,
                content=ApiResult.fail(503, str(exc)).model_dump(),
            )
        except Exception as exc:
            return JSONResponse(
                status_code=503,
                content=ApiResult.fail(503, f"LLM 调用失败: {exc}").model_dump(),
            )

    @app.exception_handler(NotFoundError)
    async def not_found_handler(_, exc: NotFoundError):
        """资源不存在处理"""
        return JSONResponse(
            status_code=404,
            content=ApiResult.fail(404, "资源不存在").model_dump(),
        )

    return app


app = create_app()


if __name__ == "__main__":
    import uvicorn
    """启动 FastAPI 应用"""
    uvicorn.run(
        "main:app",
        host=settings.ai_service_host,
        port=settings.ai_service_port,
        reload=True,
    )
