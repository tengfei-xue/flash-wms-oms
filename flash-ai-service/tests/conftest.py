from unittest.mock import patch

import pytest


class _FakeRedis:
    """进程内内存 Redis，供单测替代真实连接。"""

    def __init__(self) -> None:
        self._store: dict[str, str] = {}

    async def ping(self) -> bool:
        return True

    async def get(self, key: str) -> str | None:
        return self._store.get(key)

    async def set(self, key: str, value: str, ex: int | None = None, nx: bool = False):
        if nx and key in self._store:
            return False
        self._store[key] = value
        return True

    async def delete(self, *keys: str) -> int:
        n = 0
        for key in keys:
            if key in self._store:
                del self._store[key]
                n += 1
        return n

    async def eval(self, script: str, numkeys: int, *keys_and_args):
        """支持预警锁安全释放 Lua：get==token 则 del。"""
        key = keys_and_args[0]
        token = keys_and_args[1]
        if self._store.get(key) == token:
            del self._store[key]
            return 1
        return 0

    async def aclose(self) -> None:
        self._store.clear()


@pytest.fixture(autouse=True)
def fake_redis():
    client = _FakeRedis()

    async def _init():
        import app.clients.redis_client as redis_module

        redis_module._redis = client

    async def _close():
        import app.clients.redis_client as redis_module

        await client.aclose()
        redis_module._redis = None

    with patch("app.clients.redis_client.init_redis", side_effect=_init), patch(
        "app.clients.redis_client.close_redis", side_effect=_close
    ), patch("main.init_redis", side_effect=_init), patch(
        "main.close_redis", side_effect=_close
    ):
        yield client


class _FakeCursor:
    """内存游标：支持 execute/fetchone/fetchall 最小子集。"""

    def __init__(self) -> None:
        self._result: list = []
        self.rowcount = 0

    async def __aenter__(self):
        return self

    async def __aexit__(self, *exc):
        return False

    async def execute(self, sql: str, args=None):
        # /health 只执行 SELECT 1
        self._result = [(1,)]

    async def fetchone(self):
        return self._result[0] if self._result else None

    async def fetchall(self):
        return self._result

    async def close(self):
        return None


class _FakeConn:
    def __init__(self) -> None:
        self._cur = _FakeCursor()

    def cursor(self):
        return self._cur

    def __await__(self):
        async def _self():
            return self

        return _self().__await__()


class _FakePool:
    def acquire(self):
        return _FakeConn()


@pytest.fixture(autouse=True)
def fake_mysql():
    """MySQL 连接池替身：避免单测依赖真实数据库导致 /health 变 DEGRADED。"""
    pool = _FakePool()

    async def _init():
        import app.clients.mysql_client as mysql_module

        mysql_module._pool = pool

    async def _close():
        import app.clients.mysql_client as mysql_module

        mysql_module._pool = None

    with patch("app.clients.mysql_client.init_mysql", side_effect=_init), patch(
        "app.clients.mysql_client.close_mysql", side_effect=_close
    ), patch("main.init_mysql", side_effect=_init), patch(
        "main.close_mysql", side_effect=_close
    ):
        yield pool
