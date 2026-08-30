# flash-wms-oms

> 即时零售订单与仓储协同平台 —— 分布式 OMS / WMS + AI 增强后端

[Java](https://openjdk.org/)
[Spring Boot](https://spring.io/projects/spring-boot)
[Spring Cloud](https://spring.io/projects/spring-cloud)
[License: MIT](./LICENSE)

面向即时零售 / 前置仓场景的后端工程：订单异步履约、库存三账与 Redis Lua 预占、RBAC 权限，以及库存预警 Agent 与 SOP RAG 客服助手。接口通过 Gateway / Apifox / OpenAPI 验收。

---

## 📖 项目简介

`flash-wms-oms` 解决即时零售履约里最难啃的一段链路：**多渠道下单 → 仓内库存预占 → 拣打包配送 → 取消释放**，并在微服务边界上把鉴权、主数据、仓储、订单拆开。

业务上覆盖美团 / 饿了么 / 京东 / 自营等渠道主数据模型，技术上用状态机约束订单流转，用 Redis + MySQL 双写保证高并发预占一致性，用 RabbitMQ 削峰落库。旁路的 `flash-ai-service`负责库存风险预警与基于 SOP 知识库的客服话术推荐。

适合作为 Java 微服务作品集项目：可本地联调，也可按「自备中间件 + Docker 业务栈 + Nginx 反代 Gateway」部署到服务器。

---

## ✨ 核心功能

### 订单（OMS）

- 创建订单（Redis 幂等键 + RabbitMQ 异步落库）
- 状态机动作：支付、分仓、拣货、打包、出库配送、签收、取消
- 下单后 Feign 调用 WMS 批量预占；配送前出库确认；取消释放预占
- WMS 预占 / 出库超时等异常态与自愈重试

### 仓储库存（WMS）

- 库存三账：物理 / 可用 / 锁定，创建时强制平衡
- 预占、批量预占、释放、出库确认、入库、库存调整
- 预占单 / 库存流水 / 日终快照查询与触发
- Redis 可用库存同步与查询统计

### AI 增强

- 定时库存预警（规则 + 可选 LLM），历史落库，Webhook 推送
- SOP 向量检索（Chroma）+ 客服话术推荐
- 运营辅助：异常订单、补货草稿、仓报
- WebSocket 客服辅助通道
- Admin 侧只读代理与 Webhook 接收

---

## 🛠️ 技术栈


| 技术                        | 版本              | 用途                                             |
| ------------------------- | --------------- | ---------------------------------------------- |
| Java                      | 17              | 后端主语言                                          |
| Spring Boot               | 3.2.5           | 微服务基础框架                                        |
| Spring Cloud              | 2023.0.1        | Gateway / OpenFeign / LoadBalancer / Bootstrap |
| Spring Cloud Alibaba      | 2023.0.1.0      | Nacos 注册与配置                                    |
| Spring Security           | （Boot 管理）       | 认证鉴权                                           |
| JJWT                      | 0.12.5          | JWT 签发与校验（HS256）                               |
| MyBatis-Plus              | 3.5.6           | 持久层                                            |
| MySQL                     | 8.x（建议）         | 业务库 `flash_wms_oms`                            |
|                                                                                           
| Redis                     | 建议 6+           | 库存缓存、幂等、黑名单、限流                                 |
| Redisson                  | 3.27.2          | 库存批操作分布式锁                                      |
| RabbitMQ                  | 建议 3.x          | 订单创建异步流水线                                      |
                             |
| FastAPI / Uvicorn         | requirements 约束 | AI 服务                                          |
| LangChain + OpenAI 兼容 API | —               | LLM 调用                                         |



---

## 🏗️ 系统架构

网关路径（Nacos `gateway.json`）：


| 对外路径                                  | 下游                                    |
| ------------------------------------- | ------------------------------------- |
| `/auth/**`                            | flash-auth-server                     |
| `/oms/orders/**`                      | flash-oms（StripPrefix → `/orders/**`） |
| `/wms/inventory/**`                   | flash-wms（→ `/inventory/**`）          |
| `/admin/**`                           | flash-admin          |
| `/ai/health`、`/ai/api/**`、`/ai/ws/**` | flash-ai-service                      |


---

## 📂 项目结构

```text
flash-wms-oms/
├── pom.xml                      # 父 POM（Java 模块聚合）
├── flash-common/                # 统一 Result、异常、MQ 审计、API DTO / Feign / PO
├── flash-auth/                  # auth-client + auth-server（JWT / RBAC）
├── flash-oms/                   # 订单、状态机、RabbitMQ
├── flash-wms/                   # 库存三账、Redis Lua、Redisson
├── flash-admin/                 # MDM + SYS + AI 代理
├── flash-gateway/               # 路由 + 边界 JWT 验签
├── flash-ai-service/            # Python AI（不在 Maven modules 内）
├── docker/
│   ├── Dockerfile               # Java 共用运行镜像
│   └── mysql/init.sql           # 建库建表 + 种子数据
├── docker-compose/
│   ├── docker-compose.yml       # 业务栈（不含中间件）
│   └── common.env               # Nacos 连接等环境变量
└── docs/
    └── SMS_AUTH_PLAN.md         # 短信登录规划（未实现）
```

---

## 🔥 核心业务流程

### 1. 异步下单与库存预占

接口先快速回「已受理」，落库和锁库存在后台做；锁失败则取消或进异常态，可再试。

```text
  客户端提交创建订单
           │
           ▼
  ┌─ Redis 幂等判断 ─────────────────────┐
  │  已有单号 ──► 直接返回该订单号            │
  │  处理中   ──► 提示请勿重复提交            │
  │  首次     ──► 往下走                     │
  └──────────────────────────────────────┘
           │
           ▼
  发 RabbitMQ 消息，接口立刻返回「已受理」
           │
           ▼
  消费者收到消息
           │
           ▼
  短事务落库：订单头 + 行 + 配送 + 状态日志
           │
           ▼
  调用 WMS 批量预占
           │
           ├─► Redis Lua 扣「可用库存」
           └─► MySQL：可用 → 锁定，并写流水
           │
           ▼
  ┌─ 预占结果 ───────────────────────────┐
  │  成功     ──► 订单保持「待支付」          │
  │  库存不足 ──► 自动取消订单                │
  │  超时未知 ──► 标记 WMS 异常，可稍后重试    │
  └──────────────────────────────────────┘
```

步骤对应：

1. 用 `idempotentKey` 防重复点单。  
2. 消息入队后马上返回订单号，不等库存。  
3. 后台先写库，再调 WMS 锁库存（先 Redis 再 MySQL）。  
4. 按预占结果：待支付 / 取消 / 异常待重试。



### 2. 履约状态机

正常履约（从左到右推进）：

```text
待支付 → 已支付 → 分仓 → 拣货 → 打包 → 等骑手 → 配送中 → 已签收
```

对应动作接口：`pay` → `allocate` → `pick` → `pack` → `deliver` → `sign`。

旁路：

- 任意可取消节点 → `cancel`（会调 WMS 释放预占）
- `deliver` 前会调 WMS `confirm`（锁定库存转实扣）
- 预占/出库过程中还有：`WMS_PROCESSING`、`WMS_EXCEPTIONAL`、`DELIVER_PROCESSING`、`DELIVER_EXCEPTIONAL` 等中间/异常态

### 3. AI 库存预警

定时任务加 Redis 分布式锁 → 拉取库存/订单侧数据评估风险 → 写入 `ai_inventory_alert` 与 Redis 最新缓存 → 按阈值 Webhook 推到 Admin（或企微，可配置）。

---

## 💡 核心技术实现

### Redis + Lua 库存预占

- **缓存什么**：`flash:stock:{warehouseId}:{skuCode}` 上的可用库存；`flash:stock:reserve:done:{orderNo}` 等单据级幂等标记。
- **为何 Lua**：批量多 SKU 扣减必须原子成功或全部不扣，避免超卖与半成功。
- **读写**：预占先执行 Lua，再落 MySQL；DB 失败则走补偿脚本回滚 Redis。
- **一致性**：Redis 表示「可售」；MySQL 三账为权威账本。出库 `confirm` 只改 DB 的 locked/physical，不再回写 Redis available（预占阶段已扣）。
- **脚本位置**：`[flash-wms/src/main/resources/lua/](flash-wms/src/main/resources/lua/)`（reserve / release / compensate ×2）。

### Redisson 分布式锁

- **场景**：执行上述批脚本前后，对同一批库存操作加锁，降低并发脚本与补偿交错风险。
- **粒度**：与仓库 / 订单批操作相关的锁键（见 `RedisStockService`）。
- **策略**：`tryLock` 带等待与租约；拿不到锁直接失败让调用方重试。

### 订单三阶段事务边界

- **阶段一**：短事务写订单相关表，必要时进入 `WMS_PROCESSING` 占坑。
- **阶段二**：**事务外** Feign 调 WMS（避免远程调用拖长 DB 事务）。
- **阶段三**：短事务收尾（成功待支付 / 失败取消 / 未知标异常）。
- **幂等**：HTTP 层 Redis 键；消费层订单号唯一；WMS 预占按 `orderNo` + LOCKED 行幂等。

### RabbitMQ 异步下单

- **交换机 / 队列**：`flash.order.topic` / `flash.order.create`，路由键 `order.create`。
- **原因**：下单接口快速返回，落库 + 预占在消费者完成，削峰并隔离失败。
- **审计**：`flash-common-core` 中 MQ 审计 PostProcessor，把操作人写入消息头，消费端缝回 SecurityContext。


### 乐观锁与三账约束

- 订单、库存表使用 `@Version`；预占 / 确认冲突最多重试 3 次。
- DB 层 `CHECK (physical_qty = available_qty + locked_qty)`；业务层禁止通过普通 PUT 直接改三账。


---

## ⚙️ 环境要求


| 依赖                      | 说明                                                            |
| ----------------------- | ------------------------------------------------------------- |
| JDK 17                  | 编译与运行 Java 服务                                                 |
| Maven 3.8+              | 构建（版本以本机为准）                                                   |
| Python 3.11             | AI 服务（与 Dockerfile 一致）                                        |
| MySQL                   | 库名 `flash_wms_oms`                                            |
| Redis                   | 库存 / 幂等 / 会话等                                                 |
| RabbitMQ                | OMS 下单队列（默认配置端口 5672）                                         |
| Nacos                   | 注册发现 + 配置（`datasource.yaml` / `common.yaml` / `gateway.json`） |
| Docker & Docker Compose | 可选，用于业务栈                                                      |
| Nginx                   | 生产推荐自备，反代至 Gateway                                            |
| OpenAI 兼容 API Key       | AI LLM 能力需要；仅规则链路时可弱依赖                                        |


本仓库 **不包含** 中间件的 compose，请自行准备 Docker 或云主机上的 MySQL / Redis / RabbitMQ / Nacos。

---

## 🚀 快速开始

### 1. 克隆项目

```bash
git clone https://gitee.com/xuetengfei666/flash-wms-oms.git
cd flash-wms-oms
```

### 2. 初始化数据库

```bash
mysql -u root -p < docker/mysql/init.sql
```

将创建库 `flash_wms_oms`、业务表与种子数据。演示账号：**admin / admin123**。

### 3. 准备 Nacos 配置（脱敏示例）

在目标 Namespace 发布以下 DataId（Group 常用 `DEFAULT_GROUP`）。**请替换为你自己的主机与密钥，勿使用文档中的占位符当真口令。**

`**datasource.yaml` 示例：**

```yaml
spring:
  data:
    redis:
      host: ${REDIS_HOST:127.0.0.1}
      port: 6379
      password: ${REDIS_PASSWORD:}
      database: 0
  datasource:
    druid:
      driver-class-name: com.mysql.cj.jdbc.Driver
      url: jdbc:mysql://${MYSQL_HOST:127.0.0.1}:3306/flash_wms_oms?useUnicode=true&characterEncoding=UTF-8&useSSL=false&allowPublicKeyRetrieval=true&serverTimezone=Asia/Shanghai
      username: ${MYSQL_USER:root}
      password: ${MYSQL_PASSWORD:change-me}
mybatis-plus:
  configuration:
    map-underscore-to-camel-case: true
  global-config:
    db-config:
      id-type: ASSIGN_ID
```

`**common.yaml` 示例：**

```yaml
flash:
  security:
    enabled: true
    internal-secret: ${FLASH_INTERNAL_RPC_SECRET:change-me-internal-secret}
  jwt:
    secret: ${FLASH_JWT_SECRET:change-me-jwt-secret-must-be-long-enough}
    expiration-ms: 86400000
management:
  endpoints:
    web:
      exposure:
        include: health,info
```

`**gateway.json`：** 按上文路径表配置 `lb://flash-auth-server`、`lb://flash-oms`、`lb://flash-wms`、`lb://flash-admin`，以及 AI 的 `http://<ai-host>:8000`（Docker 内网可用服务名 `flash-ai-service`）。

各服务通过 `bootstrap.yml` 读取环境变量 / `docker-compose/common.env` 中的：

- `nacos_host` / `nacos_port` / `nacos_namespace` / `nacos_username` / `nacos_password`
- `SPRING_PROFILES_ACTIVE`（默认 `dev`）

OMS 本地还在 `[flash-oms/src/main/resources/application.yml](flash-oms/src/main/resources/application.yml)` 配置 RabbitMQ，请改成你的 MQ 地址与账号。

### 4. 启动基础设施

自行启动 MySQL、Redis、RabbitMQ、Nacos，并确保第 3 步配置已生效。

### 5. 编译 Java

```bash
mvn clean package -DskipTests
```

### 6. 启动后端（IDE / 命令行）

推荐顺序：Auth → Admin → WMS → OMS → Gateway → AI。

```bash
mvn -pl flash-auth/flash-auth-server -am spring-boot:run
mvn -pl flash-admin -am spring-boot:run
mvn -pl flash-wms -am spring-boot:run
mvn -pl flash-oms -am spring-boot:run
mvn -pl flash-gateway -am spring-boot:run
```

AI：

```bash
cd flash-ai-service
python -m venv .venv
# Windows: .venv\Scripts\activate
source .venv/bin/activate
pip install -r requirements.txt
# 配置环境变量：FLASH_OMS_BASE_URL、FLASH_WMS_BASE_URL、REDIS_URL、MYSQL_*、OPENAI_API_KEY 等
uvicorn main:app --host 0.0.0.0 --port 8000
```

### 7. 验证服务

```bash
# 登录（直连 Auth 或经 Gateway）
curl -s -X POST http://localhost:8080/auth/login \
  -H "Content-Type: application/json" \
  -d "{\"username\":\"admin\",\"password\":\"admin123\"}"

# AI 健康（直连）
curl -s http://localhost:8000/health
```

更完整的联调步骤见 `[docs/PRE_LAUNCH_TEST_GUIDE.md](docs/PRE_LAUNCH_TEST_GUIDE.md)`。

本仓库 **无前端**，无需启动 Node 应用。

---

## 🗄️ 数据库说明

- **库名**：`flash_wms_oms`
- **脚本**：[docker/mysql/init.sql](docker/mysql/init.sql)


| 前缀      | 说明            |
| ------- | ------------- |
| `sys_`* | 用户、角色、权限及关联   |
| `mdm_*` | 渠道、仓库、SKU、供应商 |
| `oms_*` | 订单头、行、状态日志、配送 |
| `wms_*` | 库存三账、预占、流水、快照 |
| `ai_*`  | 预警历史、客服建议日志   |


表关系：

```text
【权限 RBAC】

  ┌──────────┐         ┌───────────────┐         ┌──────────┐
  │ sys_user │───N:M───│ sys_user_role │───N:M───│ sys_role │
  │   用户   │         │   用户-角色    │         │   角色   │
  └──────────┘         └───────────────┘         └────┬─────┘
                                                      │ N:M
                                               ┌──────▼───────────┐
                                               │sys_role_permission│
                                               │    角色-权限      │
                                               └──────┬───────────┘
                                                      │
                                               ┌──────▼──────┐
                                               │sys_permission│
                                               │   权限      │
                                               └─────────────┘


【主数据 MDM】

  ┌─────────────┐     ┌──────────────┐     ┌─────────────┐
  │ mdm_channel │     │mdm_warehouse │     │mdm_supplier │
  │  销售渠道    │     │    仓库      │     │   供应商    │
  └─────────────┘     └──────┬───────┘     └──────▲──────┘
                             │                    │
                      按仓建库存账                  │ N:M
                             │             ┌──────┴──────────┐
  ┌──────────┐               │             │mdm_sku_supplier │
  │ mdm_sku  │───────N:M─────┴─────────────│  SKU-供应商关系  │
  │  商品SKU │                             └─────────────────┘
  └────┬─────┘
       │ 1:N（每个「仓库+SKU」一行库存）
       ▼


【库存 WMS】

  ┌─────────────────┐       1:N        ┌──────────────────────┐
  │  wms_inventory  │─────────────────>│ wms_inventory_reserve│───N:1──> oms_order
  │ 库存三账         │                  │ 预占单（锁给某订单）   │
  │ warehouse_id +  │       1:N        └──────────────────────┘
  │ sku_id 唯一     │─────────────────>│ wms_inventory_flow   │
  └─────────────────┘                  │ 库存流水              │
                                       └──────────────────────┘


【订单 OMS】

  ┌────────────┐       1:N        ┌────────────────┐
  │ oms_order  │─────────────────>│ oms_order_item │───N:1──> mdm_sku
  │  订单头     │                  │ 订单行          │
  └─────┬──────┘                  └────────────────┘
        │
        │ 1:1  ──────────────────> oms_order_delivery     （配送信息）
        │ 1:N  ──────────────────> oms_order_status_log   （状态日志）
        │
        ├── N:1 ──> mdm_warehouse   （履约仓）
        └── N:1 ──> mdm_channel     （下单渠道）
```

读图：`N:M` 多对多（中间表）；`1:N` 一对多；`N:1` 多对一引用。



---

## 📡 API 接口

### 文档入口


| 服务                | 地址                                                                             | 说明                                              |
| ----------------- | ------------------------------------------------------------------------------ | ----------------------------------------------- |
| Auth Swagger UI   | [http://localhost:8081/swagger-ui.html](http://localhost:8081/swagger-ui.html) | springdoc-openapi（亦支持 `/swagger-ui/index.html`） |
| Auth OpenAPI JSON | [http://localhost:8081/v3/api-docs](http://localhost:8081/v3/api-docs)         | 白名单放行                                           |
| AI Swagger        | [http://localhost:8000/docs](http://localhost:8000/docs)                       | FastAPI 内置                                      |
| AI OpenAPI        | [http://localhost:8000/openapi.json](http://localhost:8000/openapi.json)       | —                                               |


OMS / WMS / Admin 代码中使用了 OpenAPI 注解（`@Tag` / `@Operation`），当前 **未** 引入 `springdoc-openapi-starter-webmvc-ui`，请以 Gateway 路径 + Apifox 或直连端口调试。

### 经 Gateway 的核心模块（需 Bearer，登录除外）


| 模块  | 前缀示例                                                                           |
| --- | ------------------------------------------------------------------------------ |
| 认证  | `POST /auth/login`、`POST /auth/logout`、`GET /auth/me`                          |
| 订单  | `/oms/orders`、`/oms/orders/{orderNo}/pay                                       |
| 库存  | `/wms/inventory`、`/wms/reserve`、`/wms/confirm`、`/wms/release`、`/wms/inbound`、`/wms/adjust`…        |
| 后台  | `/admin/sys/**`、`/admin/mdm/**`、`/admin/ai/**`                                 |
| AI  | `/ai/health`、`/ai/api/alerts/**`、`/ai/api/rag/**`、`/ai/api/ops/**`、`/ai/ws/**` |


---

## 🧪 测试

### Java

- 框架：JUnit 5 + Mockito（`spring-boot-starter-test`）
- 目录：`[flash-wms/src/test/java](flash-wms/src/test/java)`
- 覆盖：`RedisStockService`、`InventoryCrudService`、`StockReserveService` 等单元行为

```bash
mvn -pl flash-wms test
```

### AI

- `flash-ai-service/requirements.txt` 声明了 `pytest` / `pytest-asyncio`
- 当前仓库 **无** `flash-ai-service/tests` 用例目录；请以 `/health`、`/docs` 与 `[docs/PRE_LAUNCH_TEST_GUIDE.md](docs/PRE_LAUNCH_TEST_GUIDE.md)` 做手工验收

### 接口联调建议

1. 登录拿 Token
2. 查库存统计 → 创建订单 → 查订单详情 → 支付 / 履约动作
3. 取消观察 WMS 预占释放
4. 打开 AI `/docs` 测预警与 RAG

---

## 🐳 Docker 部署

业务 compose **不包含** MySQL / Redis / MQ / Nacos，请先自备并改好 Nacos 与环境变量。

### 1. 构建 Jar 并放到 `jar/`

```bash
mvn clean package -DskipTests
mkdir -p jar logs
# 将各模块 target 下可执行 jar 复制为下列固定名（去掉版本号后缀）：
# jar/flash-gateway.jar
# jar/flash-auth-server.jar
# jar/flash-oms.jar
# jar/flash-wms.jar
# jar/flash-admin.jar
```

### 2. 配置环境

- 编辑 `[docker-compose/common.env](docker-compose/common.env)`：Nacos 地址与命名空间  
- 导出 `OPENAI_API_KEY`（AI 需要时）  
- **务必**用环境变量覆盖 compose 中 AI 服务的 `MYSQL_`* / `REDIS_URL` 等，避免沿用仓库内示例值

### 3. 构建并启动

```bash
cd docker-compose
docker compose build
docker compose up -d
```

可选 AI 只读副本：

```bash
docker compose --profile ai-ha up -d
```

### 4. 端口（当前 compose）


| 服务                                  | 宿主机端口                            |
| ----------------------------------- | -------------------------------- |
| flash-gateway                       | 8080                             |
| flash-ai-service                    | 8000                             |
| flash-ai-service-2（profile `ai-ha`） | 8001                             |
| auth / oms / wms / admin            | 未映射（仅 Docker 网段 `172.50.0.0/16`） |


Java 镜像：`[docker/Dockerfile](docker/Dockerfile)`（Temurin 17，入口 `java -jar /flash/app.jar`）。  
AI 镜像：`[flash-ai-service/Dockerfile](flash-ai-service/Dockerfile)`。

### 5. 生产 Nginx（推荐）

自行安装 Nginx，将 `80`/`443` 反代到 `flash-gateway:8080`（或宿主机 `127.0.0.1:8080`）。WebSocket 路径 `/ai/ws/` 需开启 `Upgrade`。安全组仅开放 80/443（及 SSH），中间件端口不对公网开放。

### 6. 日志与停止

```bash
docker logs -f flash-gateway
docker logs -f flash-ai-service
# 宿主机日志目录：logs/flash-*
docker compose -f docker-compose/docker-compose.yml down
```



---

## ⚡ 项目亮点

- **库存双层模型**：Redis Lua 原子预占 + MySQL 三账与乐观锁，失败可补偿  
- **订单状态机 + 三阶段边界**：远程预占不拖长本地事务，异常态可恢复  
- **异步下单流水线**：Redis 幂等 + RabbitMQ + 消费侧单据幂等  
- **网关身份清洗**：边界验签一次，下游 Header 透传，配合 Internal Secret 服务调用  
- **RBAC 与权限码**：库表权限与 `@PreAuthorize` 一致，角色种子含仓管 / 客服等  
- **AI 旁路增强**：预警落库与 Webhook、SOP RAG、限流与健康检查分层（进程 vs 依赖）  
- **工程化交付**：Nacos 动态路由、Compose 业务栈、联调文档齐全

---



## 🤝 贡献

个人作品集项目，欢迎 Issue 讨论问题与改进建议。提交 PR 前请：

1. 保持改动聚焦，避免无关格式化
2. 勿提交密钥、真实主机密码或本地 `.env`
3. Java 变更尽量附带或更新相关单测

---

## 📄 License

[MIT](./LICENSE) © [tengfei-Xue](mailto:xuetengfei97@gmail.com)

---

## 作者

- **Author:** tengfei-Xue  
- **Email:** [xuetengfei97@gmail.com](mailto:xuetengfei97@gmail.com)

