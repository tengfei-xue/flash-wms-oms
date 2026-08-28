from typing import Any

from app.clients.base import BaseClient
from app.core.config import settings

"""订单服务客户端"""

class OmsClient(BaseClient):
    def __init__(self) -> None:
        super().__init__(settings.flash_oms_base_url, "oms")

    async def get_order(self, order_no: str) -> dict[str, Any]:
        body = await self._get(f"/orders/{order_no}")
        data = body.get("data")
        if not isinstance(data, dict):
            raise ValueError("订单详情响应格式异常")
        return data

    async def get_status_logs(self, order_no: str) -> list[dict[str, Any]]:
        body = await self._get(f"/orders/{order_no}/status-logs")
        data = body.get("data")
        if not isinstance(data, list):
            return []
        return data

    async def page_orders(
        self,
        *,
        page_num: int = 1,
        page_size: int = 50,
        status: str | None = None,
        warehouse_id: int | None = None,
    ) -> dict[str, Any]:
        from urllib.parse import urlencode

        params: dict[str, str] = {
            "pageNum": str(page_num),
            "pageSize": str(page_size),
        }
        if status:
            params["status"] = status
        if warehouse_id is not None:
            params["warehouseId"] = str(warehouse_id)
        body = await self._get(f"/orders?{urlencode(params)}")
        data = body.get("data")
        return data if isinstance(data, dict) else {"records": [], "total": 0}
