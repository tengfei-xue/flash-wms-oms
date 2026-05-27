# Flash-WMS 服务完整实施计划

> **文档版本**：v1.0  
> **服务端口**：8083  
> **编制目的**：在「纵向推进、单服务做透」策略下，将 `flash-wms` 建设为可独立运行、可联调、可验收的完整仓储微服务。  
> **审查说明**：本文档为实施前方案，确认后可按阶段启动多 Agent 并行开发与主 Agent 验收。

---

## 1. 背景与目标

### 1.1 项目节奏（已对齐）

| 阶段 | 范围 | 说明 |
|------|------|------|
| **当前** | `flash-common` 骨架 + `mdm_*` 实体 | 保留 `Result`、`BaseEntity` 体系及 `com.flash.common.entity` 下主数据 PO；**不**在本阶段扩张 common 工具类，按需再补 |
| **当前主攻** | `flash-wms` 全量能力 | 主数据 CRUD + 库存三账 + Redis 原子预占 + 流水/快照/运维接口 |
| **下一步** | `flash-oms` 纵向打通 | 状态机在 `DELIVERING` 调 WMS `confirm`；取消调 `release`；下单调 `reserve/batch` |
| **更后** | `flash-auth` + common 增强 | 全链路 JWT / 网关；common 再沉淀跨域能力 |

### 1.2 WMS 服务目标（验收口径）

1. **功能完整**：与 WMS 相关的 `mdm_*` 五张表 + `wms_*` 四张表，均具备标准 CRUD（库存主表为业务 CRUD + 专用动作接口）。
2. **核心正确**：三账恒等式 `physical = available + locked`；Redis 与 MySQL 最终一致；批量预占 **全成功或全不扣**。
3. **可独立演示**：不依赖 OMS/auth，Postman/curl 可完成「建 SKU → 入库 → 批量预占 → 释放/确认出库 → 查流水/快照」。
4. **可联调**：契约稳定，供 OMS `WmsClient` 与 AI `GET /inventory/stats` 消费。
5. **代码可读**：关键分支、三账变动、Lua 约定均有**中文注释**。

### 1.3 对你三个决策的固化

| 决策 | 方案落地 |
|------|----------|
| `confirm` 挂在 **DELIVERING** | WMS 提供 `POST /inventory/confirm`；OMS 仅在订单进入 `DELIVERING` 时调用（骑手接单/已出库配送） |
| **删除** `/inventory/deduct` | 移除 Controller、DTO、`deduct()` 兼容方法；README 示例同步改 `reserve` |
| 第一版 **reserve/batch** | 新增 `lua/stock_reserve_batch.lua`；Java 传 SKU 列表，Redis 内 for 循环校验并扣减，失败则整体回滚 |

### 1.4 对现有代码的态度

- 已实现 3 个接口（`reserve`、`deduct`、`stats`）**允许推倒重做**，以本文档契约为准。
- 删除遗留：`domain/Inventory.java`、`StockDeductRequest`、单 SKU 旧 Lua 可演进或替换为 batch 专用脚本。
- `POST /inventory/reserve`（单笔）建议**保留**作为联调简便入口，内部可复用 batch 逻辑（单元素列表）。

---

## 2. 架构边界

```
┌─────────────────────────────────────────────────────────────┐
│  flash-wms (:8083)                                          │
│  ├─ controller   HTTP API（本阶段无鉴权）                    │
│  ├─ service      业务编排、事务、三账、幂等                  │
│  ├─ mapper       MyBatis-Plus                               │
│  ├─ entity       wms_* PO（com.flash.wms.entity）           │
│  ├─ dto / enums  请求响应、业务枚举                          │
│  ├─ lua          Redis 原子脚本                              │
│  └─ job          日终快照定时任务                            │
└───────────────────────────┬─────────────────────────────────┘
                            │ 依赖
┌───────────────────────────▼─────────────────────────────────┐
│  flash-common                                                 │
│  ├─ Result / ResultCode / 异常 / GlobalExceptionHandler      │
│  ├─ BaseEntity / LogicDeleteEntity / AuditEntity             │
│  └─ com.flash.common.entity.*  （mdm_*、sys_* 等 PO）        │
└───────────────────────────┬─────────────────────────────────┘
                            │
┌───────────────────────────▼─────────────────────────────────┐
│  MySQL flash_wms_oms  │  Redis  │  (后续) OMS / AI 调用方   │
└─────────────────────────────────────────────────────────────┘
```

