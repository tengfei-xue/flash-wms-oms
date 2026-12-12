"""
基于 LangGraph 的履约异常处置 Agent（ReAct 循环）。

与旧实现（fulfillment_agent.py 手写 asyncio 循环）的区别：
  - 旧：批量拼 prompt → 一次出 JSON → 手写 if/else 执行。
    本质是「单次结构化抽取」，模型没有真正的工具调用自主权。
  - 新：用 LangGraph StateGraph 编排 reason/act 循环，
    模型通过 Function Calling 自主决定调哪个工具、传什么参数、
    看到工具结果后是否继续。这才是完整的 ReAct 范式。

图结构：
    START → plan → (should_act?) ─┬→ act → observe → plan (循环)
                                   └→ summarize → END

安全约束（不因引入框架而放松）：
  - 写工具仅在授权级别允许时挂载给模型
  - 最大循环步数熔断
  - 每个写动作仍走 business_tools 的三层保障
"""

from __future__ import annotations

import json
import logging
import time
import uuid
from typing import Annotated, Any, TypedDict

from langchain_core.messages import (
    AIMessage,
    BaseMessage,
    HumanMessage,
    SystemMessage,
    ToolMessage,
)
from langgraph.graph import END, StateGraph

from app.agent import business_tools
from app.agent.agent_tools import READONLY_TOOLS, ALL_TOOLS
from app.agent.fulfillment_cards import ACTION_RISK, PlanAction, RiskLevel
from app.core.config import settings
from app.core.llm import get_llm, is_llm_configured
from app.repositories import agent_action_repo as repo

logger = logging.getLogger(__name__)

# ---------------------------------------------------------------- 熔断
MAX_REACT_STEPS = 6          # 单个订单的最大 ReAct 轮次
MAX_ORDERS_PER_RUN = 10      # 单次运行最多处置订单数
SCAN_LIMIT = 20              # 扫描候选订单上限
MAX_REFLECTIONS = 2          # 反思节点最多触发的补充轮次

SYSTEM_PROMPT = """你是履约异常处置 Agent，负责诊断并修复即时零售订单的履约卡点。

你有以下工具可用：
- scan_stuck_orders：扫描待处置的异常订单
- query_order：查订单详情
- query_reserve：查该订单的库存预占记录
- query_inventory：查某仓某 SKU 的三账库存
- release_reserve：释放该订单的库存预占（可逆、幂等）
- retry_deliver：重试配送（仅配送异常态可执行）

工作原则：
1. 先用 query_reserve 确认订单是否真的锁着库存，再决定是否释放
2. 释放预占只对「待支付超时且仍有 LOCKED 预占」的订单成立
3. 若订单没有锁定库存，不要调用 release_reserve，直接说明无需处置
4. 每次只处理一个订单，处理完用一句话总结结果
5. 不要臆测数据，所有结论必须来自工具返回

输出要求：工具调用完成后，用一句中文说明你对这个订单做了什么、为什么。"""


class AgentState(TypedDict):
    """LangGraph 状态"""

    messages: Annotated[list[BaseMessage], lambda x, y: x + y]
    order_no: str
    steps: int
    tool_calls_made: int
    write_actions: list[dict[str, Any]]
    final_summary: str
    error: str
    reflection: str
    reflections: int


