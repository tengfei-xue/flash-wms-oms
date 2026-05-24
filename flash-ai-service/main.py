from contextlib import asynccontextmanager

from fastapi import FastAPI

from app.agent.alert_scheduler import start_alert_scheduler
from app.agent.inventory_alert import run_inventory_alert
from app.api.alert_router import router as alert_router
from app.api.rag_router import router as rag_router
from app.api.ws_router import router as ws_router


@asynccontextmanager
async def lifespan(app: FastAPI):
    start_alert_scheduler()
    await run_inventory_alert()
    yield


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

    return app


app = create_app()


if __name__ == "__main__":
    import uvicorn

    uvicorn.run("main:app", host="0.0.0.0", port=8000, reload=True)