**不在本服务实现**：JWT 鉴权、`sys_*` 用户权限 CRUD、OMS 订单状态机、AI 推理逻辑。

**本服务需要实现**：凡仓储运营人员或 OMS/AI 需要直接操作的 **mdm 主数据维护** 与 **wms 库存全生命周期**。

---

## 3. 数据域清单

### 3.1 主数据（实体在 common，Mapper/Service/API 在 wms）

| 表名 | 实体类 | WMS 职责 |
|------|--------|----------|
| `mdm_channel` | `MdmChannel` | 渠道字典 CRUD |
| `mdm_warehouse` | `MdmWarehouse` | 仓库 CRUD |
| `mdm_sku` | `MdmSku` | SKU CRUD |
| `mdm_supplier` | `MdmSupplier` | 供应商 CRUD |
| `mdm_sku_supplier` | `MdmSkuSupplier` | SKU-供应商关系 CRUD |

### 3.2 仓储核心（实体在 wms 模块）

| 表名 | 实体类 | 说明 |
|------|--------|------|
| `wms_inventory` | `WmsInventory` | 三账 + 乐观锁 `@Version` |
| `wms_inventory_reserve` | `WmsInventoryReserve` | 预占明细，`LOCKED/DEDUCTED/RELEASED` |
| `wms_inventory_flow` | `WmsInventoryFlow` | 不可变流水 |
| `wms_inventory_snapshot` | `WmsInventorySnapshot` | 日终快照 |

### 3.3 关键业务约束

- DB CHECK：`physical_qty = available_qty + locked_qty`。
- 对外主键语义：**库内用 `sku_id`，API/Redis 用 `sku_code`**。
- Redis Key：`flash:stock:{warehouseId}:{skuCode}`，值为 **可用库存**。
- 分布式锁：`flash:lock:stock:{warehouseId}:{skuCode}`（Redisson，保护非 Lua 的 DB 写路径）。

---

## 4. 完整 API 契约清单

统一响应：`Result<T>`。分页统一：`pageNum`、`pageSize`（默认 1/10）。  
本阶段 **所有接口免鉴权**。

### 4.1 主数据 MDM

#### 4.1.1 渠道 `MdmChannel`

| 方法 | 路径 | 说明 |
|------|------|------|
| POST | `/mdm/channels` | 新增 |
| PUT | `/mdm/channels/{id}` | 修改 |
| DELETE | `/mdm/channels/{id}` | 逻辑删除 |
| GET | `/mdm/channels/{id}` | 详情 |
| GET | `/mdm/channels` | 分页列表（可选 `channelCode`、`status`） |

#### 4.1.2 仓库 `MdmWarehouse`

| 方法 | 路径 | 说明 |
|------|------|------|
| POST | `/mdm/warehouses` | 新增 |
| PUT | `/mdm/warehouses/{id}` | 修改 |
| DELETE | `/mdm/warehouses/{id}` | 逻辑删除 |
| GET | `/mdm/warehouses/{id}` | 详情 |
| GET | `/mdm/warehouses` | 分页（`warehouseCode`、`city`、`status`） |
| GET | `/mdm/warehouses/all` | 下拉全量（仅启用） |

#### 4.1.3 商品 SKU `MdmSku`

| 方法 | 路径 | 说明 |
|------|------|------|
| POST | `/mdm/skus` | 新增（`sku_code` 唯一） |
| PUT | `/mdm/skus/{id}` | 修改 |
| DELETE | `/mdm/skus/{id}` | 逻辑删除 |
| GET | `/mdm/skus/{id}` | 详情 |
| GET | `/mdm/skus/code/{skuCode}` | 按编码查询 |
| GET | `/mdm/skus` | 分页（`skuCode`、`skuName`、`categoryCode`、`status`） |

#### 4.1.4 供应商 `MdmSupplier`

| 方法 | 路径 | 说明 |
|------|------|------|
| POST | `/mdm/suppliers` | 新增 |
| PUT | `/mdm/suppliers/{id}` | 修改 |
| DELETE | `/mdm/suppliers/{id}` | 逻辑删除 |
| GET | `/mdm/suppliers/{id}` | 详情 |
| GET | `/mdm/suppliers` | 分页 |

#### 4.1.5 SKU-供应商关系 `MdmSkuSupplier`

