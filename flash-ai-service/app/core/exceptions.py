class DownstreamError(Exception):
    """下游 OMS/WMS 调用失败。"""

    def __init__(self, service: str, message: str):
        self.service = service
        self.message = message
        super().__init__(message)


class NotFoundError(Exception):
    """业务资源不存在（如订单号无效）。"""


class LlmUnavailableError(Exception):
    """LLM 未配置或调用失败。"""
