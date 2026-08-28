"""
客服建议日志仓储：写入 MySQL 表 ai_cs_suggestion_log。
供审计/回放；写入失败由调用方吞掉，不阻断主流程。
"""

from __future__ import annotations

import logging

from app.clients import mysql_client

# 模块日志
logger = logging.getLogger(__name__)


async def insert_cs_suggestion_log(
    order_no: str,
    complaint: str,
    suggestion: str,
    referenced_sops: list[str] | None,
    source: str,
) -> None:
    """
    将一次客服建议写入 ai_cs_suggestion_log。
    referenced_sops 以逗号拼接存入 VARCHAR；create_time 由库默认值填充。
    """
    # SOP 标题列表压成逗号串，适配表字段长度
    sops_text = ",".join(referenced_sops or [])
    sql = """
        INSERT INTO ai_cs_suggestion_log
            (order_no, complaint, suggestion, referenced_sops, source)
        VALUES
            (%s, %s, %s, %s, %s)
    """
    await mysql_client.execute(
        sql,
        (
            order_no,
            complaint[:512] if complaint else "",
            suggestion or "",
            sops_text[:512] if sops_text else None,
            source or "rules",
        ),
    )
    logger.info("客服建议已落库 order_no=%s source=%s", order_no, source)
