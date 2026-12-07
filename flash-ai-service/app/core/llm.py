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
        max_retries=1,  # 最大重试次数
        # 关键：客服话术/预警摘要属短文本任务，必须限制输出长度。
        # 不设置时模型可能输出 1000+ reasoning tokens，导致延迟放大 20 倍以上。
        max_tokens=settings.llm_max_tokens,
    )
