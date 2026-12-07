# WMS 库存预占压测指南（JMeter）

## 你应该压哪个接口？

**主压测（简历最有用）：**

| 项 | 值 |
|----|-----|
| 接口 | `POST /wms/inventory/reserve/batch` |
| 经网关 | `http://10.104.0.111:18080/wms/inventory/reserve/batch` |
| 为何选它 | 覆盖 Redis Lua 批量扣减 + Redisson 同仓锁 + MySQL 三账落账，直接验证「无超卖」 |
| 鉴权 | 先 `POST /auth/login` 拿 JWT，Header：`Authorization: Bearer {token}`，需 `wms:inventory:write`（种子账号 `admin/admin123` 具备） |

**不要优先压这些：**

| 接口 | 原因 |
|------|------|
| OMS 创建订单 | 异步 MQ，超卖结论要等消费+预占，难在 JMeter 里当场断言 |
| `/inventory` 分页查询 | CRUD，无并发技术点 |
| AI `/api/rag/suggest` | 依赖 LLM，RT 不稳定，不适合证明库存正确性 |

**可选第二轮（吞吐，非正确性）：** 把库存调大（如 100000），提高线程/循环，看 Aggregate Report 的 Throughput / Average / 90% Line。本机数字仅作文案参考，注明「本机/测试环境」。

---

## 推荐场景：超卖正确性压测

| 参数 | 建议值 | 含义 |
|------|--------|------|
| 初始 available | **100** | `prepare_oversell.sql` 写入 |
| 线程数 | **200** | 同时抢 |
| 每线程循环 | **1** | 只打一轮，避免幂等干扰结论 |
| 每请求 qty | **1** | 每单扣 1 |
| orderNo | **全局唯一** | 脚本用 `PT` + UUID；重复 orderNo 会走幂等，假「成功」 |

**期望结果：**

- HTTP 200 的业务成功（`code=200`）≈ **100** 次  
- 库存不足（`code=1001`）≈ **100** 次  
- MySQL：`available≈0`，`locked≈100`，`physical=100`，三账平衡  
- Redis：`GET flash:stock:1:SKU001` ≈ `0`  
- **绝不允许** `locked > 100` 或 `available < 0`

---

## 环境准备

