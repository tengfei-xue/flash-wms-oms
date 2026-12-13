# Agent 写入与复核上线检查

1. 使用 MySQL 8，确认已建立 `ai_agent_action_log`。新库使用最新 `docker/mysql/wms_replenishment_task.sql`。已有补货表先单独执行 `docker/mysql/migrations/20261212_pending_replenishment.sql` 中的 SELECT，人工核对并处理重复待办后再执行 ALTER。不要对新表重复迁移。
2. 先部署 OMS、WMS，再部署 AI。支付与释放使用同一个数据库的时间和 30 分钟边界；支付入口将拒绝过期订单。确认网关转发 `X-Released-Qty`。未收到该头或无法确认本次写入的数量时，统计不推算件数；历史只有卡片数量的记录也不计入新口径。
3. 每分钟最多读取 30 个待复核动作。UNKNOWN 等待一分钟，EXECUTING 三分钟未更新视为可能中断。复核只读取业务记录，不重复写入。连续三次未确认转 MANUAL_REQUIRED。通过 `/api/agent/actions` 查看动作，按 actionId、订单号核对订单、预占、库存流水及 Redis；补货按任务表 trace_id 对应 actionId。业务目标已满足不等于可证明是该次调用产生的变更。
4. 历史 FAILED 不自动转 UNKNOWN；旧记录需单独排查。调度器不能替代 Redis 与数据库对账，也不会自动修复账实差异。

## 隔离环境断点验证

仅在本机一次性环境运行，服务和 AI 配置必须连接相同的 `_test` 库和隔离 Redis。准备一个以 `TEST-` 开头、超过 30 分钟、未支付、有 LOCKED 预占且无 UNLOCK 流水的订单。测试会真实释放，运行后不回滚，每轮更换订单。

在 `flash-ai-service` 下设置 `RUN_RELEASE_INTEGRATION=1`、`RELEASE_TEST_ORDER` 后执行 `python -m pytest -q tests/test_release_integration.py`。测试验证首轮 UNKNOWN、重试 SKIPPED，以及逐仓逐 SKU 的流水行数与变动量。运行后清除这两个环境变量。

## 2026-12-13 隔离验证记录

本机 MySQL 8.0.41 和 Redis 5.0.14 独立实例，临时 HTTP 适配器调用 Java `StockReleaseService`、MyBatis、Redisson 和库存 Lua。订单查询由适配器读测试库，登录为测试替身，未验证完整 OMS、认证或网关部署。

- 首次搭建适配器漏配时间填充器，流水插入失败，MySQL 事务回滚，Redis 可用量恢复到 9、8。补齐项目时间填充器后重新执行。
- TEST-1 写后回查断线返回 UNKNOWN，同单重试 SKIPPED。SKU1、SKU2 各一条 UNLOCK，分别回加 1、2 件；两者锁定量均为 0，MySQL 与 Redis 可用量均为 10。
- 手动推进待复核时间并运行复核后，两条 UNKNOWN 均确认目标已达成，流水仍为两条。复核成功不是原请求独立完成释放的证据，不据此追加释放量。
- 对旧版空补货表执行迁移后，同仓同 SKU 并发请求 20 次，创建 1 张任务，复用 19 次。
