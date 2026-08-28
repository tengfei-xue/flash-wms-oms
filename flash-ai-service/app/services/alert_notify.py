"""预警推送服务"""


import logging

from app.clients.base import INTERNAL_SECRET_HEADER, get_http_client
from app.core.config import settings
from app.schemas.alert import AlertResult

logger = logging.getLogger(__name__)

_LEVEL_RANK = {"INFO": 0, "WARNING": 1, "CRITICAL": 2}


def _should_notify(level: str) -> bool:
    """判断是否需要推送"""
    min_level = settings.alert_webhook_min_level.upper()
    return _LEVEL_RANK.get(level.upper(), 0) >= _LEVEL_RANK.get(min_level, 2)


def _webhook_headers() -> dict[str, str]:
    """推送到自建接收端时带上内网 Secret，便于 Admin 校验 INTERNAL_RPC。"""
    headers: dict[str, str] = {}
    if settings.flash_internal_rpc_secret:
        headers[INTERNAL_SECRET_HEADER] = settings.flash_internal_rpc_secret
    return headers


async def notify_alert_webhook(result: AlertResult) -> None:
    """通用 Webhook 推送到 flash-admin"""

    # 获取所配置的Webhook的URL
    url = (settings.alert_webhook_url or "").strip()
    if not url:
        return
    if not _should_notify(result.level):
        logger.info(
            "预警等级 %s 低于推送阈值 %s，跳过 Webhook",
            result.level,
            settings.alert_webhook_min_level,
        )
        return

    flash_alert = result.model_dump(by_alias=True)
    mode = (settings.alert_webhook_mode or "wecom").strip().lower()
    if mode == "raw":
        # raw：仅 POST flashAlert 对象，便于自建接收端
        payload = flash_alert
    else:
        # wecom（默认）：企微机器人 text + 附带 flashAlert
        text = (
            f"【Flash 库存预警】{result.level}\n"
            f"时间：{result.generated_at}\n"
            f"{result.summary}\n"
            f"风险 SKU 数：{len(result.items)}"
        )
        payload = {
            "msgtype": "text",
            "text": {"content": text},
            "flashAlert": flash_alert,
        }
    try:
        response = await get_http_client().post(
            url,
            json=payload,
            headers=_webhook_headers(),
            timeout=5.0,
        )
        if response.status_code >= 400:
            logger.warning("Webhook 推送失败 HTTP %s: %s", response.status_code, response.text[:200])
        else:
            logger.info("Webhook 推送成功 level=%s mode=%s", result.level, mode)
    except Exception as exc:
        logger.warning("Webhook 推送异常: %s", exc)
