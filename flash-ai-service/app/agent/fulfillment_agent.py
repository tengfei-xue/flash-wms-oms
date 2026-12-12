"""
履约异常自愈 Agent：检测 → LLM 决策 → 分级授权 → 执行 → 回查校验 → 审计。

设计要点：
  1. **意图与执行分离**：LLM 只输出结构化处置意图（plan_action），
     由执行层做状态机校验、幂等控制、结果回查，模型不直接决定"执行几次"。
  2. **分级授权**：L1 自动执行、L2 策略校验后执行、L3 仅建议转人工。
  3. **熔断**：最大步数、单任务超时、单批次处置上限，防止死循环与雪崩。
  4. **降级**：LLM 不可用时退回规则决策（预占超时→释放预占），保证可用性。
"""

from __future__ import annotations

import asyncio
import json
import logging
import re
import time
from dataclasses import dataclass, field
from typing import Any

from app.agent import business_tools
from app.agent.fulfillment_cards import (
    ACTION_RISK,
    CANDIDATE_ACTIONS,
    Card,
    CardType,
    PlanAction,
    RiskLevel,
    build_prompt_payload,
    detect_card,
)
from app.core.config import settings
from app.core.llm import get_llm, is_llm_configured
from app.repositories import agent_action_repo as repo

logger = logging.getLogger(__name__)

# ---------------------------------------------------------------- 熔断常量
MAX_STEPS = 3             # LLM 决策最多重试步数
TASK_TIMEOUT_SECONDS = 180  # 单任务硬超时（旧口径，保留兼容）
MAX_TASK_TIMEOUT_SECONDS = 3600  # 绝对上限，防止真死循环
MAX_ACTIONS_PER_RUN = 2000  # 单批次最多处置数（实测 1000 单约 450s）
EXECUTE_CONCURRENCY = 8     # 并发处置度，避免对下游造成瞬时压力
# 单次 LLM 决策的卡点数上限。实测超过 ~10 个时模型输出 JSON 易被截断或错乱；
# 且推理型模型的 reasoning_tokens 随卡点数线性增长，单批 8 个时 reasoning 可达 4800+。
# 收敛到 5 个一批，配合 llm_max_tokens=6000，解析稳定。
DECISION_BATCH_SIZE = 5
# 批量决策的并发上限，避免同时打满 LLM 配额
DECISION_CONCURRENCY = 3

PLAN_PROMPT = """你是履约异常处置 Agent。根据卡点列表，为每个订单选择最合适的处置动作。

可用动作说明：
- RELEASE_RESERVE：释放库存预占。适用于订单停待支付超时、库存被长期锁定的场景。可逆、幂等。
- RETRY_DELIVER：重试配送。适用于配送异常态、履约中间态卡滞。
- CANCEL_ORDER：取消订单。不可逆，需人工确认，仅在明确无法履约时选择。
- NO_ACTION：无需处置。适用于证据不足、状态可能自行恢复的情况。

决策原则：
1. 优先选择可逆、低风险动作，能自愈就不要人工介入
2. 订单仍在正常履约时限内的不要贸然处置
3. 库存锁定且订单已超支付窗口的，应释放预占以恢复可售库存
4. 不确定时选择 NO_ACTION，把问题留给人工，不要瞎猜

严格按以下 JSON 格式输出，不要输出任何推理过程或额外文字：
{{"decisions":[{{"orderNo":"订单号","action":"动作名","riskLevel":"L1_AUTO|L2_CONFIRM|L3_MANUAL","reason":"决策理由，50字内"}}]}}

卡点列表：
{cards_json}"""


@dataclass
class AgentRunResult:
    """一次 Agent 运行的汇总"""

    trace_id: str
    detected: int = 0
    llm_steps: int = 0
    decisions: int = 0
    executed: int = 0
    success: int = 0
    failed: int = 0
    skipped: int = 0
    manual_required: int = 0
    released_qty: int = 0
    elapsed_ms: int = 0
    llm_used: bool = False
    fallback_used: bool = False
    actions: list[dict[str, Any]] = field(default_factory=list)

    def to_dict(self) -> dict[str, Any]:
        return {
            "traceId": self.trace_id,
            "detected": self.detected,
            "llmSteps": self.llm_steps,
            "decisions": self.decisions,
            "executed": self.executed,
            "success": self.success,
            "failed": self.failed,
            "skipped": self.skipped,
            "manualRequired": self.manual_required,
            "releasedQty": self.released_qty,
            "elapsedMs": self.elapsed_ms,
            "llmUsed": self.llm_used,
            "fallbackUsed": self.fallback_used,
            "actions": self.actions,
        }


