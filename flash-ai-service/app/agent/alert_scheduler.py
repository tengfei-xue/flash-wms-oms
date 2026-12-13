""" 预警调度器，负责定期执行库存预警任务 """



import logging
import uuid

from apscheduler.schedulers.asyncio import AsyncIOScheduler

from app.clients.redis_client import get_redis
from app.agent.action_review import review_pending
from app.core.config import settings
from app.core.exceptions import DownstreamError
from app.services.alert_service import run_inventory_alert


logger = logging.getLogger(__name__)

# 初始化一个异步io调度器，用于执行库存预警任务
scheduler = AsyncIOScheduler()

# 仅当 value 仍是本节点 token 时才删除，避免误删其他节点的锁
_RELEASE_LOCK_LUA = """
if redis.call("get", KEYS[1]) == ARGV[1] then
  return redis.call("del", KEYS[1])
else
  return 0
end
"""


class AlertLockNotAcquired(Exception):
    """未抢到预警分布式锁（其他节点正在执行）。"""


async def acquire_alert_lock() -> str | None:
    """尝试获取预警锁，成功返回 owner token，失败返回 None。"""
    # 生成一个随机的 token，用于标识当前节点
    token = str(uuid.uuid4())
    # 尝试获取锁
    acquired = await get_redis().set(
        settings.alert_lock_key,
        token,
        nx=True,
        ex=settings.alert_lock_ttl_seconds,
    )
    return token if acquired else None


async def release_alert_lock(token: str) -> None:
    """按 token 安全释放锁。"""
    try:
        await get_redis().eval(_RELEASE_LOCK_LUA, 1, settings.alert_lock_key, token)
    except Exception as exc:
        logger.warning("释放预警锁失败: %s", exc)


async def run_inventory_alert_with_lock(*, wait_for_result: bool = False):
    """
    带分布式锁执行库存预警。
    wait_for_result=True 时（HTTP 触发）：抢不到锁则抛 AlertLockNotAcquired。
    wait_for_result=False 时（定时/启动）：抢不到锁则跳过并打日志。
    """
    token = await acquire_alert_lock()
    if token is None:
        if wait_for_result:
            raise AlertLockNotAcquired()
        logger.info("未获取预警分布式锁，跳过本次调度（其他节点可能正在执行）")
        return None

    try:
        return await run_inventory_alert()
    except DownstreamError as exc:
        if wait_for_result:
            raise
        logger.warning("定时预警任务失败: %s", exc.message)
        return None
    finally:
        await release_alert_lock(token)


def start_alert_scheduler() -> None:
    """启动预警调度器"""

    # 计算预警锁过期时间（分钟）
    lock_ttl_min = settings.alert_lock_ttl_seconds / 60
    # 如果预警调度间隔时间小于预警锁过期时间，则警告
    if settings.alert_schedule_minutes <= lock_ttl_min:
        logger.warning(
            "ALERT_SCHEDULE_MINUTES(%s) <= 锁 TTL(%ss)，可能导致调度被跳过；"
            "建议 schedule 明显大于 lock TTL",
            settings.alert_schedule_minutes,
            settings.alert_lock_ttl_seconds,
        )
    # 添加预警任务到调度器
    scheduler.add_job(
        run_inventory_alert_with_lock,
        trigger="interval",
        minutes=settings.alert_schedule_minutes,
        id="inventory_alert",
        replace_existing=True, # 如果任务已存在，则替换
    )
    # 启动调度器
    scheduler.add_job(review_pending, trigger="interval", minutes=1, id="action_review",
                      max_instances=1, coalesce=True, replace_existing=True)
    scheduler.start()


def shutdown_alert_scheduler() -> None:
    """关闭预警调度器"""
    if scheduler.running:
        scheduler.shutdown(wait=False)
