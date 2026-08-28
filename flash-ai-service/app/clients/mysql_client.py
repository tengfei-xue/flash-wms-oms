"""
MySQL 异步连接池：供 AI 预警历史等持久化使用。
库表约定见 docker/mysql/init.sql 中的 ai_inventory_alert。
"""

from __future__ import annotations

import logging
from typing import Any

import aiomysql

from app.core.config import settings

# 模块日志
logger = logging.getLogger(__name__)

# 全局连接池单例（在 lifespan 中初始化/关闭）
_pool: aiomysql.Pool | None = None


async def init_mysql() -> None:
    """应用启动时创建 MySQL 连接池并做一次探活。"""
    global _pool
    # 已初始化则直接返回，避免重复建池
    if _pool is not None:
        return
    _pool = await aiomysql.create_pool(
        host=settings.mysql_host,
        port=settings.mysql_port,
        user=settings.mysql_user,
        password=settings.mysql_password,
        db=settings.mysql_database,
        charset="utf8mb4",
        minsize=1,
        maxsize=5,
        autocommit=True,
    )
    # 探活：执行简单查询确认库可达
    async with _pool.acquire() as conn:
        async with conn.cursor() as cur:
            await cur.execute("SELECT 1")
            await cur.fetchone()
    logger.info(
        "MySQL 已连接: %s:%s/%s",
        settings.mysql_host,
        settings.mysql_port,
        settings.mysql_database,
    )


async def close_mysql() -> None:
    """应用关闭时释放连接池。"""
    global _pool
    if _pool is not None:
        _pool.close()
        await _pool.wait_closed()
        _pool = None
        logger.info("MySQL 连接池已关闭")


def get_mysql_pool() -> aiomysql.Pool:
    """获取全局连接池；未初始化则抛错，提示检查 lifespan。"""
    if _pool is None:
        raise RuntimeError("MySQL 未初始化，请检查 lifespan 是否已调用 init_mysql()")
    return _pool


async def execute(sql: str, args: tuple[Any, ...] | list[Any] | None = None) -> int:
    """执行写语句，返回 affected rows。"""
    pool = get_mysql_pool()
    async with pool.acquire() as conn:
        async with conn.cursor() as cur:
            await cur.execute(sql, args or ())
            return cur.rowcount


async def fetch_all(sql: str, args: tuple[Any, ...] | list[Any] | None = None) -> list[dict[str, Any]]:
    """执行查询，返回字典列表。"""
    pool = get_mysql_pool()
    async with pool.acquire() as conn:
        async with conn.cursor(aiomysql.DictCursor) as cur:
            await cur.execute(sql, args or ())
            rows = await cur.fetchall()
            return list(rows or [])


async def fetch_one(sql: str, args: tuple[Any, ...] | list[Any] | None = None) -> dict[str, Any] | None:
    """执行查询，返回单行字典或 None。"""
    pool = get_mysql_pool()
    async with pool.acquire() as conn:
        async with conn.cursor(aiomysql.DictCursor) as cur:
            await cur.execute(sql, args or ())
            row = await cur.fetchone()
            return dict(row) if row else None
