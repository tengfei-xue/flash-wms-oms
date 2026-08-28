""" WebSocket API路由，负责处理客服建议相关的WebSocket请求 """

import json

from fastapi import APIRouter, WebSocket, WebSocketDisconnect

from app.core.exceptions import DownstreamError, NotFoundError
from app.schemas.common import ApiResult
from app.services.cs_assistant_service import generate_cs_suggestion




# 创建客服建议相关的WebSocket API路由,标签为websocket
router = APIRouter(tags=["websocket"])


@router.websocket("/ws/cs-assist") # 该注解表示该路由是一个WebSocket请求，路径是/ws/cs-assist
async def cs_assist_ws(websocket: WebSocket):
    """ 处理客服建议相关的WebSocket请求 """

    # 接受WebSocket连接
    await websocket.accept()
    try:
        # 这里使用while循环，保持WebSocket连接一直处于打开状态
        while True:
            # 接收客户端发送的消息
            raw = await websocket.receive_text()

            order_no = ""
            complaint = ""
            try:
                # 解析客户端发送的JSON消息
                payload = json.loads(raw)
                # 如果消息体不是JSON对象，则返回错误信息
                if not isinstance(payload, dict):
                    await websocket.send_json(
                        ApiResult.fail(400, "消息体必须是 JSON 对象").model_dump()
                    )
                    continue
                # 获取订单号和投诉内容
                order_no = payload.get("orderNo", "")
                complaint = payload.get("complaint", "")
                session_id = payload.get("sessionId")
                if not order_no or not complaint:
                    await websocket.send_json(
                        ApiResult.fail(400, "orderNo 与 complaint 不能为空").model_dump()
                    )
                    continue
                result = await generate_cs_suggestion(
                    order_no, complaint, session_id=session_id
                )
                await websocket.send_json(
                    ApiResult.ok(result.model_dump(by_alias=True)).model_dump()
                )
            except json.JSONDecodeError:
                await websocket.send_json(
                    ApiResult.fail(400, "消息必须是合法 JSON").model_dump()
                )
                continue
            except NotFoundError:
                await websocket.send_json(
                    ApiResult.fail(404, f"订单不存在: {order_no}").model_dump()
                )
            except DownstreamError as exc:
                await websocket.send_json(
                    ApiResult.fail(502, f"OMS 不可用: {exc.message}").model_dump()
                )
            except Exception as exc:
                await websocket.send_json(
                    ApiResult.fail(500, str(exc)).model_dump()
                )
    except WebSocketDisconnect:
        pass
