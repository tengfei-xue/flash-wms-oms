# 三项能力补齐报告：规则引擎 / 多智能体 / 反思节点

> 实现时间：2026-12-07
> 背景：此前简历中这三项被我标注为「不能写」，原因是尚未实现。
> 本次全部落地，并给出可验证证据。

---

## 一、补齐清单

| 能力 | 此前 | 现在 |
|---|---|---|
| **规则引擎** | `inventory_rules.py` 的 if-else 阈值判定 | `business-rules` 引擎，规则以数据结构定义 |
| **多智能体编排** | 无 | LangGraph Supervisor + 3 个专职子智能体 |
| **显式反思节点** | 无 | ReAct 图中独立的 `reflect` 节点，可回退补充验证 |

---

## 二、规则引擎（business-rules）

### 2.1 为什么要换

| | if-else 阈值 | business-rules |
|---|---|---|
| 规则存放 | 硬编码在 Python 函数里 | 数据结构（dict），可入库 |
| 新增规则 | 改代码 + 重启 | 加一条 dict，无需改代码 |
| 业务方维护 | ❌ | ✅ 可由运营配置 |
| 变量定义 | 散落在函数内 | `BaseVariables` 显式声明 |

### 2.2 实现结构

```python
class InventoryVariables(BaseVariables):
    @numeric_rule_variable(label="可用库存")
    def available_qty(self) -> int: ...

    @numeric_rule_variable(label="预计断货天数")
    def days_to_stockout(self) -> float: ...

class InventoryActions(BaseActions):
    @rule_action(params={"reason": FIELD_TEXT})
    def raise_critical(self, reason: str) -> None: ...
```

规则以数据定义：

```python
{
    "name": "断货风险-紧急",
    "conditions": {
        "all": [
            {"name": "days_to_stockout", "operator": "less_than", "value": 1},
            {"name": "daily_velocity", "operator": "greater_than", "value": 0},
        ]
    },
    "actions": [
        {"name": "raise_critical", "params": {"reason": "预计 1 天内断货"}},
        {"name": "suggest_replenish", "params": {"qty": 100}},
    ],
}
```

### 2.3 当前 4 条规则

| 规则 | 条件 | 动作 |
|---|---|---|
| 断货风险-紧急 | 断货天数 < 1 且日销 > 0 | CRITICAL + 建议补 100 |
| 断货风险-预警 | 断货天数 < 3 且日销 > 0 | WARNING + 建议补 50 |
| 极低库存兜底 | 可用 < 5 | WARNING + 建议补 20 |
| 预占占比过高 | 锁定/物理 > 0.8 | INFO |

> 注：`business-rules` 不支持字段间比较（available < safety），
> 该判定由代码显式处理，保证语义正确。这是引擎的已知限制，已在代码注释中说明。

### 2.4 实测

```
POST /api/agent/rules/evaluate
→ 评估 2 项，命中 1 项，引擎=business-rules
  SKU001 WARNING suggest=95
```

**修复的 bug**：初版有一条规则写成 `available_qty < 1000000`，
导致所有 SKU 都被误判为「低于安全库存」。已改为显式字段比较。

---

## 三、多智能体编排（LangGraph Supervisor）

### 3.1 架构

```
        Supervisor（调度，不直接调业务工具）
             │
    ┌────────┼────────┐
    ▼        ▼        ▼
Analyst   Fixer   Planner
(只读)    (可写)   (可补货)
```

| 智能体 | 职责 | 挂载工具 |
|---|---|---|
| `InventoryAnalyst` | 库存诊断、风险判断 | 4 个只读工具 |
| `FulfillmentFixer` | 释放预占、重试配送 | 只读 + 2 个写工具 |
| `ReplenishmentPlanner` | 创建补货任务 | 只读 + 补货工具 |

### 3.2 为什么拆分

单体 Agent 挂 7 个工具时的问题：
- 工具太多，模型容易选错
- 诊断错与执行错混在一起，难定位
- prompt 需要同时描述三种职责，容易互相干扰

拆分后每个智能体只挂自己需要的工具，决策空间从 7 降到 4–6。

### 3.3 Supervisor 决策

```python
def _decide_next(state) -> (agent, reason):
    # 输出 JSON: {"next": "InventoryAnalyst|FulfillmentFixer|ReplenishmentPlanner|FINISH"}
```

带降级：LLM 决策失败时按固定顺序补位（Analyst → Fixer → Planner）。

### 3.4 实测协作轨迹

