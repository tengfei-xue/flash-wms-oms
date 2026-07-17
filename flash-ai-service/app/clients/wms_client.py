from typing import Any

from app.clients.base import BaseClient
from app.core.config import settings
from app.core.exceptions import DownstreamError

"""库存服务客户端"""


class WmsClient(BaseClient):
    def __init__(self) -> None:
        super().__init__(settings.flash_wms_base_url, "wms")

    async def get_inventory_stats(self) -> list[dict[str, Any]]:
        body = await self._get("/inventory/stats")
        data = body.get("data")
        if not isinstance(data, list):
            raise DownstreamError(self.service_name, "stats 响应 data 非列表")
        return data
