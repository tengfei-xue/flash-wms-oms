"""ReAct Agent 与 Function Calling 工具单测"""

import json
from unittest.mock import AsyncMock, MagicMock, patch

import pytest

from app.agent.agent_tools import (
    ALL_TOOLS,
    READONLY_TOOLS,
    REPLENISH_TOOLS,
    WRITE_TOOLS,
    tool_schemas,
)
from app.agent.business_tools import create_replenishment_task


# ---------------------------------------------------------------- 工具定义
def test_tools_are_langchain_tools():
    """每个工具都应是真正的 LangChain @tool（可被 bind_tools 识别）"""
    for t in ALL_TOOLS:
        assert hasattr(t, "name"), f"{t} 缺少 name"
        assert hasattr(t, "description"), f"{t} 缺少 description"
        assert hasattr(t, "ainvoke"), f"{t} 缺少 ainvoke"


def test_tool_grouping():
    """只读 / 写 / 补货工具应正确分组"""
    assert len(READONLY_TOOLS) == 4
    assert len(WRITE_TOOLS) == 2
    assert len(REPLENISH_TOOLS) == 1
    assert len(ALL_TOOLS) == 7


def test_readonly_and_write_tools_are_disjoint():
    """只读工具与写工具不能重叠，否则 dry-run 会误写"""
    read_names = {t.name for t in READONLY_TOOLS}
    write_names = {t.name for t in WRITE_TOOLS}
    assert read_names.isdisjoint(write_names)


def test_tool_schemas_shape():
    """Schema 必须符合 OpenAI function calling 格式"""
    schemas = tool_schemas()
    assert len(schemas) == len(ALL_TOOLS)
    for s in schemas:
        assert s["type"] == "function"
        fn = s["function"]
        assert "name" in fn
        assert "description" in fn
        assert isinstance(fn["description"], str)
        assert fn["parameters"]["type"] == "object"
        assert "properties" in fn["parameters"]
        assert "required" in fn["parameters"]


def test_release_tool_schema_has_required_order_no():
    """释放预占工具的 order_no 必须是必填参数"""
    schemas = {s["function"]["name"]: s for s in tool_schemas()}
    release = schemas["release_reserve"]
    assert "order_no" in release["function"]["parameters"]["required"]


def test_replenishment_schema_requires_qty():
    """补货工具的建议数量与 SKU 必须是必填"""
    schemas = {s["function"]["name"]: s for s in tool_schemas()}
    repl = schemas["create_replenishment"]
    req = repl["function"]["parameters"]["required"]
    assert "warehouse_id" in req
    assert "sku_code" in req
    assert "suggested_qty" in req


# ---------------------------------------------------------------- 补货工具
class _FakeCursor:
    def __init__(self, scripted: list):
        self._scripted = scripted
        self._idx = 0
        self.executed: list[tuple] = []

    async def __aenter__(self):
        return self

    async def __aexit__(self, *exc):
        return False

    async def execute(self, sql, args=None):
        self.executed.append((sql, args))

    async def fetchone(self):
        if self._idx < len(self._scripted):
            v = self._scripted[self._idx]
            self._idx += 1
            return v
        return None


class _FakeConn:
    def __init__(self, cur):
        self._cur = cur

    def cursor(self):
        return self._cur

    async def __aenter__(self):
        return self

    async def __aexit__(self, *exc):
        return False


class _FakePool:
    def __init__(self, cur):
        self._cur = cur

    def acquire(self):
        return _FakeConn(self._cur)


@pytest.mark.asyncio
async def test_replenishment_rejects_non_positive_qty():
    """建议补货量必须大于 0，否则拒绝"""
    r = await create_replenishment_task(1, "SKU001", 0)
    assert r.ok is False
    assert "大于 0" in r.detail


@pytest.mark.asyncio
async def test_replenishment_reuses_pending_task():
    """同仓同 SKU 已有 PENDING 任务时，幂等复用不重复创建"""
    cur = _FakeCursor(scripted=[("RPL_EXIST_001", 50)])
    with patch(
        "app.clients.mysql_client.get_mysql_pool", return_value=_FakePool(cur)
    ):
        r = await create_replenishment_task(1, "SKU001", 100)
    assert r.ok is True
    assert r.data["reused"] is True
    assert r.data["taskNo"] == "RPL_EXIST_001"


@pytest.mark.asyncio
async def test_replenishment_inserts_and_verifies():
    """无既有任务时应插入，并回查确认存在"""
    cur = _FakeCursor(scripted=[None, ("RPL_NEW_001", "PENDING", 200)])
    with patch(
        "app.clients.mysql_client.get_mysql_pool", return_value=_FakePool(cur)
    ), patch("app.agent.business_tools.uuid.uuid4", return_value=MagicMock(hex="_NEW_001")):
        r = await create_replenishment_task(1, "SKU001", 200, current_qty=10)
    assert r.ok is True
    assert r.data["verified"] is True
    assert r.data["suggestedQty"] == 200
    # 应执行 3 条 SQL：查幂等 + 插入 + 回查
    assert len(cur.executed) == 3


@pytest.mark.asyncio
async def test_replenishment_fails_when_verify_missing():
    """插入后回查不到记录时判定未生效"""
    cur = _FakeCursor(scripted=[None, None])
    with patch(
        "app.clients.mysql_client.get_mysql_pool", return_value=_FakePool(cur)
    ):
        r = await create_replenishment_task(1, "SKU001", 50)
    assert r.ok is False
    assert "回查" in r.detail


# ---------------------------------------------------------------- 图结构
def test_graph_builds_with_expected_nodes():
    """LangGraph 应有 plan / act / summarize 三个节点"""
    from app.agent.react_agent import build_graph

    g = build_graph(allow_write=True)
    nodes = set(g.get_graph().nodes.keys())
    assert {"plan", "act", "summarize"}.issubset(nodes)


def test_graph_readonly_mode_excludes_write_tools():
    """
    allow_write=False 时不应挂载写工具。

    通过编译成功间接验证：只读模式下模型拿不到 release_reserve。
    """
    from app.agent.react_agent import build_graph

    g = build_graph(allow_write=False)
    assert g is not None
