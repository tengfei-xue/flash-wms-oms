"""HTTP中间件"""
import logging
import time
import uuid

from starlette.middleware.base import BaseHTTPMiddleware
from starlette.requests import Request
from starlette.responses import JSONResponse

from app.clients.base import INTERNAL_SECRET_HEADER
from app.clients.redis_client import get_redis
from app.core.config import settings
from app.schemas.common import ApiResult

logger = logging.getLogger(__name__)

_PUBLIC_PATHS = {"/health", "/docs", "/openapi.json", "/redoc"}


class RequestIdMiddleware(BaseHTTPMiddleware):
    """请求追踪 + 耗时日志"""
    async def dispatch(self, request: Request, call_next):

        # 获取请求ID
        request_id = request.headers.get("X-Request-Id") or str(uuid.uuid4())
        # 设置请求ID
        request.state.request_id = request_id
        # 记录请求开始时间
        started = time.perf_counter()
        # 调用接口处理请求
        response = await call_next(request)
        # 记录请求结束时间
        elapsed_ms = int((time.perf_counter() - started) * 1000)
        # 设置响应头
        response.headers["X-Request-Id"] = request_id
        response.headers["X-Response-Time-Ms"] = str(elapsed_ms)
        logger.info(
            "requestId=%s method=%s path=%s status=%s elapsedMs=%s",
            request_id,
            request.method,
            request.url.path,
            response.status_code,
            elapsed_ms,
        )
        return response


class RateLimitMiddleware(BaseHTTPMiddleware):
    """对高成本接口做 Redis 分钟级限流。"""

    _LIMITED_PATHS = {"/api/rag/suggest", "/api/alerts/run"}

    async def dispatch(self, request: Request, call_next):
        path = request.url.path
        if path not in self._LIMITED_PATHS:
            return await call_next(request)
        try:
            redis = get_redis()
        except RuntimeError:
            return await call_next(request)

        client = request.client.host if request.client else "unknown"
        bucket = time.strftime("%Y%m%d%H%M")
        key = f"flash:ai:ratelimit:{path}:{client}:{bucket}"
        count = await redis.incr(key)
        if count == 1:
            await redis.expire(key, 60)
        if count > settings.rate_limit_per_minute:
            return JSONResponse(
                status_code=429,
                content=ApiResult.fail(429, "请求过于频繁，请稍后重试").model_dump(),
            )
        return await call_next(request)


class AuthMiddleware(BaseHTTPMiddleware):
    """可选进程内鉴权：Internal Secret 或 Bearer JWT（HS256 简单校验存在即可）。"""

    async def dispatch(self, request: Request, call_next):
        if not settings.ai_auth_enabled:
            return await call_next(request)
        if request.url.path in _PUBLIC_PATHS or request.url.path.startswith("/ws/"):
            return await call_next(request)

        secret = request.headers.get(INTERNAL_SECRET_HEADER)
        if secret and secret == settings.flash_internal_rpc_secret:
            return await call_next(request)

        auth = request.headers.get("Authorization", "")
        if auth.startswith("Bearer ") and len(auth) > 20:
            # 轻量：校验 token 非空且 secret 已配置；完整 JWT 验签可后续加强
            token = auth[7:].strip()
            if token and settings.ai_jwt_secret:
                try:
                    import jwt

                    jwt.decode(
                        token,
                        settings.ai_jwt_secret,
                        algorithms=["HS256"],
                        options={"verify_exp": True},
                    )
                    return await call_next(request)
                except Exception:
                    pass

        return JSONResponse(
            status_code=401,
            content=ApiResult.fail(401, "未授权：需要 Internal Secret 或有效 JWT").model_dump(),
        )
