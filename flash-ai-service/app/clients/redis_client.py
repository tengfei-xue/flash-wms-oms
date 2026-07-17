import logging

import redis.asyncio as redis

from app.core.config import settings

logger = logging.getLogger(__name__)

# 创建一个redis连接池，用于连接redis数据库
_redis: redis.Redis | None = None


async def init_redis() -> None:
    """应用启动时初始化 Redis 连接池并探活。"""
    global _redis
    _redis = redis.from_url(
        settings.redis_url,
        decode_responses=True, # 将redis的响应结果解码为字符串
    )
    await _redis.ping() # ping redis数据库，确保redis数据库连接正常
    logger.info("Redis 已连接: %s", settings.redis_url)


async def close_redis() -> None:
    """应用关闭时释放 Redis 连接池。"""
    global _redis
    if _redis is not None:
        await _redis.aclose()
        _redis = None
        logger.info("Redis 连接已关闭")


def get_redis() -> redis.Redis:
    if _redis is None:
        raise RuntimeError("Redis 未初始化，请检查 lifespan 是否已调用 init_redis()")
    return _redis