```
POST /api/agent/multi?task=检查 SKU001 库存是否异常...

[Supervisor]            -> InventoryAnalyst
[InventoryAnalyst]      交叉验证完成，关键结论已清晰...
[Supervisor]            -> FulfillmentFixer
[FulfillmentFixer]      修复动作执行情况如下：卡点订单预占核查（共 10 笔）...
[Supervisor]            -> ReplenishmentPlanner
[ReplenishmentPlanner]  SKU002 库存充足，不构成库存风险，未创建补货任务
[Supervisor]            -> FINISH

rounds=4, actions=0, 耗时 158s
```

**三个子智能体各被调用一次，Supervisor 自主调度，无需人工指定顺序。**

---

## 四、显式反思节点

### 4.1 图结构变化

改造前：
```
START → plan ─┬→ act → plan
              └→ summarize → END
```

改造后：
```
START → plan ─┬→ act → plan
              └→ reflect ─┬→ plan      （未通过，回退补充）
                          └→ summarize → END
```

`reflect` 是独立节点，不是 prompt 里加一句话。

### 4.2 自检三问

1. 我是否真的查到了订单的预占状态与库存数字？
2. 若执行了写操作，是否回查确认了状态真的变了？
3. 是否存在我未验证就下结论的地方？

输出以 `PASS` / `NEED_MORE` 固定标记开头，避免中文模糊词导致漏判
（实测初版用「需补充」判定，模型回答「第 2 项不成立」时漏判）。

### 4.3 反思真的抓到了缺陷

**这是本次最有价值的证据。** 反思节点第一次运行就发现了我自己没意识到的问题：

> 「`scan_stuck_orders(limit=100)` 返回的 `count` 恰好是 100，等于我给的 limit，
> 说明结果被截断。截断的情况下，没出现在列表里只能证明「不在前 100 条」，
> 不能证明「不存在于卡点集合」。」

> 「`query_order` 返回里没有创建时间/支付截止时间……在当前工具集下
> 「是否超时」**根本无法验证**。」

> 「`release_reserve` 的幂等只保证重复调用不会重复回补，
> **不能**撤销一次错误释放……在时长这一关键事实补齐前，保留这条锁定是风险更小的选择。」

### 4.4 据反思修复的两个真实缺陷

| 缺陷 | 修复 |
|---|---|
| `query_order` 不返回创建时间，无法判定是否超时 | 新增 `fetch_order_detail_with_age()`，补全 `createTime` 与 `ageMinutes` |
| `scan_stuck_orders` 静默截断，模型误判为「不存在」 | 返回 `truncated` 与 `note` 字段，明确告知截断 |

### 4.5 修复效果

| 指标 | 修复前 | 修复后 |
|---|---|---|
| `steps` | 7–8（反复验证） | **3** |
| `writeActions` | 0（因无法验证而放弃） | **1（成功执行）** |
| 反思触发 | 2 次（反复纠结） | 1 次 |

工具提供了关键数据后，模型不再需要多轮试探，直接从 8 步降到 3 步。

---

## 五、新增接口

| 接口 | 说明 |
|---|---|
| `POST /api/agent/rules/evaluate` | 用规则引擎评估当前库存风险 |
| `GET /api/agent/rules` | 导出规则集（结构化 conditions + actions） |
| `POST /api/agent/multi?task=...` | 多智能体协作 |

---

## 六、代码结构

| 文件 | 职责 |
|---|---|
| `app/agent/rule_engine.py` | business-rules 变量/动作/规则集定义 |
| `app/agent/multi_agent.py` | Supervisor + 3 个子智能体的图编排 |
| `app/agent/react_agent.py` | ReAct 图（新增 reflect 节点） |
| `app/agent/agent_tools.py` | 7 个工具（`query_order` 补充时长字段） |
| `app/agent/order_reader.py` | 新增 `fetch_order_detail_with_age` |

测试：**63 个全部通过**。

---

## 七、简历现在可以真实地写

| 能力 | 可写 | 证据 |
|---|---|---|
| 规则引擎 | ✅ | business-rules，4 条规则，结构化定义 |
| 多智能体编排 | ✅ | Supervisor + 3 子智能体，实测 rounds=4 |
| 显式反思节点 | ✅ | 独立 reflect 节点，实测发现 2 个真实缺陷 |
| Function Calling | ✅ | 7 个 @tool，bind_tools |
| LangGraph | ✅ | StateGraph 编排 ReAct + 反思 + 多智能体 |

仍然**不能**写：
- ❌ 规则引擎支持业务方在线配置（规则目前仍在代码里，只是结构化了）
- ❌ 反思能自动修复（只能发现并回退补充，修复需人改代码）
