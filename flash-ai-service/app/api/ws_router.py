import json

from fastapi import APIRouter, WebSocket, WebSocketDisconnect

from app.rag.cs_assistant import generate_cs_suggestion

"""
投诉建议路由，用于生成投诉建议
"""

router = APIRouter(tags=["websocket"])


@router.websocket("/ws/cs-assist")
async def cs_assist_ws(websocket: WebSocket):
    await websocket.accept()
    try:
        while True:
            raw = await websocket.receive_text()
            payload = json.loads(raw)
            order_no = payload.get("orderNo", "")
            complaint = payload.get("complaint", "")
            result = await generate_cs_suggestion(order_no, complaint)
            await websocket.send_json({"code": 200, "message": "ok", "data": result})
    except WebSocketDisconnect:
        pass