1. 启动 Nacos、MySQL、Redis、RabbitMQ（按你现有方式）  
2. 启动 Gateway(8080)、Auth、WMS（OMS 本场景可不参与）  
3. 确认种子数据：仓库 `1`、`SKU001` 存在（`docker/mysql/init.sql`）  
4. 安装 [JMeter 5.5+](https://jmeter.apache.org/)（需本机 JDK）

---

## 操作步骤（按顺序）

### 1. 重置 MySQL 库存

```bash
mysql -u root -p flash_wms_oms < docs/perf/prepare_oversell.sql
```

Windows PowerShell 示例：

```powershell
Get-Content docs\perf\prepare_oversell.sql -Raw | mysql -u root -p flash_wms_oms
```

确认查询结果：`available_qty=100, locked_qty=0, physical_qty=100`。

### 2. 登录拿 Token（可选手工验证）

```bash
curl -s -X POST http://localhost:8080/auth/login ^
  -H "Content-Type: application/json" ^
  -d "{\"username\":\"admin\",\"password\":\"admin123\"}"
```

记下 `data.token`。
eyJhbGciOiJIUzM4NCJ9.eyJzdWIiOiJhZG1pbiIsInVpZCI6MSwicm9sZXMiOiJBRE1JTiIsInBlcm1zIjoic3lzOnVzZXI6cmVhZCxzeXM6dXNlcjp3cml0ZSxzeXM6cm9sZTpyZWFkLHN5czpyb2xlOndyaXRlLHN5czpwZXJtaXNzaW9uOnJlYWQsc3lzOnBlcm1pc3Npb246YXNzaWduLG9tczpvcmRlcjpyZWFkLG9tczpvcmRlcjp3cml0ZSx3bXM6aW52ZW50b3J5OnJlYWQsd21zOmludmVudG9yeTp3cml0ZSxtZG06cmVhZCxtZG06d3JpdGUsc3lzOnVzZXItcm9sZTphc3NpZ24sYWRtaW46YWk6cmVhZCIsImlhdCI6MTc4OTE4MDg2NywiZXhwIjoxNzg5MjY3MjY3fQ.iHlpyoxYeKFOZMpmB96sa5gHxiL1EBX57XkEAZFEi3fllLtLywFSWhcZZmsro310

### 3. 把 Redis 可用库存刷成与 DB 一致（必做）

改库存后若不同步 Redis，Lua 会按旧值裁决，压测结论作废。

```bash
curl -s -X POST http://localhost:8080/wms/inventory/redis/sync/1/SKU001 ^
  -H "Authorization: Bearer 你的token"
```

或全量：

```bash
curl -s -X POST http://localhost:8080/wms/inventory/redis/sync ^
  -H "Authorization: Bearer 你的token"
```

用 redis-cli 确认：

```text
GET flash:stock:1:SKU001
→ "100"
```

### 4. 打开 JMeter 脚本

文件：`docs/perf/wms-reserve-batch-oversell.jmx`

1. 启动 JMeter GUI：`jmeter.bat`（Windows）或 `jmeter`  
2. File → Open → 选中上述 jmx  
3. 检查「用户定义的变量」：

| 变量 | 默认 | 说明 |
|------|------|------|
| `BASE_HOST` | `localhost` | 网关主机 |
| `BASE_PORT` | `8080` | 网关端口 |
| `USERNAME` | `admin` | |
| `PASSWORD` | `admin123` | |
| `WAREHOUSE_ID` | `1` | |
| `SKU_CODE` | `SKU001` | |
| `QTY` | `1` | |
| 线程数 / Ramp-Up | 200 / 1 | 在线程组「1-并发预占200线程」里改 |

### 5. 跑压测

**GUI（第一次建议）：**

1. 打开「查看结果树」「聚合报告」（脚本已带）  
2. 点绿色启动  
3. Setup 线程会先登录写入 `${TOKEN}`，再 200 线程打预占  

**非 GUI（正式出数，更准）：**

```bash
jmeter -n -t docs/perf/wms-reserve-batch-oversell.jmx -l docs/perf/result.jtl -e -o docs/perf/report
```

报告在 `docs/perf/report/index.html`。

### 6. 在 JMeter 里怎么数成功/失败

脚本已加：

- `断言-HTTP200`：传输层成功  
- `断言-业务码合法`：响应体 `code` 为 `200` 或 `1001`（库存不足也算「压测预期内」）  

在「聚合报告」看总样本；在「查看结果树」用搜索/过滤数：

- 成功预占：响应含 `"code":200`  
- 库存不足：响应含 `"code":1001`  

或对 `result.jtl` 粗算（PowerShell）：

```powershell
$lines = Get-Content docs\perf\result.jtl
($lines | Select-String '"code":200').Count
($lines | Select-String '"code":1001').Count
```

（jtl 默认未必含响应体；若未勾选「保存响应数据」，请用 GUI 结果树人工抽样，或依赖下面 SQL 核对——**SQL 才是超卖的最终判据**。）

### 7. MySQL / Redis 最终核对（必做）

```bash
mysql -u root -p flash_wms_oms < docs/perf/verify_oversell.sql
```

```text
redis-cli GET flash:stock:1:SKU001
```

判定标准见上文「期望结果」。

### 8. 清理（可选）

再次执行 `prepare_oversell.sql`，或对 `PT%` 预占单逐单调 `POST /wms/inventory/release`（body: `{"orderNo":"...","reason":"perf cleanup"}`）。

---

## 请求体示例（与代码契约一致）

```json
{
  "warehouseId": 1,
  "orderNo": "PT-唯一号",
  "orderId": 0,
  "lines": [
    { "skuCode": "SKU001", "quantity": 1 }
  ]
}
```

对应类：`StockReserveBatchRequest` / `ReserveLineItem`。

---

## 面试怎么讲（有结果之后）

正确性优先，例如：

> 对 `POST /inventory/reserve/batch` 做同仓同 SKU 并发压测：初始可用 100，200 线程各预占 1。业务成功约 100、库存不足约 100；压后 MySQL 三账平衡且 locked=100、Redis 可用为 0，验证 Lua + 同仓锁方案下无超卖。

若另有吞吐数据，可补一句「本机环境下 Aggregate Report Throughput 约 X/sec，Average RT 约 Y ms」，并标明环境。

---

## 常见失败排查

| 现象 | 排查 |
|------|------|
| 全是 401 | Token 未写入 / 登录失败；看 Setup 采样器响应 |
| 全是 403 | 账号无 `wms:inventory:write`；用种子 `admin` |
| 成功远大于 100 | Redis 未 sync，仍按旧库存扣；重做步骤 1～3 |
| 几乎全失败 | 库存本来就不是 100；或 SKU/仓不存在 |
| 大量 500「预占繁忙」 | 锁等待过短或机器过慢；可把 `RAMP_UP` 调到 2～5 再试，或略降线程数 |

---

## 文件清单

| 文件 | 作用 |
|------|------|
| `wms-reserve-batch-oversell.jmx` | JMeter 计划：登录 + 200 并发预占 |
| `prepare_oversell.sql` | 压前重置库存 |
| `verify_oversell.sql` | 压后账实核对 |
| `README.md` | 本文 |
