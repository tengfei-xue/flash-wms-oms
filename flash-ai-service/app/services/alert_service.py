import json
import logging
from datetime import datetime

from app.agent.inventory_rules import (
    build_rules_summary,
    evaluate_inventory_risks,
    overall_alert_level,
)
from app.clients.redis_client import get_redis
from app.clients.wms_client import WmsClient
from app.core.config import settings
from app.core.exceptions import LlmUnavailableError
from app.core.llm import get_llm, is_llm_configured
from app.rag.prompts import INVENTORY_ALERT_PROMPT
from app.repositories import alert_history_repo
from app.schemas.alert import AlertMeta, AlertResult, RiskItem
from app.services.alert_notify import notify_alert_webhook

logger = logging.getLogger(__name__)


async def get_latest_alert() -> AlertResult | None:
    """从 Redis 读取最新预警；无缓存时返回 None。"""
    raw = await get_redis().get(settings.alert_cache_key)
    if raw is None:
        return None
    return AlertResult.model_validate_json(raw)


async def _save_latest_alert(result: AlertResult) -> None:
    """将预警结果写入 Redis，供多节点共享读取。"""
    await get_redis().set(
        settings.alert_cache_key,
        result.model_dump_json(by_alias=True),
        ex=settings.alert_cache_ttl_seconds,
    )


async def _append_alert_history(result: AlertResult) -> None:
    """
    追加预警历史到 MySQL 表 ai_inventory_alert。
    与 Redis 最新缓存解耦：重启后 /history 仍可查。
    """
    try:
        await alert_history_repo.insert_alert_history(result)
    except Exception as exc:
        # 历史落库失败不阻断主流程（最新结果已在 Redis）
        logger.warning("预警历史落库失败（不影响 /latest）: %s", exc)


async def list_alert_history(page: int = 1, page_size: int = 10) -> dict:
    """分页查询 MySQL 预警历史。"""
    return await alert_history_repo.list_alert_history(page=page, page_size=page_size)


async def run_inventory_alert() -> AlertResult:
    """
    库存预警主流程：拉 WMS → 规则筛选 → LLM 报告 → 写入 Redis。
    WMS 失败向上抛 DownstreamError；LLM 失败降级为规则摘要。
    """
    # 初始化WMS客户端，用于获取库存统计数据
    wms_client = WmsClient() 
    # 调用WMS客户端的get_inventory_stats的api，获取库存统计数据
    stats = await wms_client.get_inventory_stats()
    # 根据库存统计数据，计算断货风险SKU列表
    risk_items = evaluate_inventory_risks(stats)
    # 根据断货风险SKU列表，计算整体预警等级
    level = overall_alert_level(risk_items)
    # 获取LLM模型
    llm_model = settings.openai_model if is_llm_configured() else None

    data_source = "WMS" # 数据来源
    generation_source = "rules" # 生成来源,这里默认使用规则生成预警报告，如果LLM配置了，则使用LLM生成预警报告
    
    # 构建规则摘要
    summary = build_rules_summary(risk_items)
    if risk_items and is_llm_configured():
        try:
            llm = get_llm()
            # 构建LLM提示词
            prompt = INVENTORY_ALERT_PROMPT.format(
                risk_items_json=json.dumps(risk_items, ensure_ascii=False)
            )
            # 调用LLM模型，生成预警报告
            response = await llm.ainvoke(prompt)
            # 获取预警报告内容
            content = response.content if hasattr(response, "content") else str(response)
            # 如果llm生成的预警报告内容不为空，则更新预警报告内容
            if content.strip():
                summary = content.strip()
                generation_source = "llm" # 更新生成来源为LLM
        except LlmUnavailableError:
            generation_source = "rules"
        except Exception as exc:
            logger.warning("LLM 预警报告生成失败，降级为规则摘要: %s", exc)
            generation_source = "rules"

    result = AlertResult(
        generated_at=datetime.now().strftime("%Y-%m-%d %H:%M:%S"),
        level=level,
        summary=summary,
        items=[RiskItem.model_validate(item) for item in risk_items],
        meta=AlertMeta(
            data_source=data_source,
            generation_source=generation_source,
            llm_model=llm_model,
            rule_threshold_days=settings.alert_risk_threshold_days,
            prompt_version=settings.alert_prompt_version,
        ),
    )
    # 最新结果写 Redis（多节点共享）
    await _save_latest_alert(result)
    # 历史落 MySQL（可复盘）
    await _append_alert_history(result)
    # 按等级推送 Webhook（未配置则跳过）
    await notify_alert_webhook(result)
    return result