| 方法 | 路径 | 说明 |
|------|------|------|
| POST | `/mdm/sku-suppliers` | 绑定 |
| PUT | `/mdm/sku-suppliers/{id}` | 修改 |
| DELETE | `/mdm/sku-suppliers/{id}` | 解绑（逻辑删除） |
| GET | `/mdm/sku-suppliers` | 分页（`skuId`、`supplierId`） |
| GET | `/mdm/sku-suppliers/by-sku/{skuId}` | 某 SKU 全部供应商 |

---

### 4.2 库存主数据 `WmsInventory`

| 方法 | 路径 | 说明 |
|------|------|------|
| POST | `/inventory` | **初始化库存记录**（某仓某 SKU 建账，三账可均为 0） |
| PUT | `/inventory/{id}` | 修改安全库存等非账务字段（**禁止**直接改三账） |
| DELETE | `/inventory/{id}` | 逻辑删除（仅允许三账皆为 0） |
| GET | `/inventory/{id}` | 详情 |
| GET | `/inventory` | 分页（`warehouseId`、`skuCode`、低库存 `belowSafety`） |
| GET | `/inventory/query` | 快捷查询：`warehouseId` + `skuCode` |

---

### 4.3 库存业务动作（核心）

| 方法 | 路径 | 三账/Redis | 说明 |
|------|------|------------|------|
| POST | `/inventory/reserve` | available↓ locked↑ | 单笔预占（内部走 batch 单条） |
| POST | `/inventory/reserve/batch` | 同上，批量原子 | **核心**；见第 5 节 Lua |
| POST | `/inventory/release` | locked↓ available↑ | 按 `orderNo` 释放未出库预占 |
| POST | `/inventory/confirm` | locked↓ physical↓ | **DELIVERING 出库确认**；`reserve→DEDUCTED` |
| POST | `/inventory/inbound` | physical↑ available↑ | 采购/调拨入库 |
| POST | `/inventory/adjust` | 按类型调整 | 盘点盈亏；必须 `reason` |
| ~~POST~~ | ~~`/inventory/deduct`~~ | — | **已删除，不得保留** |

#### 4.3.1 请求体规范（摘要）

**批量预占 `POST /inventory/reserve/batch`**

```json
{
  "warehouseId": 1,
  "orderNo": "ORD202505240001",
  "orderId": 10001,
  "lines": [
    { "skuCode": "SKU001", "quantity": 2, "orderItemId": 20001 },
    { "skuCode": "SKU002", "quantity": 1, "orderItemId": 20002 }
  ],
  "idempotencyKey": "可选，建议 OMS 传 orderNo"
}
```

**释放 `POST /inventory/release`**

```json
{
  "orderNo": "ORD202505240001",
  "reason": "ORDER_CANCELLED"
}
```

**确认出库 `POST /inventory/confirm`**

```json
{
  "orderNo": "ORD202505240001",
  "warehouseId": 1,
  "operatorId": 0,
  "remark": "DELIVERING 骑手配送出库"
}
```

> 说明：confirm 以 `orderNo` 定位该单下所有 `LOCKED` 预占行；与 OMS `DELIVERING` 一一对应。

**入库 `POST /inventory/inbound`**

```json
{
  "warehouseId": 1,
  "skuCode": "SKU001",
  "quantity": 100,
  "bizNo": "IN20250524001",
  "remark": "采购入库"
}
```

**调整 `POST /inventory/adjust`**

```json
{
  "warehouseId": 1,
  "skuCode": "SKU001",
  "adjustAvailable": -5,
  "adjustPhysical": -5,
  "adjustLocked": 0,
  "bizNo": "ADJ20250524001",
  "reason": "盘点盘亏"
}
```

---

### 4.4 预占 / 流水 / 快照（查询与运维）

| 方法 | 路径 | 说明 |
|------|------|------|
| GET | `/inventory/reserve/order/{orderNo}` | 订单预占明细列表 |
| GET | `/inventory/reserve` | 预占分页（`reserveStatus`、`warehouseId`） |
| GET | `/inventory/flows` | 流水分页（`warehouseId`、`skuCode`、`bizType`、时间范围） |
| GET | `/inventory/flows/{flowNo}` | 单笔流水 |
| GET | `/inventory/stats` | 全仓库存概览（AI 预警用，含 Redis 可用量、周转） |
| GET | `/inventory/snapshots` | 快照分页（`snapshotDate`、`warehouseId`） |
| POST | `/inventory/snapshots/trigger` | 手动触发快照（参数 `date`，默认昨日） |
| POST | `/inventory/redis/sync` | 全量或指定仓 SKU：DB available → Redis |
| POST | `/inventory/redis/sync/{warehouseId}/{skuCode}` | 单 SKU 同步 |

