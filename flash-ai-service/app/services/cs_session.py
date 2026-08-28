"""客服会话服务"""
import json
import logging

from app.clients.redis_client import get_redis
from app.core.config import settings

logger = logging.getLogger(__name__)


def _session_key(session_id: str) -> str:
    """生成会话键"""
    return f"flash:ai:cs:session:{session_id}"


async def append_turn(session_id: str, role: str, content: str) -> list[dict]:
    """追加一轮对话并返回压缩后的最近历史。"""

    # 获取 Redis 客户端
    redis = get_redis()
    # 生成会话键
    key = _session_key(session_id)
    # 创建一轮对话
    turn = json.dumps({"role": role, "content": content}, ensure_ascii=False)
    # 追加一轮对话
    await redis.rpush(key, turn)
    # 修剪会话历史
    await redis.ltrim(key, -settings.cs_session_max_turns, -1)
    # 设置会话过期时间
    await redis.expire(key, settings.cs_session_ttl_seconds)
    # 获取会话历史
    rows = await redis.lrange(key, 0, -1)
    # 将会话历史转换为列表
    return [json.loads(r) for r in rows]


async def get_history(session_id: str) -> list[dict]:
    rows = await get_redis().lrange(_session_key(session_id), 0, -1)
    return [json.loads(r) for r in rows]


def compress_history(history: list[dict], max_chars: int = 800) -> str:
    """压缩会话历史"""
    if not history:
        return ""
    lines = [f"{h.get('role', 'user')}: {h.get('content', '')}" for h in history]
    text = "\n".join(lines)
    if len(text) > max_chars:
        return text[-max_chars:]
    return text
