# ReAct Agent 与补货能力 —— 实现报告

> 实现时间：2026-12-07
> 背景：此前简历中声称使用了 LangGraph 与 Function Calling，但代码实际未落地。
> 本次补齐三项缺失能力，并给出可验证证据。

---

## 一、补齐了什么

| 能力 | 此前状态 | 现在状态 |
|---|---|---|
| **Function Calling** | 自己拼 prompt 让模型输出 JSON，再用正则解析 | 7 个 `@tool` 工具，通过 `llm.bind_tools()` 交给模型自主选择 |
| **LangGraph ReAct 循环** | 手写 `asyncio.gather` 一次性批量决策 | `StateGraph` 编排 plan → act → observe 循环 |
| **补货动作** | 只有文字建议，无任何落库动作 | `create_replenishment` 工具，落真实任务单 |

---

## 二、Function Calling 实现

### 2.1 工具清单（7 个）

| 工具 | 类型 | 说明 |
|---|---|---|
| `query_order` | 只读 | 查订单详情（状态/金额/商品行） |
| `query_reserve` | 只读 | 查该订单的预占记录与锁定件数 |
| `query_inventory` | 只读 | 查三账库存（物理/锁定/可用） |
| `scan_stuck_orders` | 只读 | 扫描履约卡点订单 |
| `release_reserve` | 写 | 释放库存预占（可逆、幂等） |
| `retry_deliver` | 写 | 重试配送（仅配送异常态） |
| `create_replenishment` | 写 | 创建补货任务（落真实单据） |

### 2.2 实现方式

```python
from langchain_core.tools import tool

@tool
async def release_reserve(order_no: str, reason: str = "Agent 自动释放僵死预占") -> str:
    """释放订单的库存预占，把锁定的库存回补为可售。
    适用于订单停留在待支付超时、库存被长期锁定的场景。
    该动作可逆且幂等：重复调用只会回补一次。

    Args:
        order_no: 订单号
        reason: 处置理由，用于审计记录
    """
    ...
```

`@tool` 装饰器会自动把 docstring 与类型注解转换为 JSON Schema，
由 `llm.bind_tools(tools)` 注入到模型请求中。模型据此决定调用哪个工具、传什么参数。

### 2.3 Schema 导出接口

`GET /api/agent/tools` 返回全部工具 Schema，可直接喂给任意 OpenAI 兼容模型：

```json
{
  "type": "function",
  "function": {
    "name": "release_reserve",
    "description": "释放订单的库存预占，把锁定的库存回补为可售。",
    "parameters": {
      "type": "object",
      "properties": {
        "order_no": {"type": "string", "description": "Order No"},
        "reason": {"type": "string", "description": "Reason",
                   "default": "Agent 自动释放僵死预占"}
      },
      "required": ["order_no"]
    }
  }
}
```

---

## 三、LangGraph ReAct 循环

### 3.1 图结构

```
START → plan ─┬─(有 tool_calls)→ act → plan  （循环，最多 6 轮）
              └─(无 tool_calls)→ summarize → END
```

### 3.2 节点职责

| 节点 | 职责 |
|---|---|
| `plan` | 模型推理，决定下一步调用哪个工具 |
| `act` | 真正执行工具调用，把结果作为 ToolMessage 回灌 |
| `summarize` | 收尾，让模型用一句话总结处置结论 |

### 3.3 熔断与安全

| 约束 | 值 | 说明 |
|---|---|---|
| 最大 ReAct 步数 | 6 | 防止无限循环 |
| 单次最多处置订单 | 10 | 防止一次跑飞 |
| `allow_write=False` | - | 只挂载只读工具，用于演练 |

---

## 四、补货能力实现

### 4.1 数据表

```sql
CREATE TABLE wms_replenishment_task (
  task_no       VARCHAR(64) NOT NULL,   -- RPL + 16位随机
  warehouse_id  BIGINT      NOT NULL,
  sku_code      VARCHAR(64) NOT NULL,
  suggested_qty INT         NOT NULL,
  current_qty   INT         NOT NULL,
  risk_level    VARCHAR(16),
  source        VARCHAR(32) DEFAULT 'AGENT',
  status        VARCHAR(16) DEFAULT 'PENDING',
  reason        VARCHAR(512),
  trace_id      VARCHAR(64),
  UNIQUE KEY uk_task_no (task_no)
);
```

### 4.2 三层保障

1. **前置校验**：`suggested_qty` 必须 > 0
2. **幂等**：同仓同 SKU 已有 `PENDING` 任务时复用，不重复创建
3. **后置回查**：写入后按 `task_no` 查回，确认记录存在

---

## 五、实测证据

