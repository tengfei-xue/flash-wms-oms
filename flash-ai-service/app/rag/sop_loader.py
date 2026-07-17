import json
import logging
from datetime import datetime
from pathlib import Path
from typing import Any

import yaml


""" SOP 文档加载器，负责加载SOP文档 """


# 获取日志记录器，用于记录日志
logger = logging.getLogger(__name__)

# 获取SOP文档目录
SOP_DIR = Path(__file__).resolve().parents[2] / "knowledge" / "sop"


def _parse_front_matter(text: str) -> tuple[dict[str, Any], str]:
    """解析SOP文档的front matter"""
    # 如果文本不以 --- 开头，则说明没有front matter,直接返回空字典和文本
    if not text.startswith("---"):
        return {}, text.strip()
    # 如果文本以 --- 开头，则说明有front matter，则分割文本，获取front matter和body
    parts = text.split("---", 2)
    # 如果分割后的文本长度小于3，则说明没有front matter，直接返回空字典和文本
    if len(parts) < 3:
        return {}, text.strip()
    # 使用yaml库解析front matter，获取front matter和body
    meta = yaml.safe_load(parts[1]) or {}
    # 获取body
    body = parts[2].strip()
    return meta, body


def load_sop_documents() -> list[dict[str, Any]]:
    """启动时加载 knowledge/sop 下全部 Markdown SOP。"""
    documents: list[dict[str, Any]] = []
    if not SOP_DIR.exists():
        logger.warning("SOP 目录不存在: %s", SOP_DIR)
        return documents

    for path in sorted(SOP_DIR.glob("*.md")):
        raw = path.read_text(encoding="utf-8")
        meta, content = _parse_front_matter(raw)
        documents.append(
            {
                "id": meta.get("id", path.stem),
                "title": meta.get("title", path.stem),
                "tags": meta.get("tags", []),
                "scenarios": meta.get("scenarios", []),
                "content": content,
            }
        )
    logger.info("已加载 %d 篇 SOP", len(documents))
    return documents