---

### 4.5 接口统计

| 分类 | 数量（约） |
|------|------------|
| MDM CRUD | 25+ |
| 库存 CRUD + 业务动作 | 18+ |
| 查询/运维 | 8+ |
| **合计** | **50+ HTTP 接口** |

---

## 5. 核心业务与 Redis 设计

### 5.1 库存状态机（单 SKU）

```
                    inbound
         ┌──────────────────────────┐
         ▼                          │
    [Available] ──reserve/batch──► [Locked]
         ▲                          │
         │ release                  │ confirm (DELIVERING)
         └──────────────────────────┼──────────────► physical↓
                                    │                locked↓
```

### 5.2 批量预占 Lua 脚本（`stock_reserve_batch.lua`）

**设计要点**：

1. **KEYS**：`N` 个 stockKey，按 lines 顺序传入。  
2. **ARGV**：`[qty1, qty2, ..., qtyN]` 或与 KEYS 同序的扁平数组。  
3. **算法**：  
   - 第一遍 for：读取每个 key 当前值，校验 `stock >= qty`，任一不足则 **return -1**（不写入）。  
   - 第二遍 for：全部通过后 `DECRBY` 扣减。  
   - return 0 表示成功（或返回剩余库存 JSON 字符串，由 Java 解析）。  
4. **失败回滚**：Lua 单线程原子执行，第一遍失败时不进入第二遍，天然满足 **A（原子性）**。  
5. **Java 侧**：Lua 成功后再开 DB 事务写 MySQL；若 DB 失败，需 **补偿回滚 Redis**（反向 INCRBY 或调用 `sync`），并在代码注释中说明补偿策略。

**单笔 `reserve`**：构造 `lines.size()==1` 调用同一套 `StockReserveService.batchReserve()`。

### 5.3 DB 事务编排（批量预占）

```
1. 校验 orderNo 幂等（已存在 LOCKED 预占则拒绝或返回已有结果）
2. 校验 SKU 存在、库存记录存在、available 足够
3. 执行 batch Lua（Redis）
4. @Transactional:
   - 更新 wms_inventory 每行三账
   - 插入 wms_inventory_reserve 每行
   - 插入 wms_inventory_flow（bizType=LOCK）
5. 任一步失败 → 回滚 DB + Redis 补偿
```

### 5.4 release（订单取消）

- 查询 `order_no` 且 `reserve_status=LOCKED` 的记录。  
- 每条：locked↓ available↑；Redis INCRBY；flow `UNLOCK`；状态 `RELEASED`。  
- 若无 LOCKED 记录：返回业务码「无预占可释放」或幂等成功（需文档约定，建议幂等成功）。

### 5.5 confirm（DELIVERING 出库）

- 查询该单 `LOCKED` 预占。  
- 每条：`locked_qty -= reserve_qty`，`physical_qty -= reserve_qty`（available 不变）；flow `OUTBOUND`；`DEDUCTED`。  
- **不**再扣 Redis available（预占时已扣）；confirm 阶段 **仅减 Redis 无操作或按设计减 physical 影子键**——当前 Redis 存的是 available，预占已减，confirm 只动 DB physical/locked。  
- 更新 `last_outbound_time`。

### 5.6 幂等策略

| 接口 | 幂等键建议 |
|------|------------|
| reserve/batch | `orderNo` 唯一（DB uk 或业务校验） |
| release | `orderNo` |
| confirm | `orderNo`（已 DEDUCTED 则返回成功） |
| inbound/adjust | `bizNo` + `bizType` |

---

## 6. 代码结构规划（目标包）

