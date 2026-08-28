from langchain_openai import ChatOpenAI

from app.core.config import settings
from app.core.exceptions import LlmUnavailableError
""" LLM 相关api """

def is_llm_configured() -> bool:
    """检查LLM是否配置"""
    return bool(settings.openai_api_key.strip())


def get_llm() -> ChatOpenAI:
    """获取LLM实例"""
    if not is_llm_configured():
        raise LlmUnavailableError()
    return ChatOpenAI(
        api_key=settings.openai_api_key,
        base_url=settings.openai_api_base,
        model=settings.openai_model,
        temperature=0.3,
        timeout=settings.llm_timeout_seconds,
        max_retries=1, # 最大重试次数
    )