# ---------------------------------------------------------------- 卡点采集
async def collect_cards(limit: int = MAX_ACTIONS_PER_RUN) -> list[Card]:
    """
    从业务库采集候选订单并判定卡点。

    说明：订单的 createTime 未通过 OMS 接口暴露（列表/详情均为瘦响应），
    而"订单存活时长"是卡点判定的核心依据，故本层直连业务库只读查询。
    """
    from app.agent.order_reader import fetch_candidate_orders

    cards: list[Card] = []
    try:
        orders = await fetch_candidate_orders(limit=limit)
    except Exception as exc:
        logger.warning("采集候选订单失败: %s", exc)
        return cards

    for order in orders:
        card = detect_card(order, order)
        if card is not None:
            cards.append(card)
        if len(cards) >= limit:
            break
    return cards


# ---------------------------------------------------------------- LLM 决策
def _parse_decisions(content: str) -> dict[str, dict[str, Any]]:
    """
    解析 LLM 输出的决策 JSON。

    容错顺序：
      1) 完整 JSON 解析
      2) 代码块包裹剥离后再试
      3) 截断修复：逐个补齐未闭合的 { / "，尽力抢救已完整输出的决策项
    """
    if not content:
        return {}

    text = content.strip()
    fence = re.search(r"```(?:json)?\s*([\s\S]*?)```", text)
    if fence:
        text = fence.group(1).strip()

    start = text.find("{")
    if start < 0:
        return {}
    candidate = text[start:]

    # --- 先试完整解析 ---
    end = candidate.rfind("}")
    if end > 0:
        try:
            data = json.loads(candidate[:end + 1])
            out = _extract_decisions(data)
            if out:
                return out
        except json.JSONDecodeError:
            pass

    # --- 截断修复：从后往前逐个尝试截断点，补齐括号 ---
    # 找出所有 "}" 位置，倒序尝试，找到第一个能解析的前缀
    for pos in range(len(candidate) - 1, 0, -1):
        if candidate[pos] != "}":
            continue
        frag = candidate[:pos + 1]
        # 补齐未闭合的 decisions 数组与根对象
        repaired = frag
        if not repaired.rstrip().endswith("]}"):
            repaired = repaired + "]}"
        try:
            data = json.loads(repaired)
        except json.JSONDecodeError:
            continue
        out = _extract_decisions(data)
        if out:
            logger.info("LLM 输出被截断，已抢救出 %s 条决策", len(out))
            return out

    return {}


def _extract_decisions(data: Any) -> dict[str, dict[str, Any]]:
    """从解析后的对象里提取 orderNo → decision 映射"""
    if not isinstance(data, dict):
        return {}
    out: dict[str, dict[str, Any]] = {}
    for d in data.get("decisions") or []:
        if isinstance(d, dict) and d.get("orderNo"):
            out[str(d["orderNo"])] = d
    return out


async def decide_by_llm(cards: list[Card], result: AgentRunResult) -> dict[str, dict[str, Any]]:
    """
    让 LLM 做处置决策，分批执行 + 最大步数熔断。

    分批原因：实测单次喂入 30 个卡点时，模型输出 JSON 被截断或格式错乱，
    导致整批解析失败并降级。拆成 8 个一批后解析稳定。
    """
    if not cards or not is_llm_configured():
        return {}

    llm = get_llm()
    sem = asyncio.Semaphore(DECISION_CONCURRENCY)
    merged: dict[str, dict[str, Any]] = {}
    any_llm_success = False

    async def decide_batch(batch: list[Card]) -> dict[str, dict[str, Any]]:
        nonlocal any_llm_success
        payload = build_prompt_payload(batch)
        prompt = PLAN_PROMPT.format(cards_json=json.dumps(payload, ensure_ascii=False))
        async with sem:
            for step in range(1, MAX_STEPS + 1):
                result.llm_steps = max(result.llm_steps, step)
                try:
                    resp = await asyncio.wait_for(llm.ainvoke(prompt), timeout=settings.llm_timeout_seconds)
                    content = resp.content if hasattr(resp, "content") else str(resp)
                    decisions = _parse_decisions(content)
                    if decisions:
                        any_llm_success = True
                        return decisions
                    logger.warning("LLM 决策解析为空（批次 %s 个），第 %s/%s 步",
                                   len(batch), step, MAX_STEPS)
                except asyncio.TimeoutError:
                    logger.warning("LLM 决策超时（批次 %s 个），第 %s/%s 步", len(batch), step, MAX_STEPS)
                except Exception as exc:
                    logger.warning("LLM 决策失败（批次 %s 个），第 %s/%s 步: %s",
                                   len(batch), step, MAX_STEPS, exc)
                    break
        return {}

    batches = [cards[i:i + DECISION_BATCH_SIZE] for i in range(0, len(cards), DECISION_BATCH_SIZE)]
    batch_results = await asyncio.gather(*[decide_batch(b) for b in batches])
    for d in batch_results:
        merged.update(d)

    result.llm_used = any_llm_success
    return merged