```
com.flash.wms
├── FlashWmsApplication.java          # @EnableScheduling
├── config
│   ├── RedisScriptConfig.java
│   ├── MybatisMetaObjectHandler.java
│   └── (可选) OpenApiConfig.java
├── controller
│   ├── mdm
│   │   ├── MdmChannelController.java
│   │   ├── MdmWarehouseController.java
│   │   ├── MdmSkuController.java
│   │   ├── MdmSupplierController.java
│   │   └── MdmSkuSupplierController.java
│   └── inventory
│       ├── InventoryController.java       # CRUD + query
│       ├── InventoryOpsController.java      # reserve/release/confirm/inbound/adjust
│       ├── InventoryReserveController.java  # 预占查询
│       ├── InventoryFlowController.java
│       └── InventorySnapshotController.java
├── service
│   ├── mdm/          # 五个 *Service
│   └── inventory/    # InventoryService, StockReserveService, StockReleaseService,
│                     # StockConfirmService, InventoryFlowService, SnapshotService, RedisStockService
├── mapper
│   ├── mdm/          # 五个 Mapper
│   └── inventory/    # 四个 Mapper
├── entity/           # 仅 wms_* 四个实体
├── dto/
│   ├── mdm/          # Create/Update/Query/VO
│   └── inventory/
├── enums/
│   ├── ReserveStatus.java
│   ├── FlowBizType.java
│   └── AdjustType.java
├── job/
│   └── InventorySnapshotJob.java
└── resources
    └── lua/
        ├── stock_reserve_batch.lua
        └── stock_release_batch.lua   # 可选：批量释放 Lua
```

**删除清单**：

- `com.flash.wms.domain.Inventory`
- `StockDeductRequest.java`
- `InventoryController` 中 `deduct` 方法及 `InventoryService.deduct()`

---

## 7. 分阶段实施计划（详细任务）

### 阶段 W0：基线整理（0.5 天）

| 序号 | 任务 | 产出 |
|------|------|------|
| W0-1 | 删除 deduct 相关代码与 README 旧示例 | 编译通过 |
| W0-2 | 删除 `domain/Inventory.java` | 无冗余 PO |
| W0-3 | 统一 `application.yml` 注释；确认 DB/Redis 连接 | 可启动 |
| W0-4 | 补充 `ResultCode`（如 `DUPLICATE_REQUEST`、`RESERVE_NOT_FOUND`）按需 | common 最小增量 |

**验收**：`mvn -pl flash-wms clean compile`

---

### 阶段 W1：MDM 全量 CRUD（2 天）

| 序号 | 任务 | 说明 |
|------|------|------|
| W1-1 | 五张 mdm 表 Mapper（继承 `BaseMapper`） | 放在 `mapper.mdm` |
| W1-2 | 五套 Service：校验唯一键、逻辑删除 | 中文注释写清业务规则 |
| W1-3 | 五套 Controller + DTO（Create/Update/PageQuery/VO） | 参数校验 `@Valid` |
| W1-4 | 删除仓库/SKU 前检查是否有关联库存 | 防误删 |
| W1-5 | 编写 `docs/wms-api-mdm.http` 或 Postman 集合 | 人工回归 |

**验收**：五类资源均可 Postman 走通增删改查分页；违反唯一约束返回 400。

---

### 阶段 W2：库存主数据 CRUD（1 天）

| 序号 | 任务 | 说明 |
|------|------|------|
| W2-1 | `InventoryController` CRUD + 分页 + query | 禁止 PUT 直接改三账 |
| W2-2 | 创建库存时校验 `warehouseId`、`skuId` 存在 | 自动冗余 `sku_code` |
| W2-3 | 初始化 Redis：`RedisStockService.syncOne` | 与 DB available 一致 |

**验收**：新建 SKU 并 `POST /inventory` 建账后，Redis key 存在且值正确。

---

### 阶段 W3：批量预占核心（3 天）— **最高优先级**

| 序号 | 任务 | 说明 |
|------|------|------|
| W3-1 | 编写 `stock_reserve_batch.lua` + 单元测试（Redis 或嵌入式） | 覆盖：全成功、单项不足、空列表 |
| W3-2 | `StockReserveService.batchReserve()` | DB 事务 + 补偿 |
| W3-3 | `POST /reserve`、`POST /reserve/batch` | 统一入口 |
| W3-4 | `orderNo` 幂等 | 重复预占返回明确结果 |
| W3-5 | 并发压测脚本（可选 JMeter） | 同 SKU 无超卖 |

**验收**：

- 两 SKU 同时预占，一个不足则 **两个 Redis key 均不变**。  
- 成功后 DB：`available↓`、`locked↑`，`wms_inventory_reserve` 行数 = lines 数，flow 有 LOCK。

---

### 阶段 W4：释放与确认出库（2 天）

