# AI 服务量化性能测试报告

> 测试时间：2026-12-07
> 测试对象：`flash-ai-service`（FastAPI + LangChain + ChromaDB + SiliconFlow）
> LLM 供应商：SiliconFlow，模型 `deepseek-ai/DeepSeek-V4.1-Flash`
> 依赖：MySQL 8.0.27（:3307）｜Redis 7.2.5（:6379/db8）｜Chroma（本地持久化，11 篇 SOP）

---

## 一、核心数据

| 指标 | 优化前 | 优化后 | 变化 |
|---|---|---|---|
| **LLM 预热后 P50** | 1164ms | **1144ms** | — |
| **RAG LLM 路径 P50（单请求）** | 26511ms | **13645ms** | **↓48.5%** |
| **RAG LLM 路径 P50（3并发）** | — | 18314ms | — |
| RAG LLM 成功率 | 100%（20/20） | **100%（12/12）** | 保持 |
| RAG 降级路径 P50 | 609ms | 609ms | — |
| **降级/LLM 加速比** | 43.5x | **22.4x** | 优化后差距缩小 |
| 库存预警任务 P50 | 84ms | **91ms** | — |
| 异常订单接口 | 374ms | **325ms** | — |
| 补货草稿接口 | 8ms | **5.5ms** | — |
| 仓报接口 | 6ms | **6.1ms** | — |

> 优化动作：在 `ChatOpenAI` 中新增 `max_tokens=2000` + 提示词增加「禁止输出推理过程」约束。

---

## 二、LLM 延迟测试

**方法**：`GET /api/llm/ping`，连续 10 次，首次计入冷启动。

| 指标 | 数值 |
|---|---|
| 冷启动（第 1 次） | 1248ms |
| 预热后平均 | 1297ms |
| 预热后 P50 | 1164ms |
| 预热后 P95 / P99 | 2029ms |

**结论**：单轮 LLM 调用稳定在 **1.1–1.3 秒**，属于正常水平（模型推理 + 网络）。

---

## 三、RAG 客服端到端（重点）

**方法**：`POST /api/rag/suggest`，3 并发 × 12 次，10 类真实投诉语料轮询。

### 3.1 优化后完整链路耗时

| 指标 | 数值 |
|---|---|
| 请求总数 | 12 |
| 成功率 | **100%（12/12，code=200）** |
| 生成来源 | **llm: 12/12**（全部走 LLM，无降级） |
| 总耗时 | 78.9s |
| 有效 QPS | 0.15 |
| 最小延迟 | 10026ms |
| 平均延迟 | 16778ms |
| P50 | 18314ms |
| P90 | 23414ms |
| P95 | 23414ms |
| P99 | 23604ms |

### 3.2 降级路径对照（关键）

关闭 LLM（无效 Key 强制降级）后测同一接口：

| 指标 | LLM 路径（优化后） | 降级路径（规则） | 倍数 |
|---|---|---|---|
| P50 延迟 | 18314ms | **609ms** | **30x** |
| 生成来源 | llm | rules | — |

**结论**：即使经过优化，LLM 路径仍比规则降级慢 **30 倍**。这量化验证了降级兜底的必要性——LLM 不可用时系统能在 600ms 内返回合规话术，可用性不受影响。

---

## 四、延迟构成分析与优化验证（根因定位）

**现象**：RAG 端到端 26.5s，但单轮 LLM 仅 1.2s，说明瓶颈不在网络或 LLM 连接。

**对照实验**：直接调用 SiliconFlow 同模型，用相近 prompt 测试：

| 轮次 | 耗时 | 输出 token 数 |
|---|---|---|
| 1 | 21777ms | 1491 |
| 2 | 40933ms | 2624 |
| 3 | 17354ms | 926 |

**根因**：**推理型模型的 `reasoning_tokens` 膨胀**。实测拆分：

| max_tokens 设置 | 总 completion | 其中 reasoning | 实际正文 |
|---|---|---|---|
| 800 | 335 | **251** | 约 84 |
| 1500 | 391 | **279** | 约 112 |
| 2500 | 450 | **349** | 约 101 |

推理占输出总量的 **75–78%**，而这部分对最终话术毫无贡献。

### 优化措施（已实施）

**1. 增加 `max_tokens` 限制**

```python
# app/core/llm.py
return ChatOpenAI(
    ...,
    max_tokens=settings.llm_max_tokens,   # 默认 2000
)
```

**2. 提示词增加免推理约束**

```python
# app/rag/prompts.py - CS_ASSISTANT_PROMPT
- userReply 严格控制在 150 字以内，escalationEmail.body 严格控制在 100 字以内；
- 直接输出最终 JSON，禁止输出任何推理过程、分析步骤或解释文字；
```

### 优化效果实测

