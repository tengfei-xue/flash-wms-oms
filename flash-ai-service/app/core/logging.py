import logging
import sys

from app.core.config import settings

""" 配置日志 """

def setup_logging() -> None:
    logging.basicConfig(
        level=getattr(logging, settings.log_level.upper(), logging.INFO), # 日志级别
        format="%(asctime)s [%(levelname)s] %(name)s - %(message)s", # 日志格式
        handlers=[logging.StreamHandler(sys.stdout)], # 日志处理
    )
