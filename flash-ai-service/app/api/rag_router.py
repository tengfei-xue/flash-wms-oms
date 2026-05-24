from fastapi import APIRouter
from pydantic import BaseModel, Field

from app.rag.cs_assistant import generate_cs_suggestion

"""
RAG路由，用于生成投诉建议
"""

router = APIRouter(prefix="/api/rag", tags=["rag"])


class RagSuggestRequest(BaseModel):
    order_no: str = Field(..., description="订单号")
    complaint: str = Field(..., description="用户投诉内容")


@router.post("/suggest")
async def suggest(request: RagSuggestRequest):
    result = await generate_cs_suggestion(request.order_no, request.complaint)
    return {"code": 200, "message": "ok", "data": result}