# ---------------------------------------------------------------- 图节点
def build_graph(allow_write: bool = True):
    """
    构建 ReAct 图。

    Args:
        allow_write: 是否挂载写工具。False 时模型只能查询，用于 dry-run 演练。
    """
    tools = ALL_TOOLS if allow_write else READONLY_TOOLS
    tool_map = {t.name: t for t in tools}
    llm = get_llm().bind_tools(tools)

    async def plan(state: AgentState) -> dict[str, Any]:
        """推理节点：模型决定下一步动作"""
        resp = await llm.ainvoke(state["messages"])
        return {
            "messages": [resp],
            "steps": state["steps"] + 1,
        }

    async def act(state: AgentState) -> dict[str, Any]:
        """执行节点：真正调用工具"""
        last = state["messages"][-1]
        calls = getattr(last, "tool_calls", None) or []
        msgs: list[BaseMessage] = []
        writes: list[dict[str, Any]] = list(state.get("write_actions") or [])
        made = state.get("tool_calls_made", 0)

        for call in calls:
            name = call.get("name")
            args = call.get("args") or {}
            call_id = call.get("id") or f"call_{uuid.uuid4().hex[:8]}"
            fn = tool_map.get(name)

            if fn is None:
                msgs.append(
                    ToolMessage(
                        content=json.dumps({"ok": False, "error": f"工具 {name} 不可用"},
                                           ensure_ascii=False),
                        tool_call_id=call_id,
                    )
                )
                continue

            started = time.perf_counter()
            try:
                # LangChain @tool 的 ainvoke 在不同版本可能返回 str 或 ToolMessage
                result = await fn.ainvoke(args)
                if isinstance(result, str):
                    content = result
                elif hasattr(result, "content"):
                    content = str(result.content)
                else:
                    content = str(result)
            except Exception as exc:
                content = json.dumps({"ok": False, "error": f"{type(exc).__name__}: {exc}"},
                                     ensure_ascii=False)
            elapsed = int((time.perf_counter() - started) * 1000)

            msgs.append(ToolMessage(content=content, tool_call_id=call_id))
            made += 1

            # 记录写动作，供审计
            if name in ("release_reserve", "retry_deliver"):
                try:
                    parsed = json.loads(content)
                except Exception:
                    parsed = {}
                writes.append(
                    {
                        "orderNo": args.get("order_no") or state["order_no"],
                        "action": "RELEASE_RESERVE" if name == "release_reserve" else "RETRY_DELIVER",
                        "ok": bool(parsed.get("ok")),
                        "detail": str(parsed.get("detail") or "")[:200],
                        "elapsedMs": elapsed,
                    }
                )

        return {"messages": msgs, "tool_calls_made": made, "write_actions": writes}

    async def summarize(state: AgentState) -> dict[str, Any]:
        """收尾节点：让模型用一句话总结"""
        prompt = HumanMessage(
            content="请用一句中文总结你对这个订单的处置结论（做了什么、为什么、结果如何）。"
        )
        try:
            resp = await llm.ainvoke(state["messages"] + [prompt])
            text = resp.content if hasattr(resp, "content") else str(resp)
        except Exception as exc:
            text = f"总结生成失败: {exc}"
        return {"messages": [prompt, AIMessage(content=str(text))], "final_summary": str(text)}

    async def reflect(state: AgentState) -> dict[str, Any]:
        """
        反思节点：在收尾前让模型自检「我的处置是否真的解决了问题」。

        与 prompt 里加一句「请检查」不同，这是图里独立的一步：
        模型看到完整的工具调用轨迹，被要求具体回答三个问题。
        若自检发现证据不足，会把问题写回 messages，让 plan 再跑一轮。
        """
        check_prompt = HumanMessage(
            content=(
                "在给出最终结论前，请自检本次处置：\n"
                "1) 我是否真的查到了订单的预占状态与库存数字？\n"
                "2) 若执行了写操作，是否回查确认了状态真的变了？\n"
                "3) 是否存在我未验证就下结论的地方？\n\n"
                "请以固定标记开头回答：\n"
                "- 三项都成立 → 第一行输出 PASS，然后简述依据\n"
                "- 任一项不成立 → 第一行输出 NEED_MORE，然后明确指出还差哪一步"
            )
        )
        try:
            resp = await llm.ainvoke(state["messages"] + [check_prompt])
            text = str(resp.content if hasattr(resp, "content") else resp)
        except Exception as exc:
            text = f"NEED_MORE 反思失败: {exc}"

        # 用固定标记判定，避免依赖模糊中文词（实测「第 2 项不成立」曾漏判）
        head = text.strip().upper()[:20]
        if "NEED_MORE" in head:
            passed = False
        elif "PASS" in head:
            passed = True
        else:
            # 兜底：正文里出现否定表述也判为未通过
            neg = ("不成立", "未验证", "未回查", "缺少", "还需", "需补充", "没有确认")
            passed = not any(k in text for k in neg)

        count = state.get("reflections", 0) + 1

        return {
            "messages": [check_prompt, AIMessage(content=text)],
            "reflection": text,
            "reflections": count,
        }

    def after_reflect(state: AgentState) -> str:
        """反思后路由：未通过且还有余量则回到 plan 补充，否则收尾"""
        text = state.get("reflection", "")
        head = text.strip().upper()[:20]
        need_more = ("NEED_MORE" in head) or (
            "PASS" not in head
            and any(k in text for k in ("不成立", "未验证", "未回查", "缺少", "还需", "需补充"))
        )
        if need_more and state.get("reflections", 0) < MAX_REFLECTIONS:
            logger.info("反思未通过，回到 plan 补充（第 %s 次）", state["reflections"])
            return "plan"
        return "summarize"

    def should_act(state: AgentState) -> str:
        """条件路由：还需调工具就继续，否则进入反思"""
        if state.get("steps", 0) >= MAX_REACT_STEPS:
            logger.warning("ReAct 达到最大步数 %s，强制收尾", MAX_REACT_STEPS)
            return "reflect"
        last = state["messages"][-1]
        if getattr(last, "tool_calls", None):
            return "act"
        return "reflect"

    graph = StateGraph(AgentState)
    graph.add_node("plan", plan)
    graph.add_node("act", act)
    graph.add_node("reflect", reflect)
    graph.add_node("summarize", summarize)

    graph.set_entry_point("plan")
    graph.add_conditional_edges(
        "plan", should_act, {"act": "act", "reflect": "reflect"}
    )
    graph.add_edge("act", "plan")
    graph.add_conditional_edges(
        "reflect", after_reflect, {"plan": "plan", "summarize": "summarize"}
    )
    graph.add_edge("summarize", END)

    return graph.compile()