| 序号 | 任务 | 说明 |
|------|------|------|
| W4-1 | `StockReleaseService` | 按 orderNo |
| W4-2 | `StockConfirmService` | DELIVERING 语义；更新 physical |
| W4-3 | 接口 `release`、`confirm` | 幂等 |
| W4-4 | 文档注明 OMS 调用时机 | 写入 `docs/OMS_WMS_CONTRACT.md`（可后补） |

**验收**：

- reserve → release：三账恢复，reserve `RELEASED`。  
- reserve → confirm：physical 减少，locked 归零，reserve `DEDUCTED`。

---

### 阶段 W5：入库、调整、流水（1.5 天）

| 序号 | 任务 | 说明 |
|------|------|------|
| W5-1 | `inbound`、`adjust` | flow 记录完整 before/after |
| W5-2 | `InventoryFlowController` 分页查询 | |
| W5-3 | `InventoryReserveController` | 按订单/分页查预占 |

**验收**：入库后三账增加；调整后 CHECK 约束仍成立；流水可追溯到 `bizNo`。

---

### 阶段 W6：快照、统计、Redis 运维（1 天）

| 序号 | 任务 | 说明 |
|------|------|------|
| W6-1 | 重构 `generateDailySnapshot`：销量来自流水汇总，去掉硬编码 | |
| W6-2 | `GET /stats` 对齐 AI 字段契约 | 与 `flash-ai-service` 对齐 |
| W6-3 | `snapshots/trigger`、`redis/sync` | |
| W6-4 | 保留并完善 `InventorySnapshotJob` cron | |

**验收**：手动 trigger 后 `wms_inventory_snapshot` 有数据；stats 返回真实字段。

---

### 阶段 W7：测试、文档、主 Agent 总验收（1.5 天）

| 序号 | 任务 | 说明 |
|------|------|------|
| W7-1 | `docs/WMS_API_TEST.md` 全链路 curl 用例 | 从建 MDM 到 confirm |
| W7-2 | Service 层关键路径单测（Mock Mapper + Redis） | 至少 reserve/release/confirm |
| W7-3 | `mvn clean compile` + 启动冒烟 | |
| W7-4 | 主 Agent 对照本文档 **验收检查表**（第 9 节） | 不达标则返工 |

**总工期估算**：约 **12～14 人日**（多 Agent 并行可压缩日历时间至 5～7 天）。

---

## 8. 多 Agent 协作方案

### 8.1 角色划分

| Agent | 代号 | 负责范围 | 禁止越界 |
|-------|------|----------|----------|
| **主 Agent** | MA | 拆任务、代码审查、编译验收、业务逻辑走查、返工决策 | 不代替写大段业务代码（除非子 Agent 阻塞） |
| 子 Agent A | SA-MDM | 阶段 W1 全部 mdm CRUD | 不修改 inventory Lua |
| 子 Agent B | SA-CORE | 阶段 W3～W4 reserve/release/confirm + Lua | 不修改 mdm 包 |
| 子 Agent C | SA-OPS | 阶段 W2、W5～W6 CRUD/入库/流水/快照/stats | 不改 batch Lua 核心逻辑 |
| 子 Agent D | SA-QA | 测试用例、http 脚本、README 片段 | 不擅自改业务规则 |

### 8.2 主 Agent 监督流程

```
MA 下发任务书（含接口路径、DTO 字段、三账规则）
    → 子 Agent 提交 PR 式变更摘要
    → MA 执行：compile / 静态走查 / 对照第 4 节契约
    → 不通过：书面返工清单（精确到类名与方法）
    → 通过：合并标记阶段完成
```

### 8.3 返工触发条件（硬性）

1. 破坏三账恒等式或绕过 CHECK 约束的更新方式。  
2. 批量预占非原子（部分 SKU 扣减成功）。  
3. 缺少中文注释的关键 Service 方法（reserve/release/confirm/Lua 调用处）。  
4. 保留 `/inventory/deduct` 或对外文档仍引用它。  
5. MDM 缺 CRUD 任一标准动作。  
6. `mvn clean compile` 失败。

### 8.4 协作顺序（依赖）

```
W0 → W1 (SA-MDM) 与 W2 (SA-OPS) 可并行
     → W3 (SA-CORE) 依赖 W2
     → W4 (SA-CORE) 依赖 W3
     → W5 (SA-OPS) 依赖 W3
     → W6 (SA-OPS) 依赖 W5
     → W7 (SA-QA + MA 总验收)
```

