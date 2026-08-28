""" 基于RAG的客服建议相关API路由 """

from fastapi import APIRouter
from fastapi.responses import JSONResponse

from app.core.exceptions import DownstreamError, NotFoundError
from app.schemas.common import ApiResult
from app.schemas.rag import RagSuggestRequest
from app.services.cs_assistant_service import generate_cs_suggestion




# 创建基于RAG的客服建议相关API路由,前缀为/api/rag，标签为rag
router = APIRouter(prefix="/api/rag", tags=["rag"])


@router.post("/suggest") # 该注解表示该路由是一个POST请求，路径是/api/rag/suggest
async def suggest(request: RagSuggestRequest):
    """ 根据订单号和投诉内容，生成客服建议 """
    try:
        result = await generate_cs_suggestion(
            request.order_no,
            request.complaint,
            session_id=request.session_id,
        )
    except NotFoundError:
        return JSONResponse(
            status_code=404,
            content=ApiResult.fail(404, f"订单不存在: {request.order_no}").model_dump(),
        )
    except DownstreamError as exc:
        return JSONResponse(
            status_code=502,
            content=ApiResult.fail(502, f"OMS 不可用: {exc.message}").model_dump(),
        )
    return ApiResult.ok(result.model_dump(by_alias=True))