### 5.1 只读模式：模型自主放弃写操作

请求：`POST /api/agent/react/ORDC0146EF54DA944D2?allowWrite=false`

```json
{
  "steps": 2,
  "toolCalls": 2,
  "writeActions": [],
  "summary": "订单处于待支付状态，但预占记录为 0、无 LOCKED 库存，
              不满足释放条件，因此我未执行 release_reserve 也未做任何处置"
}
```

**关键**：模型看了工具返回结果后，**自己判断不该写，主动放弃**。
这是 ReAct 的核心——不是按预设脚本走，而是根据观察结果调整决策。

### 5.2 写模式：完整闭环

请求：`POST /api/agent/react/ORDC0146EF54DA944D2?allowWrite=true`

```json
{
  "steps": 6,
  "toolCalls": 6,
  "writeActions": [{
    "action": "RELEASE_RESERVE",
    "ok": true,
    "detail": "预占已释放并回查确认",
    "elapsedMs": 628
  }],
  "summary": "订单处于待支付超时态且确实持有 1 件 SKU002 的 LOCKED 预占
              （对应仓库 1 的 lockedQty=1），因此我释放了该预占…
              释放后回查预占已清、lockedQty 归零、可用库存回到 500"
}
```

**业务数据核对**：

| 指标 | 执行前 | 执行后 |
|---|---|---|
| `locked_qty` | 1 | **0** |
| `available_qty` | 499 | **500** |
| 预占状态 | LOCKED | **RELEASED** |
| 三账平衡 | ✅ | ✅ |

### 5.3 补货任务：真实落库

请求：`POST /api/agent/react/SKU001?allowWrite=true`（SKU001 库存置为 5，安全库存 100）

```json
{
  "steps": 5,
  "toolCalls": 13,
  "summary": "可用库存 5 远低于安全水位 100，
              创建了补货任务 RPL21640D853CC24213（建议补 95 件，待采购跟进）"
}
```

**数据库核对**：

| 字段 | 值 |
|---|---|
| task_no | RPL21640D853CC24213 |
| sku_code | SKU001 |
| suggested_qty | 95 |
| current_qty | 5 |
| risk_level | WARNING |
| source | AGENT |
| status | PENDING |

补货任务真实落库，采购侧可以看到这条待办。

---

## 六、新增接口

| 接口 | 说明 |
|---|---|
| `POST /api/agent/react?limit=N&dryRun=bool` | 批量跑 ReAct（dryRun 不挂写工具） |
| `POST /api/agent/react/{order_no}?allowWrite=bool` | 单订单 ReAct 诊断与处置 |
| `GET /api/agent/tools` | 导出 Function Calling 工具 Schema |

原有 `/api/agent/run` 保留（批量 prompt 决策模式），两种模式并存。

---

## 七、代码结构

| 文件 | 职责 |
|---|---|
| `app/agent/agent_tools.py` | 7 个 `@tool` 定义、工具分组、Schema 导出 |
| `app/agent/react_agent.py` | LangGraph StateGraph 编排、ReAct 执行入口 |
| `app/agent/business_tools.py` | 业务实现层（三层保障 + 补货任务落库） |
| `app/api/agent_router.py` | HTTP 接口 |
| `docker/mysql/wms_replenishment_task.sql` | 补货任务表 DDL |
| `tests/test_react_agent.py` | 12 个单测 |

测试总数：**51 → 63，全部通过**。

---

## 八、与旧实现的对比

| 维度 | 旧（fulfillment_agent.py） | 新（react_agent.py） |
|---|---|---|
| 决策方式 | 批量拼 prompt → 一次出 JSON | 模型逐轮决定调用哪个工具 |
| 工具接入 | 无，代码里硬编码 if/else | `bind_tools`，模型自主选择 |
| 多轮推理 | 无，单次抽取 | 支持，最多 6 轮 |
| 看到结果再决策 | ❌ | ✅ |
| 拒绝执行 | 靠代码判断 | 模型自己判断（实测已验证） |

---

## 九、简历可写的内容（已验证）

现在可以真实地写：

- ✅ **Function Calling**：7 个工具，`bind_tools` 原生接入
- ✅ **LangGraph ReAct 循环**：StateGraph 编排 plan/act/summarize
- ✅ **跨服务工具调用**：Agent 自主完成 6 轮工具调用闭环
- ✅ **补货任务落库**：从"文字建议"变为"真实待办单据"
- ✅ **模型自主拒绝**：只读模式下模型自行判断不该写

仍**不可**写：

- ❌ 多智能体编排（未实现）
- ❌ 规则引擎（是 if-else）
- ❌ 反思/自我修正（未实现显式的 reflect 节点）
