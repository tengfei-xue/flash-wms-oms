"""
预警历史仓储：读写 MySQL 表 ai_inventory_alert。
与 Redis「最新一条缓存」解耦——历史只落库，最新结果仍走 Redis。
"""

from __future__ import annotations

import json
import logging
import uuid
from datetime import datetime
from typing import Any

from app.clients import mysql_client
from app.schemas.alert import AlertResult

# 模块日志
logger = logging.getLogger(__name__)


def _new_alert_no() -> str:
    """生成预警编号，保证库内唯一。"""
    # 格式：ALT + 时间戳 + 短 UUID，便于排查
    return f"ALT{datetime.now().strftime('%Y%m%d%H%M%S')}{uuid.uuid4().hex[:8]}"


async def insert_alert_history(result: AlertResult) -> str:
    """
    将一次预警结果写入 ai_inventory_alert。
    返回生成的 alert_no。
    """
    alert_no = _new_alert_no()
    # 完整载荷
    payload = result.model_dump(by_alias=True)
    # 风险项列表
    items_json = json.dumps(
        [item.model_dump(by_alias=True) for item in result.items],
        ensure_ascii=False,
    )
    # 元数据
    meta_json = json.dumps(result.meta.model_dump(by_alias=True), ensure_ascii=False)
    # 完整载荷 JSON
    payload_json = json.dumps(payload, ensure_ascii=False)

    sql = """
        INSERT INTO ai_inventory_alert
            (alert_no, alert_level, summary, risk_items_json, meta_json, payload_json, generated_at)
        VALUES
            (%s, %s, %s, CAST(%s AS JSON), CAST(%s AS JSON), CAST(%s AS JSON), %s)
    """
    await mysql_client.execute(
        sql,
        (
            alert_no,
            result.level,
            result.summary,
            items_json,
            meta_json,
            payload_json,
            result.generated_at,
        ),
    )
    logger.info("预警历史已落库 alert_no=%s level=%s", alert_no, result.level)
    return alert_no


async def list_alert_history(page: int = 1, page_size: int = 10) -> dict[str, Any]:
    """
    分页查询预警历史（按 generated_at 倒序）。
    优先返回 payload_json；旧数据无 payload 时用字段拼装。
    """
    # 页码与页大小边界保护
    page = max(1, page)
    page_size = min(max(1, page_size), 50)
    offset = (page - 1) * page_size

    # 总数
    count_row = await mysql_client.fetch_one(
        "SELECT COUNT(1) AS cnt FROM ai_inventory_alert"
    )
    total = int(count_row["cnt"]) if count_row else 0

    # 分页数据
    rows = await mysql_client.fetch_all(
        """
        SELECT alert_no, alert_level, summary, risk_items_json, meta_json,
               payload_json, generated_at, create_time
        FROM ai_inventory_alert
        ORDER BY generated_at DESC, id DESC
        LIMIT %s OFFSET %s
        """,
        (page_size, offset),
    )

    items: list[dict[str, Any]] = []
    for row in rows:
        # 新数据：直接反序列化完整载荷
        payload_raw = row.get("payload_json")
        if payload_raw:
            if isinstance(payload_raw, (bytes, bytearray)):
                payload_raw = payload_raw.decode("utf-8")
            if isinstance(payload_raw, str):
                items.append(json.loads(payload_raw))
            elif isinstance(payload_raw, dict):
                items.append(payload_raw)
            continue

        # 兼容旧行：手工拼装
        risk_raw = row.get("risk_items_json") or "[]"
        if isinstance(risk_raw, (bytes, bytearray)):
            risk_raw = risk_raw.decode("utf-8")
        risk_items = json.loads(risk_raw) if isinstance(risk_raw, str) else (risk_raw or [])
        meta_raw = row.get("meta_json")
        meta = {}
        if meta_raw:
            if isinstance(meta_raw, (bytes, bytearray)):
                meta_raw = meta_raw.decode("utf-8")
            meta = json.loads(meta_raw) if isinstance(meta_raw, str) else meta_raw
        generated = row.get("generated_at")
        items.append(
            {
                "alertNo": row.get("alert_no"),
                "generatedAt": generated.strftime("%Y-%m-%d %H:%M:%S")
                if hasattr(generated, "strftime")
                else str(generated),
                "level": row.get("alert_level"),
                "summary": row.get("summary"),
                "items": risk_items,
                "meta": meta,
            }
        )

    return {
        "page": page,
        "pageSize": page_size,
        "total": total,
        "items": items,
    }
