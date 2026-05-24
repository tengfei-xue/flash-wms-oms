import httpx

from app.core.config import settings

"""
订单相关接口
"""


class OmsClient:
    """
    初始化OmsClient
    """

    def __init__(self) -> None:
        self.base_url = settings.flash_oms_base_url


    async def get_order(self, order_no: str) -> dict | None:
        """根据订单号获取订单信息"""
        try:
            async with httpx.AsyncClient(timeout=5.0) as client:
                response = await client.get(f"{self.base_url}/orders/{order_no}")
                if response.status_code == 200:
                    body = response.json()
                    return body.get("data")
        except httpx.HTTPError:
            pass
        return None

    async def list_delayed_orders_mock(self) -> list[dict]:
        """模拟获取延迟订单列表"""
        return [
            {
                "orderNo": "ORDMOCK001",
                "status": "DELIVERING",
                "delayReason": "天气原因导致配送延迟",
                "delayHours": 6,
            }
        ]
