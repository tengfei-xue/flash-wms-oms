from typing import Generic, TypeVar

from pydantic import BaseModel

""" 通用模型 """

T = TypeVar("T") # 类型变量


class ApiResult(BaseModel, Generic[T]):
    """API结果"""
    code: int = 200 # 状态码
    message: str = "ok" # 消息
    data: T | None = None # 数据

    @classmethod # 类方法，用于创建成功结果
    def ok(cls, data: T) -> "ApiResult[T]":
        return cls(code=200, message="ok", data=data) # 返回成功结果

    @classmethod
    def fail(cls, code: int, message: str) -> "ApiResult[None]":
        return cls(code=code, message=message, data=None) # 返回失败结果
