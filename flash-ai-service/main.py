import asyncio
from contextlib import asynccontextmanager

from fastapi import FastAPI
from fastapi.responses import JSONResponse

from app.agent.alert_scheduler import (
    run_inventory_alert_with_lock,
    shutdown_alert_scheduler,
    start_alert_scheduler,
)
from app.api.alert_router import router as alert_router
from app.api.rag_router import router as rag_router
from app.api.ws_router import router as ws_router
from app.clients.base import close_http_client, init_http_client
from app.clients.redis_client import close_redis, init_redis
from app.core.exceptions import LlmUnavailableError, NotFoundError
from app.core.logging import setup_logging
from app.core.llm import is_llm_configured
from app.schemas.common import ApiResult

setup_logging()


@asynccontextmanager
async def lifespan(app: FastAPI):
    await init_http_client()
    await init_redis()
    start_alert_scheduler()
    # 启动后异步跑一次，不阻塞就绪探针
    asyncio.create_task(run_inventory_alert_with_lock())
    yield
    shutdown_alert_scheduler()
    await close_redis()
    await close_http_client()


def create_app() -> FastAPI:
    app = FastAPI(
        title="Flash AI Service",
        description="闪流即时零售 AI 增强模块",
        version="1.0.0",
        lifespan=lifespan,
    )
    app.include_router(alert_router)
    app.include_router(rag_router)
    app.include_router(ws_router)

    @app.get("/health")
    async def health():
        return {"status": "UP"}

    @app.get("/api/llm/ping")
    async def llm_ping():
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
        return JSONResponse(
            status_code=404,
            content=ApiResult.fail(404, "资源不存在").model_dump(),
        )

    return app


app = create_app()


if __name__ == "__main__":
    import uvicorn

    from app.core.config import settings

    uvicorn.run(
        "main:app",
        host=settings.ai_service_host,
        port=settings.ai_service_port,
        reload=True,
    )
