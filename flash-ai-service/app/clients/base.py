import asyncio
import logging
import time
from typing import Any

import httpx
from tenacity import retry, retry_if_exception_type, stop_after_attempt, wait_fixed

from app.core.config import settings
from app.core.exceptions import DownstreamError, NotFoundError

logger = logging.getLogger(__name__)

INTERNAL_SECRET_HEADER = "X-Flash-Internal-Secret"

_http_client: httpx.AsyncClient | None = None

# ---- 服务账号 JWT 缓存（网关只认 JWT，AI 服务需自行换取）----
_token_cache: dict[str, Any] = {"token": "", "expire_at": 0.0}
_token_lock = asyncio.Lock()


def _format_transport_error(exc: httpx.TransportError) -> str:
    """httpx ReadTimeout/ConnectTimeout 的 str() 常为空，需补全可读信息。"""
    msg = str(exc).strip()
    if msg:
        return msg
    name = type(exc).__name__
    if name == "ReadTimeout":
        return f"读取超时（>{settings.http_timeout_seconds}s），请确认 OMS/WMS 已启动且响应正常"
    if name == "ConnectTimeout":
        return f"连接超时（>{settings.http_timeout_seconds}s），请确认服务地址可达"
    if name == "ConnectError":
        return "连接被拒绝，请确认目标服务已启动"
    return name


async def init_http_client() -> None:
    """应用启动时创建全局 AsyncClient，复用连接池。"""
    global _http_client
    if _http_client is not None:
        return
    timeout = httpx.Timeout(
        connect=min(5.0, settings.http_timeout_seconds),
        read=settings.http_timeout_seconds,
        write=min(5.0, settings.http_timeout_seconds),
        pool=min(5.0, settings.http_timeout_seconds),
    )
    _http_client = httpx.AsyncClient(timeout=timeout)
    logger.info("HTTP 客户端已初始化 (readTimeout=%ss)", settings.http_timeout_seconds)


async def close_http_client() -> None:
    """应用关闭时优雅释放连接池。"""
    global _http_client
    if _http_client is not None:
        await _http_client.aclose()
        _http_client = None
        logger.info("HTTP 客户端已关闭")


def get_http_client() -> httpx.AsyncClient:
    if _http_client is None:
        raise RuntimeError("HTTP 客户端未初始化，请检查 lifespan 是否已调用 init_http_client()")
    return _http_client


async def _fetch_service_token() -> str:
    """用服务账号登录换取 JWT，结果带余量缓存。"""
    async with _token_lock:
        now = time.time()
        if _token_cache["token"] and _token_cache["expire_at"] > now:
            return _token_cache["token"]
        client = get_http_client()
        url = f"{settings.flash_auth_base_url.rstrip('/')}/auth/login"
        try:
            resp = await client.post(
                url,
                json={
                    "username": settings.flash_service_username,
                    "password": settings.flash_service_password,
                },
            )
        except httpx.HTTPError as exc:
            raise DownstreamError("auth", f"服务账号登录失败: {_format_transport_error(exc)}") from exc
        if resp.status_code != 200:
            raise DownstreamError("auth", f"服务账号登录 HTTP {resp.status_code}")
        body = resp.json()
        if body.get("code") != 200:
            raise DownstreamError("auth", body.get("message", "服务账号登录被拒绝"))
        data = body.get("data") or {}
        token = data.get("token") or ""
        if not token:
            raise DownstreamError("auth", "登录响应缺少 token")
        # 提前 5 分钟过期，避免边界失效
        ttl = float(data.get("expiresIn") or 3600) - 300
        _token_cache["token"] = token
        _token_cache["expire_at"] = now + max(ttl, 60)
        logger.info("服务账号 JWT 已刷新，有效期约 %.0fs", max(ttl, 60))
        return token


async def get_auth_headers() -> dict[str, str]:
    """构造下游请求头：Internal Secret + Bearer JWT。"""
    headers: dict[str, str] = {}
    if settings.flash_internal_rpc_secret:
        headers[INTERNAL_SECRET_HEADER] = settings.flash_internal_rpc_secret
    try:
        headers["Authorization"] = f"Bearer {await _fetch_service_token()}"
    except DownstreamError as exc:
        logger.warning("换取服务账号 JWT 失败: %s", exc.message)
    return headers


class BaseClient:

    def __init__(self, base_url: str, service_name: str) -> None:
        self.base_url = base_url.rstrip("/")
        self.service_name = service_name


    def _headers(self) -> dict[str, str]:
        """同步请求头（仅 Internal Secret；JWT 由异步方法补齐）"""
        headers: dict[str, str] = {}
        if settings.flash_internal_rpc_secret:
            headers[INTERNAL_SECRET_HEADER] = settings.flash_internal_rpc_secret
        return headers

    async def _get(self, path: str) -> dict[str, Any]:
        """对外 GET：TransportError 重试耗尽后统一转为 DownstreamError。"""
        try:
            return await self._get_with_retry(path)
        except httpx.TransportError as exc:
            detail = _format_transport_error(exc)
            logger.warning("[%s] 请求失败(网络): %s", self.service_name, detail)
            raise DownstreamError(self.service_name, detail) from exc

    @retry(
        retry=retry_if_exception_type(httpx.TransportError),
        stop=stop_after_attempt(2),
        wait=wait_fixed(0.5),
        reraise=True,
    )
    async def _get_with_retry(self, path: str) -> dict[str, Any]:
        """复用全局连接池发起 GET；TransportError 向上抛出供 tenacity 重试。"""
        url = f"{self.base_url}{path}"
        try:
            # 使用全局连接池发起GET请求（携带 JWT + Internal Secret）
            headers = await get_auth_headers()
            response = await get_http_client().get(url, headers=headers)
        except httpx.TransportError:
            raise
        except httpx.HTTPError as exc:
            logger.warning("[%s] 请求失败: %s", self.service_name, exc)
            raise DownstreamError(self.service_name, str(exc)) from exc

        if response.status_code == 404:
            raise NotFoundError()
        if response.status_code != 200:
            raise DownstreamError(
                self.service_name,
                f"HTTP {response.status_code}: {response.text[:200]}",
            )

        body = response.json()
        code = body.get("code", 200)
        if code == 404:
            raise NotFoundError()
        if code != 200:
            raise DownstreamError(
                self.service_name,
                body.get("message", f"业务码 {code}"),
            )
        return body
