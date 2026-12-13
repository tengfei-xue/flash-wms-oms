"""
多智能体编排（LangGraph Supervisor 模式）。

三个专职子智能体 + 一个 Supervisor：

    Supervisor（调度）
        ├── InventoryAnalyst    库存诊断：查三账、跑规则引擎、判断风险等级
        ├── FulfillmentFixer    履约修复：释放僵死预占、重试配送
        └── ReplenishmentPlanner 补货规划：创建补货任务单

设计动机：
  单体 Agent 把「诊断 / 修复 / 补货」揉在一个 prompt 里，问题是
    - 工具太多（7 个），模型容易选错
    - 职责混杂，出问题难定位是诊断错还是执行错
  拆成专职智能体后，每个只挂自己需要的工具，决策空间收窄，准确率提升。

Supervisor 的责任：
  1. 判断当前任务该交给哪个子智能体
  2. 检查子智能体产出是否充分，不足则再派一轮
  3. 决定何时结束

安全边界：
  - 演练模式下所有子智能体只挂载只读工具
  - 正常模式下只有履约修复和补货规划可执行各自的写操作
  - Supervisor 本身不直接调业务工具
"""

from __future__ import annotations

import json
import logging
import time
from typing import Annotated, Any, Literal, TypedDict

from langchain_core.messages import AIMessage, BaseMessage, HumanMessage, SystemMessage
from langgraph.graph import END, StateGraph

from app.agent.agent_tools import (
    REPLENISH_TOOLS,
    READONLY_TOOLS,
    WRITE_TOOLS,
)
from app.core.llm import get_llm, is_llm_configured
from app.agent.action_executor import current_trace
from app.repositories.agent_action_repo import new_trace_id

logger = logging.getLogger(__name__)

MAX_SUPERVISOR_ROUNDS = 6

# ---------------------------------------------------------------- 子智能体提示词
ANALYST_PROMPT = """你是库存分析专家。职责：只做诊断，不做任何写操作。

可用工具：
- query_inventory：查某仓某 SKU 的三账库存
- query_order：查订单详情
- query_reserve：查订单预占

分析要求：
1. 读取库存三账（物理 / 锁定 / 可用）
2. 判断是否存在风险：可用量低于安全库存、锁定占比过高、即将断货
3. 给出明确结论：这个 SKU 是否需要补货或需要释放预占

输出：一段中文诊断结论，包含你查到的关键数字和判断依据。"""

FIXER_PROMPT = """你是履约修复工程师。职责：只做修复动作，不做分析规划。

可用工具：
- query_order：确认订单当前状态
- query_reserve：确认预占是否仍是 LOCKED
- release_reserve：释放僵死预占（可逆、幂等）
- retry_deliver：重试配送（仅配送异常态）

工作纪律：
1. 执行前必须先用 query_reserve 确认预占真的存在且为 LOCKED
2. 若预占已释放或无预占，不要调用 release_reserve，直接说明无需处置
3. 执行后说明结果

输出：一段中文说明你做了什么、结果如何。"""

PLANNER_PROMPT = """你是补货规划师。职责：只创建补货任务，不改库存不改订单。

可用工具：
- query_inventory：确认当前库存与安全水位
- create_replenishment：创建补货任务单

规划要求：
1. 先查库存，确认可用量确实低于安全库存
2. 建议补货量 = 安全库存 - 当前可用量（向上取整到合理批量）
3. 调用 create_replenishment 落单

输出：一段中文说明补货任务号与建议数量。"""

SUPERVISOR_PROMPT = """你是履约处置调度员。你手下有三个专家：

- InventoryAnalyst：库存诊断（只读）
- FulfillmentFixer：履约修复（可写：释放预占、重试配送）
- ReplenishmentPlanner：补货规划（可写：创建补货任务）

你的工作：
1. 阅读当前任务描述与已有产出
2. 判断下一步该派谁去，或是否已经足够
3. 只输出一个 JSON，不要有其他文字：
   {"next": "InventoryAnalyst|FulfillmentFixer|ReplenishmentPlanner|FINISH", "reason": "为什么派它"}

判断原则：
- 还没诊断过 → 派 InventoryAnalyst
- 诊断发现库存被僵死锁定 → 派 FulfillmentFixer
- 诊断发现库存低于安全水位 → 派 ReplenishmentPlanner
- 两项都已处理或无需处理 → FINISH
- 最多来回 6 轮，超过直接 FINISH"""


class MultiAgentState(TypedDict):
    """多智能体共享状态"""

    messages: Annotated[list[BaseMessage], lambda x, y: x + y]
    task: str
    history: list[dict[str, Any]]
    rounds: int
    findings: str
    actions: list[dict[str, Any]]
    next_agent: str
    final: str


