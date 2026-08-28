import logging
from typing import Any

import httpx
from tenacity import retry, retry_if_exception_type, stop_after_attempt, wait_fixed

from app.core.config import settings
from app.core.exceptions import DownstreamError, NotFoundError

logger = logging.getLogger(__name__)

INTERNAL_SECRET_HEADER = "X-Flash-Internal-Secret"

_http_client: httpx.AsyncClient | None = None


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


class BaseClient:

    def __init__(self, base_url: str, service_name: str) -> None:
        self.base_url = base_url.rstrip("/")
        self.service_name = service_name


    def _headers(self) -> dict[str, str]:
        """获取请求头"""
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
            # 使用全局连接池发起GET请求，并获取响应
            response = await get_http_client().get(url, headers=self._headers())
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