# ---------------------------------------------------------------- 执行入口
async def diagnose_and_fix(order_no: str, allow_write: bool = True) -> dict[str, Any]:
    """
    对单个订单跑一次 ReAct 诊断与处置。

    Returns:
        含 summary / writeActions / steps / toolCalls / elapsedMs 的结果字典
    """
    if not is_llm_configured():
        return {"orderNo": order_no, "ok": False,
                "error": "LLM 未配置，无法运行 ReAct 循环"}

    started = time.perf_counter()
    graph = build_graph(allow_write=allow_write)

    init_state: AgentState = {
        "messages": [
            SystemMessage(content=SYSTEM_PROMPT),
            HumanMessage(
                content=(
                    f"请诊断并处置订单 {order_no}。\n"
                    f"先用 query_order 和 query_reserve 确认状态，再决定是否执行处置动作。"
                )
            ),
        ],
        "order_no": order_no,
        "steps": 0,
        "tool_calls_made": 0,
        "write_actions": [],
        "final_summary": "",
        "error": "",
        "reflection": "",
        "reflections": 0,
    }

    try:
        final = await graph.ainvoke(init_state)
        return {
            "orderNo": order_no,
            "ok": True,
            "summary": final.get("final_summary") or "",
            "reflection": final.get("reflection") or "",
            "reflections": final.get("reflections", 0),
            "writeActions": final.get("write_actions") or [],
            "steps": final.get("steps", 0),
            "toolCalls": final.get("tool_calls_made", 0),
            "elapsedMs": int((time.perf_counter() - started) * 1000),
        }
    except Exception as exc:
        logger.exception("ReAct 循环失败 orderNo=%s", order_no)
        return {
            "orderNo": order_no,
            "ok": False,
            "error": f"{type(exc).__name__}: {exc}",
            "elapsedMs": int((time.perf_counter() - started) * 1000),
        }


async def run_react_agent(limit: int = MAX_ORDERS_PER_RUN, dry_run: bool = False) -> dict[str, Any]:
    """
    扫描卡点订单，逐个跑 ReAct 循环处置。

    Args:
        limit: 最多处置订单数
        dry_run: True 时不挂载写工具，只诊断不执行
    """
    from app.agent.order_reader import fetch_candidate_orders
    from app.agent.fulfillment_cards import detect_card

    trace_id = repo.new_trace_id()
    started = time.perf_counter()

    orders = await fetch_candidate_orders(limit=SCAN_LIMIT)
    cards = []
    for o in orders:
        card = detect_card(o, o)
        if card is not None:
            cards.append(card)
        if len(cards) >= limit:
            break

    results = []
    for card in cards:
        r = await diagnose_and_fix(card.order_no, allow_write=not dry_run)
        r["cardType"] = card.card_type.value
        r["reserveQty"] = card.reserve_qty
        results.append(r)

        # 写动作落审计
        if not dry_run:
            for w in r.get("writeActions") or []:
                action_id = repo.new_action_id()
                try:
                    risk = ACTION_RISK.get(PlanAction(w["action"]), RiskLevel.L3_MANUAL)
                    await repo.insert_action(
                        action_id=action_id, trace_id=trace_id,
                        order_no=w["orderNo"], card_type=card.card_type.value,
                        plan_action=w["action"], risk_level=risk.value,
                        warehouse_id=card.warehouse_id,
                        sku_code=card.sku_codes[0] if card.sku_codes else None,
                        status="PLANNED",
                        before_state={"reserveQty": card.reserve_qty},
                        reason=(r.get("summary") or "")[:512],
                    )
                    await repo.finish_action(
                        action_id, status="SUCCESS" if w["ok"] else "FAILED",
                        ok=bool(w["ok"]), detail=w.get("detail", ""),
                        elapsed_ms=w.get("elapsedMs"),
                    )
                except Exception as exc:
                    logger.warning("审计落库失败: %s", exc)

    success = sum(1 for r in results if r.get("ok") and r.get("writeActions"))
    released = sum(
        len([w for w in (r.get("writeActions") or []) if w.get("ok")])
        for r in results
    )

    return {
        "traceId": trace_id,
        "mode": "dry_run" if dry_run else "execute",
        "detected": len(cards),
        "processed": len(results),
        "withActions": success,
        "successActions": released,
        "elapsedMs": int((time.perf_counter() - started) * 1000),
        "results": results,
    }
