"""仅在专用本机集成环境运行；测试会实际释放指定订单。"""

import os
from unittest.mock import patch
from urllib.parse import urlparse

import pytest

from app.agent import action_executor, business_tools
from app.clients import base, mysql_client
from app.core.config import settings


@pytest.fixture
def fake_mysql():
    return None


@pytest.mark.asyncio
@pytest.mark.skipif(os.getenv("RUN_RELEASE_INTEGRATION") != "1", reason="需要隔离的 OMS/WMS/MySQL")
async def test_release_disconnect_then_retry_preserves_unlock_flow():
    order_no = os.environ["RELEASE_TEST_ORDER"]
    local = {"localhost", "127.0.0.1", "::1"}
    if not order_no.startswith("TEST-") or not settings.mysql_database.endswith("_test"):
        pytest.fail("仅可使用 TEST- 订单及 _test 数据库")
    if settings.mysql_host not in local or any(urlparse(url).hostname not in local for url in (
        settings.flash_wms_base_url, settings.flash_oms_base_url, settings.flash_auth_base_url,
    )):
        pytest.fail("仅允许本机隔离服务")

    async def fetch(sql):
        async with mysql_client.get_mysql_pool().acquire() as conn:
            async with conn.cursor() as cur:
                await cur.execute(sql, (order_no,))
                return list(await cur.fetchall())

    flows = """SELECT warehouse_id,sku_code,COUNT(*),SUM(change_available),SUM(change_locked)
               FROM wms_inventory_flow WHERE biz_no=%s AND biz_type='UNLOCK'
               GROUP BY warehouse_id,sku_code ORDER BY warehouse_id,sku_code"""
    await mysql_client.init_mysql()
    try:
        await base.init_http_client()
        expected = await fetch("""SELECT warehouse_id,sku_code,COUNT(*),SUM(reserve_qty),-SUM(reserve_qty)
                                  FROM wms_inventory_reserve WHERE order_no=%s AND reserve_status='LOCKED'
                                  GROUP BY warehouse_id,sku_code ORDER BY warehouse_id,sku_code""")
        assert expected and not await fetch(flows)
        query = business_tools.tool_query_reserve
        calls = 0

        async def disconnect_once(number):
            nonlocal calls
            calls += 1
            if calls == 2:
                raise ConnectionError("模拟写后回查断线")
            return await query(number)

        with patch.object(business_tools, "tool_query_reserve", side_effect=disconnect_once):
            first = await action_executor.execute("RELEASE_RESERVE", order_no)
            assert calls == 2 and first["status"] == "UNKNOWN"
            assert await fetch(flows) == expected
            retry = await action_executor.execute("RELEASE_RESERVE", order_no)
            assert retry["status"] == "SKIPPED" and retry["releasedQty"] == 0
            assert await fetch(flows) == expected
    finally:
        await base.close_http_client()
        await mysql_client.close_mysql()
