# Flash WMS-OMS

闪流即时零售订单与仓储高可用流转平台 — 分布式 OMS/WMS 骨架项目。

## 模块结构

| 模块 | 端口 | 说明 |
|------|------|------|
| flash-common | — | Java 公共库（统一响应、异常、BaseEntity） |
| flash-auth | 8081 | Spring Security + JWT 认证 |
| flash-oms | 8082 | 订单服务（状态模式 + RabbitMQ 异步流水线） |
| flash-wms | 8083 | 仓储服务（Redis Lua 高并发库存扣减） |
| flash-ai-service | 8000 | Python FastAPI（库存预警 Agent + 物流 RAG 客服助手） |

## 技术栈

- Java 17 + Spring Boot 3.2 + MyBatis-Plus
- Redis + Redisson + Lua 脚本
- RabbitMQ 异步削峰
- Python FastAPI + LangChain（OpenAI 兼容 API）

## 快速启动

### 1. 启动基础设施

```bash
docker compose up -d
```

服务端口：
- MySQL: 3306（库名 `flash_wms_oms`，密码 `132465wbs`）
- Redis: 6379
- RabbitMQ: 5672（管理台 http://localhost:15672，账号 enge / Xtf258369..）

### 2. 编译 Java 项目

```bash
mvn clean package -DskipTests
```

### 3. 启动 Java 微服务

```bash
# 终端 1
mvn -pl flash-auth spring-boot:run

# 终端 2
mvn -pl flash-wms spring-boot:run

# 终端 3
mvn -pl flash-oms spring-boot:run
```

### 4. 启动 AI 服务

```bash
cd flash-ai-service
python -m venv .venv
.venv\Scripts\activate        # Windows
pip install -r requirements.txt
copy .env .env        # 配置 OPENAI_API_KEY
python main.py
```

## API 示例

### 登录获取 JWT

```bash
curl -X POST http://localhost:8081/auth/login ^
  -H "Content-Type: application/json" ^
  -d "{\"username\":\"admin\",\"password\":\"admin123\"}"
```

### 提交订单（异步排队）

```bash
curl -X POST http://localhost:8082/orders ^
  -H "Content-Type: application/json" ^
  -d "{\"userId\":1,\"warehouseId\":1,\"channelCode\":\"SELF\",\"skuCode\":\"SKU001\",\"quantity\":2}"
```

### WMS 库存预占（示例）

```bash
curl -X POST http://localhost:8083/inventory/reserve ^
  -H "Content-Type: application/json" ^
  -d "{\"warehouseId\":1,\"skuCode\":\"SKU001\",\"quantity\":1,\"orderNo\":\"ORDTEST001\",\"orderId\":1}"
```

### AI 库存预警

```bash
curl http://localhost:8000/api/alerts/latest
```

### AI 客服话术推荐

```bash
curl -X POST http://localhost:8000/api/rag/suggest ^
  -H "Content-Type: application/json" ^
  -d "{\"order_no\":\"ORD001\",\"complaint\":\"订单因天气延迟未送达\"}"
```

## Phase 2 规划

- Spring Cloud Gateway 统一入口
- Nacos 服务注册与配置中心
- OpenAPI 契约模块 `flash-api`
- 真实 LLM / 向量数据库接入

## 默认账号

- 管理登录：`admin` / `admin123`