def decide_by_rules(cards: list[Card], result: AgentRunResult) -> dict[str, dict[str, Any]]:
    """
    规则降级决策：LLM 不可用时的兜底。
    保守策略——只做可逆动作，其余转人工。
    """
    result.fallback_used = True
    out: dict[str, dict[str, Any]] = {}
    for c in cards:
        if c.card_type == CardType.RESERVE_EXPIRED:
            out[c.order_no] = {
                "orderNo": c.order_no,
                "action": PlanAction.RELEASE_RESERVE.value,
                "riskLevel": RiskLevel.L1_AUTO.value,
                "reason": f"规则降级：待支付超时 {c.age_minutes} 分钟且锁定 {c.reserve_qty} 件，释放预占",
            }
        else:
            out[c.order_no] = {
                "orderNo": c.order_no,
                "action": PlanAction.NO_ACTION.value,
                "riskLevel": RiskLevel.L3_MANUAL.value,
                "reason": f"规则降级：{c.card_type.value} 需人工研判",
            }
    return out


# ---------------------------------------------------------------- 执行层
async def execute_one(card: Card, decision: dict[str, Any], trace_id: str) -> dict[str, Any]:
    """
    执行单个处置动作：审计落库 → 分级授权 → 执行 → 回查 → 更新终态。
    """
    action_name = str(decision.get("action") or PlanAction.NO_ACTION.value).upper()
    llm_reason = str(decision.get("reason") or "")[:512]
    risk_name = str(decision.get("riskLevel") or "").upper()

    # 风险等级以代码侧映射为准，不信任模型自报（防止模型把高危动作标成低危）
    try:
        action_enum = PlanAction(action_name)
    except ValueError:
        action_enum = PlanAction.NO_ACTION
    risk = ACTION_RISK.get(action_enum, RiskLevel.L3_MANUAL)
    # 若模型标了更保守的等级，采纳更保守的
    try:
        model_risk = RiskLevel(risk_name)
        if _risk_rank(model_risk) > _risk_rank(risk):
            risk = model_risk
    except ValueError:
        pass

    action_id = repo.new_action_id()
    before = {
        "orderStatus": card.order_status,
        "reserveQty": card.reserve_qty,
        "skuCodes": card.sku_codes,
    }

    await repo.insert_action(
        action_id=action_id,
        trace_id=trace_id,
        order_no=card.order_no,
        card_type=card.card_type.value,
        plan_action=action_enum.value,
        risk_level=risk.value,
        warehouse_id=card.warehouse_id,
        sku_code=card.sku_codes[0] if card.sku_codes else None,
        status="PLANNED",
        before_state=before,
        reason=llm_reason,
    )

    # ---- 分级授权 ----
    if action_enum == PlanAction.NO_ACTION:
        await repo.finish_action(action_id, status="SKIPPED", ok=True, detail="模型判定无需处置")
        return {"orderNo": card.order_no, "action": "NO_ACTION", "status": "SKIPPED",
                "reason": llm_reason}

    if risk == RiskLevel.L3_MANUAL:
        # 高风险动作只落建议，不执行
        await repo.finish_action(action_id, status="SKIPPED", ok=True,
                                 detail=f"L3 需人工确认：{action_enum.value}")
        return {"orderNo": card.order_no, "action": action_enum.value, "status": "MANUAL",
                "reason": llm_reason}

    # ---- 执行 ----
    started = time.perf_counter()
    try:
        tool_result = await asyncio.wait_for(
            business_tools.execute_action(action_enum.value, card.order_no, llm_reason),
            timeout=60,
        )
    except asyncio.TimeoutError:
        elapsed = int((time.perf_counter() - started) * 1000)
        await repo.finish_action(action_id, status="FAILED", ok=False,
                                 detail="执行超时（>60s）", elapsed_ms=elapsed)
        return {"orderNo": card.order_no, "action": action_enum.value,
                "status": "FAILED", "reason": "执行超时"}

    elapsed = int((time.perf_counter() - started) * 1000)
    after = {"ok": tool_result.ok, "detail": tool_result.detail, **(tool_result.data or {})}

    if tool_result.ok:
        await repo.finish_action(action_id, status="SUCCESS", ok=True,
                                 detail=tool_result.detail, after_state=after, elapsed_ms=elapsed)
        return {"orderNo": card.order_no, "action": action_enum.value, "status": "SUCCESS",
                "reason": llm_reason, "detail": tool_result.detail,
                "releasedQty": card.reserve_qty if action_enum == PlanAction.RELEASE_RESERVE else 0}

    await repo.finish_action(action_id, status="FAILED", ok=False,
                             detail=tool_result.detail, after_state=after, elapsed_ms=elapsed)
    return {"orderNo": card.order_no, "action": action_enum.value, "status": "FAILED",
            "reason": llm_reason, "detail": tool_result.detail}


