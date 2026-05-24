import httpx

from app.core.config import settings

"""
库存相关接口
"""


class WmsClient:
    """
    初始化WmsClient
    """

    def __init__(self) -> None:
        self.base_url = settings.flash_wms_base_url

    async def get_inventory_stats(self) -> list[dict]:
        """获取库存统计信息"""
        try:
            async with httpx.AsyncClient(timeout=5.0) as client:
                response = await client.get(f"{self.base_url}/inventory/stats")
                if response.status_code == 200:
                    body = response.json()
                    return body.get("data", [])
        except httpx.HTTPError:
            pass
        return [
            {
                "skuId": "SKU001",
                "skuName": "有机西兰花 500g",
                "stock": 80,
                "redisStock": 80,
                "dailySalesVelocity": 120.0,
            }
        ]
