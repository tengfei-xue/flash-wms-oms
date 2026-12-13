from unittest.mock import AsyncMock, MagicMock, patch

import pytest
from langchain_core.messages import AIMessage

from app.agent import multi_agent


@pytest.mark.asyncio
@pytest.mark.parametrize("dry_run", [True, False])
async def test_multi_agent_write_tools_only_available_outside_dry_run(dry_run):
    tools = []
    for name in ("query_order", "release_reserve", "retry_deliver", "create_replenishment"):
        tool = MagicMock()
        tool.name = name
        tool.ainvoke = AsyncMock(return_value='{"ok": true}')
        tools.append(tool)

    def request_tools(selected):
        return AIMessage(content="", tool_calls=[
            {"name": tool.name, "args": {}, "id": tool.name} for tool in selected
        ])

    llm = MagicMock()
    llm.bind_tools.return_value.ainvoke = AsyncMock(side_effect=[
        request_tools(tools[:3]), AIMessage(content="履约建议"),
        request_tools(tools[3:]), AIMessage(content="补货建议"),
    ])
    with patch.multiple(
        multi_agent,
        is_llm_configured=lambda: True,
        get_llm=lambda: llm,
        _decide_next=AsyncMock(side_effect=[
            ("FulfillmentFixer", ""), ("ReplenishmentPlanner", ""), ("FINISH", ""),
        ]),
        READONLY_TOOLS=tools[:1], WRITE_TOOLS=tools[1:3], REPLENISH_TOOLS=tools[3:],
    ):
        result = await multi_agent.run_multi_agent("检查履约和补货", dry_run=dry_run)

    assert result["ok"] is True
    tools[0].ainvoke.assert_awaited_once()
    if dry_run:
        for tool in tools[1:]:
            tool.ainvoke.assert_not_awaited()
        assert all(call.args[0] == tools[:1] for call in llm.bind_tools.call_args_list)
        assert result["actions"] == []
    else:
        for tool in tools[1:]:
            tool.ainvoke.assert_awaited_once()
        assert [action["tool"] for action in result["actions"]] == [tool.name for tool in tools[1:]]