def _risk_rank(level: RiskLevel) -> int:
    return {RiskLevel.L1_AUTO: 1, RiskLevel.L2_CONFIRM: 2, RiskLevel.L3_MANUAL: 3}.get(level, 3)


# ---------------------------------------------------------------- 主入口
async def run_agent(limit: int = MAX_ACTIONS_PER_RUN, dry_run: bool = False) -> AgentRunResult:
    """
    跑一次履约异常自愈 Agent。

    Args:
        limit: 单次最多处置订单数
        dry_run: 只做检测与决策，不执行写操作（用于评测与演练）
    """
    trace_id = repo.new_trace_id()
    result = AgentRunResult(trace_id=trace_id)
    started = time.perf_counter()

    try:
        # 步骤一：检测卡点
        cards = await asyncio.wait_for(collect_cards(limit), timeout=60)
        result.detected = len(cards)
        if not cards:
            result.elapsed_ms = int((time.perf_counter() - started) * 1000)
            return result

        # 步骤二：LLM 决策（分批），失败或未覆盖的卡点用规则降级补齐
        decisions = await decide_by_llm(cards, result)
        missing = [c for c in cards if c.order_no not in decisions]
        if missing:
            # 只对未被 LLM 覆盖的卡点做规则降级，不覆盖 LLM 的有效决策
            fallback = decide_by_rules(missing, result)
            decisions.update(fallback)
            logger.info("LLM 覆盖 %s 个，规则降级补齐 %s 个", len(cards) - len(missing), len(missing))
        result.decisions = len(decisions)

        if dry_run:
            result.actions = [
                {"orderNo": k, "action": v.get("action"), "status": "DRY_RUN",
                 "reason": v.get("reason")}
                for k, v in decisions.items()
            ]
            result.elapsed_ms = int((time.perf_counter() - started) * 1000)
            return result

        # 步骤三：逐个执行（串行，避免对同一仓库造成瞬时压力）
        #
        # 超时口径修正：原实现用固定的 TASK_TIMEOUT_SECONDS=180s 硬超时，
        # 但单均执行约 450ms，处理 1000 单需要 450s+，导致循环在早期就熔断、
        # executed 恒为 0。现改为「按已处理数量动态预算」：
        #   预算 = 单均耗时预估 * 剩余数量 + 固定余量
        # 同时保留绝对上限，防止真死循环。
        per_order_budget = 1.5      # 单均耗时预估（秒），留足余量
        tail_budget = 60.0          # 收尾余量
        deadline = started + min(
            MAX_TASK_TIMEOUT_SECONDS,
            per_order_budget * len(cards) + tail_budget,
        )

        # 并发执行：每单约 5 次 HTTP 往返，串行在千单量级下会被时间预算卡住。
        # 并发度保守设为 8，避免对 WMS 造成瞬时压力；
        # 同一 SKU 的释放由 WMS 侧 SKU 锁串行保障，并发不会破坏正确性。
        sem = asyncio.Semaphore(EXECUTE_CONCURRENCY)
        done_counter = {"n": 0}

        async def _run(card: Card, decision: dict[str, Any]) -> dict[str, Any] | None:
            nonlocal done_counter
            if time.perf_counter() > deadline:
                return None
            async with sem:
                if time.perf_counter() > deadline:
                    return None
                rec = await execute_one(card, decision, trace_id)
                done_counter["n"] += 1
                return rec

        pairs = [(c, decisions[c.order_no]) for c in cards if c.order_no in decisions]
        result.skipped = len(cards) - len(pairs)

        exec_results = await asyncio.gather(
            *[_run(c, d) for c, d in pairs], return_exceptions=True
        )

        for card, rec in zip([p[0] for p in pairs], exec_results):
            if rec is None or isinstance(rec, BaseException):
                if isinstance(rec, BaseException):
                    logger.warning("执行异常 orderNo=%s: %s", card.order_no, rec)
                    result.failed += 1
                else:
                    result.skipped += 1
                continue
            result.executed += 1
            result.actions.append(rec)
            st = rec.get("status")
            if st == "SUCCESS":
                result.success += 1
                result.released_qty += int(rec.get("releasedQty") or 0)
            elif st == "FAILED":
                result.failed += 1
            elif st == "MANUAL":
                result.manual_required += 1
            else:
                result.skipped += 1

        result.elapsed_ms = int((time.perf_counter() - started) * 1000)
        return result

    except asyncio.TimeoutError:
        logger.warning("Agent 任务整体超时")
    except Exception as exc:
        logger.exception("Agent 运行异常: %s", exc)
    finally:
        result.elapsed_ms = int((time.perf_counter() - started) * 1000)

    return result