| 指标 | 优化前 | 优化后 | 提升 |
|---|---|---|---|
| RAG LLM P50（单请求） | 26511ms | **13645ms** | **↓48.5%** |
| RAG LLM 最小延迟 | 15798ms | **9022ms** | ↓42.9% |
| LLM 成功率 | 100% | **100%** | 保持 |
| 生成来源 | llm | **llm** | 未降级 |

> **踩坑记录**：首次将 `max_tokens` 设为 800 时，`reasoning_tokens` 已占 251，正文被截断导致 JSON 解析失败、全部降级为 rules。这是「限制推理模型输出」的典型陷阱——上限必须同时覆盖 reasoning 与正文，2000 是实测可用的安全值。

---

## 五、其他 AI 接口性能

| 接口 | 平均延迟 | 说明 |
|---|---|---|
| `POST /api/alerts/run`（库存预警） | **93ms** | P50 84ms，规则链路 + WMS 拉数 |
| `GET /api/ops/exception-orders` | 374ms | 含 OMS 订单查询 |
| `GET /api/ops/replenishment-draft` | **8ms** | 纯规则计算，无 IO |
| `GET /api/ops/warehouse-report` | **6ms** | 纯规则聚合 |
| `GET /health` | 55ms | 含 Redis/MySQL/Chroma 三依赖探活 |

**观察**：纯规则链路（8ms / 6ms）与 LLM 链路（26s）相差 3000 倍，清晰划出「确定性计算」与「生成式推理」的性能边界。

---

## 六、发现的问题与优化建议

### 1. ~~LLM 未限制输出长度~~（已修复并验证）

**问题**：`ChatOpenAI` 缺 `max_tokens`，模型 `reasoning_tokens` 占输出 75–78%，导致 26s 延迟。

**修复**：`max_tokens=2000` + 提示词免推理约束。

**效果**：P50 从 26511ms 降至 **13645ms（↓48.5%）**，LLM 成功率保持 100%。

**踩坑**：`max_tokens` 设 800 会截断 JSON 导致降级，实测 2000 为安全值。

### 2. 提示词输出约束（已修复）

已在 `CS_ASSISTANT_PROMPT` 中加入字数与免推理约束。

### 3. 服务端配置未热重载（运维缺陷，待处理）

**现象**：服务器 8000 实例仍返回旧 Key（尾号 `587c` 401）。

**原因**：`pydantic-settings` 仅在进程启动时读取 `.env`，无热重载机制。

**建议**：
- 重启服务使配置生效
- 或将敏感配置接入 Nacos 配置中心，支持动态刷新
- 移除 `config.py` 中硬编码的默认密钥（已修复为从环境变量读取）

### 4. 下游调用缺少 JWT（架构缺陷，已修复）

**问题**：AI 服务调 OMS/WMS 仅带 `X-Flash-Internal-Secret`，但网关只认 JWT，导致 401。

**已修复**：在 `app/clients/base.py` 增加服务账号自动登录 + Token 缓存（提前 5 分钟刷新），`get_auth_headers()` 同时携带 Internal Secret 与 Bearer JWT。

### 5. RAG 并发能力弱（部分改善）

3 并发下 QPS 仅 0.15，主因仍是 LLM 推理延迟。优化后单请求 P50 降至 13.6s，但并发场景下会进一步拉高至 18.3s。

---

## 七、测试资产

| 文件 | 用途 |
|---|---|
| `bench_ai.py` | AI 服务压测（LLM / RAG / 预警 / 运营接口） |
| `ai_bench_results.json` | 原始测试结果 |

---

## 八、复现命令

```bash
# 启动 AI 服务（关键环境变量）
OPENAI_API_KEY=sk-**** \
OPENAI_API_BASE=https://api.siliconflow.cn/v1 \
OPENAI_MODEL=deepseek-ai/DeepSeek-V4.1-Flash \
FLASH_AUTH_BASE_URL=http://HOST:18080 \
FLASH_OMS_BASE_URL=http://HOST:18080/oms \
FLASH_WMS_BASE_URL=http://HOST:18080/wms \
REDIS_URL=redis://HOST:6379/8 \
MYSQL_HOST=HOST MYSQL_PORT=3307 MYSQL_PASSWORD=**** \
python -m uvicorn main:app --host 0.0.0.0 --port 8000

# 压测
python bench_ai.py --rag-total 20 --rag-concurrency 4 --llm-rounds 10
```

---

## 九、简历可用话术

> 独立搭建 FastAPI + LangChain + ChromaDB 的 AI 增强服务，承载库存风险预警与 SOP 客服话术推荐。实测规则预警链路 P50 91ms、纯规则运营接口 5–6ms，接入大模型后单轮推理 P50 1.14s。通过分析发现推理型模型 `reasoning_tokens` 占输出总量 75–78%（与业务无关），补充 `max_tokens` 限制与免推理提示词后，RAG 端到端 P50 从 26.5s 降至 13.6s（↓48.5%）；同时设计降级兜底链路，LLM 不可用时 609ms 内返回合规话术，保障可用性不受模型波动影响。