---

## 9. 总验收检查表（主 Agent 用）

### 9.1 功能

- [ ] 五类 MDM 资源：增删改查分页全部可用  
- [ ] 库存主表 CRUD；禁止接口直接改三账  
- [ ] `reserve/batch` 原子；`reserve` 单笔可用  
- [ ] `release`、`confirm` 幂等且符合 DELIVERING 语义  
- [ ] `inbound`、`adjust` 有流水  
- [ ] 预占/流水/快照可查询  
- [ ] `stats` 满足 AI 消费  
- [ ] `redis/sync`、快照 Job/手动 trigger 正常  
- [ ] **无** `/inventory/deduct`

### 9.2 质量

- [ ] 核心 Service 方法有中文注释（业务意图 + 三账变化）  
- [ ] 异常使用 `BusinessException` + `ResultCode`  
- [ ] 无硬编码假销量（stats/snapshot）  
- [ ] `mvn clean compile -DskipTests` 通过  

### 9.3 文档

- [ ] 本文档与实现契约一致  
- [ ] `WMS_API_TEST.md` 全链路可执行  

---

## 10. 与 OMS 的联调契约（预告，WMS 完成后）

| OMS 时机 | WMS 接口 |
|----------|----------|
| 订单创建/支付后（现有逻辑可调） | `POST /inventory/reserve/batch` |
| 订单 **CANCELLED** | `POST /inventory/release` |
| 订单 **DELIVERING** | `POST /inventory/confirm` |

OMS 改造不在本阶段 WMS 任务内，但 WMS 接口须先按上表实现并自测通过。

---

## 11. 风险与对策

| 风险 | 对策 |
|------|------|
| Lua 成功、DB 失败导致 Redis/DB 不一致 | 明确补偿：`incrAvailableBatch` + 告警日志；提供 `redis/sync` 修复 |
| 乐观锁冲突 | `@Version` 重试 3 次或返回「库存更新冲突」 |
| 删除 SKU 仍有库存 | Service 层拦截 |
| common 实体与 WMS Mapper 字段不一致 | 以 `init.sql` 为单一真相源 |

---

## 12. 交付物清单

| 交付物 | 路径 |
|--------|------|
| 本计划 | `docs/WMS_SERVICE_PLAN.md` |
| API 手工测试 | `docs/WMS_API_TEST.md`（阶段 W7） |
| OMS 联调说明 | `docs/OMS_WMS_CONTRACT.md`（W4 后） |
| Lua 脚本 | `flash-wms/src/main/resources/lua/*.lua` |
| 可运行服务 | `flash-wms` Spring Boot 应用 |

---

## 13. 审查确认项（请你勾选）

- [ ] MDM 五张表 CRUD 范围是否满足？是否需要 `sys_*` 也挂在 WMS？  
  关于 MDM 范围：当前的 5 张主数据表 CRUD 范围完全满足首期需求。sys_*（用户权限）绝对不要挂在 WMS 模块，WMS 只管仓储和商品主数据，权限等后续在 flash-auth 中统一处理。
- [ ] 库存主表 `POST/PUT/DELETE` 权限规则是否同意（禁止直接改三账）？  
  完全同意！严禁直接通过 POST/PUT/DELETE 接口修改三账余额，所有三账变动必须通过业务动作（预占、释放、出库、入库、盘点）来驱动并强制记录流水。
- [ ] `confirm` 仅按 `orderNo` 整单确认，是否需要支持部分行确认？  
  第一版首期仅按 orderNo 整单确认出库即可。即时零售（外卖/前置仓）时效极快，通常是整单打包骑手一次性带走，不需要支持复杂的拆单/部分行确认出库，以此来降低首期复杂度。
- [ ] 单笔 `POST /inventory/reserve` 是否保留？  
  保留单笔 POST /inventory/reserve 接口。但在实现时，内部直接将单笔 SKU 包装成一个 List 去复用 batch 的核心业务逻辑，确保两套接口底层走同一套 Lua 脚本。
- [ ] 阶段工期 12～14 人日是否可接受？确认后 MA 将按 **W0→W7** 调度子 Agent 实施。
  工期完全接受。接下来按照多 Agent 协作方案，由你作为主 Agent (MA) 全程统筹监督和验收。

---

*文档结束。审查通过后，主 Agent 将从阶段 W0 开始执行，并按第 8 节进行全程监督与验收。*