# ---------------------------------------------------------------- 子智能体执行
async def _run_specialist(system_prompt: str, tools: list, task: str) -> dict[str, Any]:
    """
    跑一个专职子智能体：多轮工具调用直到给出结论。

    每个子智能体是独立的 ReAct 小循环，只挂自己的工具。
    """
    llm = get_llm().bind_tools(tools)
    tool_map = {t.name: t for t in tools}
    messages: list[BaseMessage] = [
        SystemMessage(content=system_prompt),
        HumanMessage(content=task),
    ]
    executed: list[dict[str, Any]] = []

    for step in range(4):
        resp = await llm.ainvoke(messages)
        messages.append(resp)
        calls = getattr(resp, "tool_calls", None) or []
        if not calls:
            break
        for call in calls:
            name = call.get("name")
            args = call.get("args") or {}
            fn = tool_map.get(name)
            if fn is None:
                messages.append(
                    _tool_msg(call.get("id") or name, {"ok": False, "error": f"{name} 不可用"})
                )
                continue
            try:
                out = await fn.ainvoke(args)
                content = out if isinstance(out, str) else str(out)
            except Exception as exc:
                content = json.dumps({"ok": False, "error": str(exc)}, ensure_ascii=False)
            messages.append(_tool_msg(call.get("id") or name, content))
            try:
                parsed = json.loads(content)
                if not isinstance(parsed, dict):
                    parsed = {}
            except ValueError:
                parsed = {}
            executed.append({"tool": name, "args": args, "ok": parsed.get("ok") is True,
                             "status": parsed.get("status"), "actionId": parsed.get("actionId")})

    # 最后一条 AI 消息即结论
    conclusion = ""
    for m in reversed(messages):
        if isinstance(m, AIMessage) and (m.content or "").strip():
            conclusion = str(m.content)
            break

    return {"conclusion": conclusion, "toolExecutions": executed}


def _tool_msg(call_id: str, content: Any) -> Any:
    from langchain_core.messages import ToolMessage

    body = content if isinstance(content, str) else json.dumps(content, ensure_ascii=False)
    return ToolMessage(content=body, tool_call_id=call_id)


# ---------------------------------------------------------------- Superviser
async def _decide_next(state: MultiAgentState) -> tuple[str, str]:
    """Supervisor 决策：下一步派谁"""
    used = [h["agent"] for h in state.get("history") or []]
    prompt = (
        f"任务：{state['task']}\n"
        f"已完成：{used or '(无)'}\n"
        f"当前发现：{state.get('findings') or '(无)'}\n"
        f"已执行动作：{len(state.get('actions') or [])} 个\n"
        f"已进行轮次：{state.get('rounds', 0)}/{MAX_SUPERVISOR_ROUNDS}\n\n"
        f"请决定下一步。"
    )
    try:
        llm = get_llm()
        resp = await llm.ainvoke(
            [SystemMessage(content=SUPERVISOR_PROMPT), HumanMessage(content=prompt)]
        )
        text = resp.content if hasattr(resp, "content") else str(resp)
        start, end = str(text).find("{"), str(text).rfind("}")
        if start >= 0 and end > start:
            data = json.loads(str(text)[start:end + 1])
            nxt = str(data.get("next") or "FINISH")
            reason = str(data.get("reason") or "")
            if nxt in ("InventoryAnalyst", "FulfillmentFixer", "ReplenishmentPlanner", "FINISH"):
                return nxt, reason
    except Exception as exc:
        logger.warning("Supervisor 决策失败: %s", exc)
    # 降级：按固定顺序补位
    for candidate in ("InventoryAnalyst", "FulfillmentFixer", "ReplenishmentPlanner"):
        if candidate not in used:
            return candidate, "降级：按固定顺序补位"
    return "FINISH", "降级：全部已执行"


def build_multi_agent_graph(*, dry_run: bool = False):
    """构建 Supervisor + 三个子智能体的图"""
    fixer_tools = READONLY_TOOLS if dry_run else READONLY_TOOLS + WRITE_TOOLS
    planner_tools = READONLY_TOOLS if dry_run else READONLY_TOOLS + REPLENISH_TOOLS

    async def supervisor(state: MultiAgentState) -> dict[str, Any]:
        nxt, reason = await _decide_next(state)
        return {
            "next_agent": nxt,
            "rounds": state.get("rounds", 0) + 1,
            "history": (state.get("history") or [])
            + [{"agent": "Supervisor", "decision": nxt, "reason": reason}],
        }

    async def run_analyst(state: MultiAgentState) -> dict[str, Any]:
        r = await _run_specialist(
            ANALYST_PROMPT, READONLY_TOOLS,
            f"请诊断以下任务涉及的库存与履约状况：{state['task']}\n"
            f"前序发现：{state.get('findings') or '(无)'}",
        )
        return {
            "findings": (state.get("findings", "") + "\n[库存诊断] " + r["conclusion"]).strip(),
            "history": (state.get("history") or [])
            + [{"agent": "InventoryAnalyst", "conclusion": r["conclusion"][:300],
                "tools": r["toolExecutions"]}],
        }

    async def run_fixer(state: MultiAgentState) -> dict[str, Any]:
        instruction = "根据以下诊断结论建议修复方案" if dry_run else "根据以下诊断结论执行修复动作"
        r = await _run_specialist(
            "履约演练：只查询订单与预占，提出修复建议，不得声称已执行。" if dry_run else FIXER_PROMPT,
            fixer_tools,
            f"{instruction}：{state.get('findings') or state['task']}",
        )
        acts = [t for t in r["toolExecutions"]
                if t["tool"] in ("release_reserve", "retry_deliver")]
        return {
            "actions": (state.get("actions") or []) + acts,
            "history": (state.get("history") or [])
            + [{"agent": "FulfillmentFixer", "conclusion": r["conclusion"][:300],
                "tools": r["toolExecutions"]}],
        }

    async def run_planner(state: MultiAgentState) -> dict[str, Any]:
        instruction = "根据以下诊断结论建议补货量" if dry_run else "根据以下诊断结论创建补货任务"
        r = await _run_specialist(
            "补货演练：只查询库存并建议补货量，不得声称已创建任务。" if dry_run else PLANNER_PROMPT,
            planner_tools,
            f"{instruction}：{state.get('findings') or state['task']}",
        )
        acts = [t for t in r["toolExecutions"] if t["tool"] == "create_replenishment"]
        return {
            "actions": (state.get("actions") or []) + acts,
            "history": (state.get("history") or [])
            + [{"agent": "ReplenishmentPlanner", "conclusion": r["conclusion"][:300],
                "tools": r["toolExecutions"]}],
        }

    async def finish(state: MultiAgentState) -> dict[str, Any]:
        """汇总各智能体结论"""
        lines = []
        for h in state.get("history") or []:
            if h.get("conclusion"):
                lines.append(f"[{h['agent']}] {h['conclusion']}")
        return {"final": "\n".join(lines) or "无需处置"}

    def route(state: MultiAgentState) -> Literal["analyst", "fixer", "planner", "finish"]:
        if state.get("rounds", 0) >= MAX_SUPERVISOR_ROUNDS:
            return "finish"
        return {
            "InventoryAnalyst": "analyst",
            "FulfillmentFixer": "fixer",
            "ReplenishmentPlanner": "planner",
            "FINISH": "finish",
        }.get(state.get("next_agent") or "FINISH", "finish")

    g = StateGraph(MultiAgentState)
    g.add_node("supervisor", supervisor)
    g.add_node("analyst", run_analyst)
    g.add_node("fixer", run_fixer)
    g.add_node("planner", run_planner)
    g.add_node("finish", finish)

    g.set_entry_point("supervisor")
    g.add_conditional_edges(
        "supervisor", route,
        {"analyst": "analyst", "fixer": "fixer", "planner": "planner", "finish": "finish"},
    )
    # 子智能体执行完回到 supervisor，形成多轮协作
    for node in ("analyst", "fixer", "planner"):
        g.add_edge(node, "supervisor")
    g.add_edge("finish", END)

    return g.compile()


# ---------------------------------------------------------------- 入口
async def run_multi_agent(task: str, dry_run: bool = False) -> dict[str, Any]:
    """
    跑一次多智能体协作。

    Args:
        task: 任务描述，如「检查 SKU001 库存是否异常并处置」
        dry_run: True 时只诊断和建议，执行图不挂载写工具
    """
    if not is_llm_configured():
        return {"ok": False, "error": "LLM 未配置"}

    started = time.perf_counter()
    graph = build_multi_agent_graph(dry_run=dry_run)

    init: MultiAgentState = {
        "messages": [],
        "task": task,
        "history": [],
        "rounds": 0,
        "findings": "",
        "actions": [],
        "next_agent": "",
        "final": "",
    }

    try:
        trace_id = new_trace_id()
        token = current_trace.set(trace_id)
        try:
            final = await graph.ainvoke(init)
        finally:
            current_trace.reset(token)
        return {
            "traceId": trace_id,
            "ok": True,
            "task": task,
            "rounds": final.get("rounds", 0),
            "collaboration": final.get("history") or [],
            "actions": final.get("actions") or [],
            "final": final.get("final") or "",
            "elapsedMs": int((time.perf_counter() - started) * 1000),
        }
    except Exception as exc:
        logger.exception("多智能体执行失败")
        return {"ok": False, "error": f"{type(exc).__name__}: {exc}",
                "elapsedMs": int((time.perf_counter() - started) * 1000)}
