# Flash Auth 短信验证码登录/注册实施计划

> **文档版本**：v1.0  
> **服务模块**：`flash-auth-server`（认证中心，端口 **8081**）  
> **编制目的**：在现有「用户名 + 密码 + JWT」体系上，补齐**短信验证码登录/注册**能力，并厘清与 Admin 后台用户管理、网关白名单、安全防刷之间的关系。  
> **关联现状**：`AuthController` 目前仅有 `/login`、`/logout`、`/me`；网关 `SecurityAuthFilter` 已预留 `/auth/register` 白名单，但**后端尚未实现**。

---

## 1. 背景与现状盘点

### 1.1 当前认证能力

| 能力 | 现状 | 代码/配置位置 |
|------|------|---------------|
| 密码登录 | ✅ 已实现 | `AuthController#login` → `AuthUserService#login` |
| 注销 | ✅ 已实现 | `AuthController#logout` → `TokenBlacklistService` |
| 当前用户 | ✅ 已实现 | `AuthController#me` |
| 用户注册（C 端自助） | ❌ 未实现 | 网关白名单有 `/auth/register`，但无 Controller |
| 短信验证码 | ❌ 未实现 | 全项目无 SMS 相关代码 |
| 后台创建用户 | ✅ 已实现 | `flash-admin` → `SysUserAdminService#create`（需管理员权限） |

### 1.2 数据模型现状（`sys_user`）

```sql
-- docker/mysql/init.sql
username  VARCHAR(64)  NOT NULL  UNIQUE   -- 登录名
password  VARCHAR(128) NOT NULL           -- BCrypt，当前登录必填
phone     VARCHAR(20)  NULL     INDEX    -- 有索引，但无唯一约束
status    TINYINT      DEFAULT 1         -- 1 启用 / 0 禁用
```

**关键缺口**：

1. `phone` 仅有普通索引 `idx_phone`，**不能防止同一手机号注册多个账号**。
2. 密码字段 `NOT NULL`，短信注册用户若「无密码」，需要约定占位策略（见 §3.2）。
3. 当前登录按 `username` 查询，短信登录需改为支持按 `phone` 查用户。

### 1.3 安全基础设施（可复用）

| 组件 | 用途 | Redis Key 模式 |
|------|------|----------------|
| `LoginAttemptGuard` | 用户名+IP 防暴力破解 | `auth:fail:user_ip:*`、`auth:lock:user_ip:*` |
| `TokenBlacklistService` | 注销黑名单 | `auth:blacklist:{token}` |
| `JwtSupport` | 签发/解析 JWT | — |
| `StringRedisTemplate` | 已注入 auth-server | 可直接用于验证码存储 |

### 1.4 需同步修改的放行配置

| 位置 | 当前放行 | 需新增 |
|------|----------|--------|
| `SecurityConfig`（auth-server） | `/auth/login` | `/auth/sms/send`、`/auth/sms/login`（及可选 `/auth/register`） |
| `SecurityAuthFilter`（gateway） | `/auth/login`、`/auth/register` | `/auth/sms/send`、`/auth/sms/login` |

---

## 2. 产品方案决策（实施前必须确认）

### 2.1 推荐方案：「短信验证码登录即注册」（一键通行）

**流程**：用户输入手机号 → 发送验证码 → 提交验证码 → 若手机号已存在则登录，不存在则自动注册并登录。

```
┌──────────┐    ①发送验证码     ┌─────────────┐    ②调短信服务商    ┌──────────┐
│  前端/App │ ────────────────► │ auth-server │ ──────────────────► │ 阿里云SMS │
└──────────┘                   └─────────────┘                      └──────────┘
      │                                │
      │  ③提交 phone + code            │ Redis 存 code + 限流
      └──────────────────────────────► │
                                       ▼
                              验证码正确？
                              ├─ 是 → phone 查 sys_user
                              │        ├─ 存在且启用 → 签发 JWT（登录）
                              │        └─ 不存在 → 创建用户 + 默认角色 → 签发 JWT（注册+登录）
                              └─ 否 → 失败计数，返回错误
```

**优点**：

- 用户体验好，无需区分「登录页」和「注册页」。
- 与现有 JWT、`/auth/me`、注销流程完全兼容。
- 符合国内 C 端/移动端常见模式。

**缺点**：

- 需明确「自动注册用户的默认角色与权限」（见 §3.3）。
- 需防止短信接口被刷（成本与安全风险）。

### 2.2 备选方案对比

| 方案 | 适用场景 | 额外工作 |
|------|----------|----------|
| **A. 登录即注册（推荐）** | C 端、移动端、开放注册 | 默认角色策略、手机号唯一约束 |
| **B. 分离注册 + 登录** | 需注册时填昵称/协议勾选 | 多 1～2 个 API、前端多一步 |
| **C. 仅短信登录，禁止自助注册** | 内部系统、手机号由 Admin 预录入 | 未注册手机号直接报错，无注册逻辑 |
| **D. 短信 + 密码双轨** | 保留 PC 端账密登录 | 短信用户可选后续绑定密码 |

**建议**：v1 采用 **方案 A**；保留现有 `/auth/login` 密码登录不动，形成双轨认证。

### 2.3 与「传统注册」的关系

| 注册方式 | 入口 | 角色分配 | 是否本计划范围 |
|----------|------|----------|----------------|
| Admin 后台创建 | `POST /admin/sys/users` | 管理员指定 | 已有，不变 |
| 密码自助注册 | `POST /auth/register` | 需定义默认角色 | 可选 v1.1 |
| 短信登录即注册 | `POST /auth/sms/login` | 固定默认角色（如 `CS` 或 `USER`） | **本计划核心** |

> 若 v1 不做密码注册，可暂不实现 `/auth/register`，但从网关白名单移除或保留待后续实现。

---

## 3. 技术设计

### 3.1 API 契约（v1）

统一响应：`Result<T>`；登录成功复用现有 `TokenResponse`。

#### 3.1.1 发送短信验证码

```
POST /auth/sms/send
Content-Type: application/json
```

**请求体** `SmsSendRequest`：

```json
{
  "phone": "13800138000",
  "scene": "LOGIN"
}
```

| 字段 | 类型 | 必填 | 说明 |
|------|------|------|------|
| phone | string | 是 | 大陆 11 位手机号，正则 `^1[3-9]\d{9}$` |
| scene | string | 否 | 场景枚举，v1 固定 `LOGIN`；预留 `BIND_PHONE`、`RESET_PASSWORD` |

**响应** `SmsSendResponse`：

```json
{
  "code": 200,
  "data": {
    "expireSeconds": 300,
    "resendIntervalSeconds": 60
  }
}
```

**业务规则**：

- 验证码 6 位数字，有效期 **5 分钟**（可配置）。
- 同一手机号 **60 秒内不可重发**。
- 同一手机号 **每天最多 10 条**（可配置）。
- 同一 IP **每小时最多 30 次发送**（防刷）。
- 发送前可选：图形验证码 / 滑块（v1 可先用 IP+手机号限流，v1.1 再加图形验证）。

#### 3.1.2 短信验证码登录（含自动注册）

```
POST /auth/sms/login
Content-Type: application/json
```

**请求体** `SmsLoginRequest`：

```json
{
  "phone": "13800138000",
  "code": "123456"
}
```

**成功响应**：与密码登录相同 `TokenResponse`（含 `token`、`userId`、`roles`、`permissions` 等）。

**业务规则**：

1. 校验 Redis 中 `phone + scene` 对应的验证码；错误则累计失败次数（复用或新建 `SmsAttemptGuard`）。
2. 验证通过后**立即删除** Redis 中的验证码（一次性使用）。
3. 按 `phone` 查询 `sys_user`（`deleted=0`）：
   - **存在**：校验 `status=1`，加载角色/权限，签发 JWT。
   - **不存在**：自动注册（见 §3.2），签发 JWT。
4. 响应中可增加 `newUser: true/false` 字段（可选，便于前端引导完善资料）。

#### 3.1.3（可选 v1.1）密码自助注册

```
POST /auth/register
```

若后续需要，可单独实现；本计划 v1 **不强制**。

### 3.2 自动注册时的用户字段策略

| 字段 | 赋值规则 |
|------|----------|
| `phone` | 请求手机号 |
| `username` | 建议 `u_{phone}` 或 `user_{snowflakeId}`，**必须唯一** |
| `password` | BCrypt 随机不可知密码（如 `UUID`），用户纯短信登录不依赖密码 |
| `nickname` | 默认 `用户{手机号后4位}` |
| `status` | `1`（启用） |
| 角色 | 插入 `sys_user_role`，绑定默认角色（见 §3.3） |

> **注意**：`password` 列当前 `NOT NULL`，因此不能用 `NULL`，必须用随机 BCrypt 占位。

### 3.3 默认角色与权限（需业务确认）

当前 `init.sql` 预置角色：

| role_code | 说明 |
|-----------|------|
| ADMIN | 系统管理员 |
| WAREHOUSE_OP | 仓管员 |
| CS | 客服 |

**推荐**：短信自助注册用户绑定 **`CS`（客服）** 或新建 **`USER`（普通用户）** 角色。

| 选项 | 优点 | 风险 |
|------|------|------|
| 绑定 `CS` | 无需改表/种子数据 | 权限可能过大（含 `oms:order:*`） |
| 新建 `USER` 角色 | 权限可控，仅只读或极少 API | 需改 `init.sql` + 权限种子 |

**建议**：新增 `USER` 角色，仅分配最小权限（如 `oms:order:read` 或空权限 + 前端引导申请）。

### 3.4 数据库变更

#### 3.4.1 `sys_user` 表（必须）

```sql
-- 手机号唯一（允许多条 NULL 的历史数据需注意迁移）
ALTER TABLE sys_user
    ADD UNIQUE KEY uk_phone (phone);

-- 可选：记录注册来源，便于审计
ALTER TABLE sys_user
    ADD COLUMN register_source VARCHAR(32) NULL COMMENT '注册来源：ADMIN/SMS/PASSWORD' AFTER phone;
```

**迁移注意**：若已有重复 `phone`，需先清洗数据再建唯一索引。

#### 3.4.2 短信发送日志表（推荐）

```sql
CREATE TABLE sys_sms_log (
    id           BIGINT       NOT NULL AUTO_INCREMENT,
    phone        VARCHAR(20)  NOT NULL COMMENT '手机号',
    scene        VARCHAR(32)  NOT NULL COMMENT '场景：LOGIN/BIND_PHONE/...',
    provider     VARCHAR(32)  NULL  COMMENT '服务商：ALIYUN/TENCENT/MOCK',
    template_id  VARCHAR(64)  NULL  COMMENT '模板 ID',
    request_id   VARCHAR(128) NULL  COMMENT '第三方请求 ID',
    status       TINYINT      NOT NULL COMMENT '1成功 0失败',
    error_msg    VARCHAR(512) NULL,
    client_ip    VARCHAR(64)  NULL,
    create_time  DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    KEY idx_phone_time (phone, create_time)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='短信发送日志';
```

用途：审计、对账、排查短信失败、风控分析。

### 3.5 Redis 设计

| Key | 类型 | TTL | 说明 |
|-----|------|-----|------|
| `auth:sms:code:{scene}:{phone}` | String | 5min | 验证码明文或 HMAC 摘要 |
| `auth:sms:resend:{scene}:{phone}` | String | 60s | 重发间隔锁 |
| `auth:sms:daily:{phone}:{yyyyMMdd}` | Counter | 24h | 每日发送上限 |
| `auth:sms:ip:{ip}:{yyyyMMddHH}` | Counter | 1h | IP 维度限流 |
| `auth:sms:fail:{phone}` | Counter | 15min | 验证码错误次数，超阈值锁定 |

> 生产环境建议 Redis 中存 **验证码哈希**（如 `SHA256(code + salt)`），避免 Redis 泄露直接暴露明文验证码。

### 3.6 短信服务商抽象

```
com.flash.auth.server.sms
├── SmsSender.java              # 接口：send(phone, templateCode, params) → SmsSendResult
├── SmsProperties.java          # flash.sms.* 配置
├── impl/
│   ├── MockSmsSender.java      # 开发/测试：日志打印验证码，不调真实短信
│   ├── AliyunSmsSender.java    # 生产：阿里云短信
│   └── TencentSmsSender.java   # 可选：腾讯云
└── SmsTemplateRegistry.java    # scene → templateId 映射
```

**配置示例**（`application.yml` / Nacos）：

```yaml
flash:
  sms:
    enabled: true
    provider: mock          # mock | aliyun | tencent
    code-length: 6
    expire-seconds: 300
    resend-interval-seconds: 60
    daily-limit-per-phone: 10
    ip-hourly-limit: 30
    max-verify-failures: 5
    lock-minutes: 15
    aliyun:
      access-key-id: ${ALIYUN_SMS_AK}
      access-key-secret: ${ALIYUN_SMS_SK}
      sign-name: Flash仓储
      templates:
        LOGIN: SMS_123456789
```

**开发阶段**：`provider=mock`，验证码打印到日志或通过内部接口查询（仅 dev profile）。

### 3.7 服务层代码结构（目标）

```
flash-auth-server/src/main/java/com/flash/auth/server/
├── controller/
│   └── AuthController.java           # 新增 sendSmsCode、smsLogin
├── dto/
│   ├── SmsSendRequest.java
│   ├── SmsSendResponse.java
│   └── SmsLoginRequest.java
├── service/
│   ├── AuthUserService.java          # 新增 smsLogin、registerByPhone（私有）
│   └── SmsCodeService.java           # 生成/校验/限流
├── sms/
│   ├── SmsSender.java
│   ├── SmsProperties.java
│   └── impl/MockSmsSender.java
├── support/
│   └── SmsAttemptGuard.java          # 验证码错误防刷（可复用 LoginAttemptGuard 模式）
└── config/
    ├── SmsAutoConfiguration.java
    └── SecurityConfig.java           # 放行新路径
```

### 3.8 与现有登录的统一

抽取公共方法，避免 JWT 签发逻辑重复：

```java
// AuthUserService 内
private TokenResponse issueToken(SysUser user) {
    List<String> roles = sysUserMapper.selectRoleCodesByUserId(user.getId());
    List<String> permissions = sysUserMapper.selectPermissionCodesByUserId(user.getId());
    String token = jwtSupport.generateToken(user.getId(), user.getUsername(), roles, permissions);
    return new TokenResponse(token, "Bearer", jwtSupport.getExpirationMs(),
            user.getId(), user.getUsername(), roles, permissions, user.getNickname());
}
```

密码登录 `login()` 与短信登录 `smsLogin()` 均调用 `issueToken()`。

---

## 4. 安全与合规清单

### 4.1 必做（v1）

| 项 | 措施 |
|----|------|
| 发送频率限制 | 60s 重发间隔 + 每日上限 + IP 限流 |
| 验证码一次性 | 校验成功后立即删除 Redis key |
| 验证码错误锁定 | 连续 5 次错误锁定 15 分钟（手机号维度） |
| 手机号唯一 | DB `uk_phone` |
| 日志脱敏 | 日志中手机号中间 4 位打码 `138****8000` |
| 短信内容 | 不含完整验证码以外的敏感信息；模板需在服务商审核 |
| Mock 模式隔离 | `provider=mock` 仅 dev/test profile 可启用 |

### 4.2 建议（v1.1）

| 项 | 措施 |
|----|------|
| 图形验证码 | 发送短信前校验 captcha（防机器刷接口） |
| 设备指纹 | 结合 `X-Device-Id` 限流 |
| 黑名单手机号 | 运维封禁段 |
| 异步发送 | 短信发送走 MQ，避免阻塞 HTTP（高并发时） |

### 4.3 错误码扩展（`ResultCode`）

| 枚举 | Code | Message |
|------|------|---------|
| `SMS_SEND_TOO_FREQUENT` | 1020 | 发送过于频繁，请稍后再试 |
| `SMS_DAILY_LIMIT` | 1021 | 今日验证码发送次数已达上限 |
| `SMS_CODE_INVALID` | 1022 | 验证码错误或已过期 |
| `SMS_PHONE_INVALID` | 1023 | 手机号格式不正确 |
| `PHONE_NOT_REGISTERED` | 1024 | 手机号未注册（仅方案 C 使用） |
| `PHONE_ALREADY_BOUND` | 1025 | 手机号已被其他账号绑定 |

---

## 5. 实施阶段与任务拆解

### 阶段 S0：方案确认（0.5 天）

| 编号 | 任务 | 产出 |
|------|------|------|
| S0-1 | 确认采用「登录即注册」或分离模式 | 会议纪要 / 本计划 §2 勾选 |
| S0-2 | 确认短信服务商（阿里云/腾讯云/Mock） | 账号、签名、模板 ID |
| S0-3 | 确认自助注册用户默认角色 | `USER` 或 `CS` |
| S0-4 | 确认是否需要密码注册 `/auth/register` | v1 范围界定 |

### 阶段 S1：数据层（0.5 天）

| 编号 | 任务 | 文件 |
|------|------|------|
| S1-1 | `sys_user` 增加 `uk_phone`、`register_source` | `docker/mysql/init.sql` |
| S1-2 | 新增 `sys_sms_log` 表 | `docker/mysql/init.sql` |
| S1-3 | 新增默认 `USER` 角色及权限（若采用） | `docker/mysql/init.sql` |
| S1-4 | `SysUser` PO 增加 `registerSource` 字段 | `flash-common-api` |
| S1-5 | `SysUserMapper` 增加 `selectByPhone` | `flash-auth-server` |

### 阶段 S2：短信基础能力（1 天）

| 编号 | 任务 | 文件 |
|------|------|------|
| S2-1 | `SmsProperties` + `SmsAutoConfiguration` | `config/` |
| S2-2 | `SmsSender` 接口 + `MockSmsSender` | `sms/impl/` |
| S2-3 | `SmsCodeService`（生成、存储、校验、限流） | `service/` |
| S2-4 | `SmsAttemptGuard` | `support/` |
| S2-5 | `ResultCode` 新增短信相关错误码 | `flash-common-core` |

### 阶段 S3：认证 API（1 天）

| 编号 | 任务 | 文件 |
|------|------|------|
| S3-1 | DTO：`SmsSendRequest/Response`、`SmsLoginRequest` | `dto/` |
| S3-2 | `AuthUserService#smsLogin` + `registerByPhone` | `service/` |
| S3-3 | `AuthController` 新增 `/auth/sms/send`、`/auth/sms/login` | `controller/` |
| S3-4 | 抽取 `issueToken()` 复用 | `AuthUserService` |
| S3-5 | `SecurityConfig` 放行新路径 | `config/SecurityConfig.java` |
| S3-6 | 网关 `SecurityAuthFilter` 白名单补充 | `flash-gateway` |

### 阶段 S4：真实短信对接（1 天，可与 S2 并行）

| 编号 | 任务 | 说明 |
|------|------|------|
| S4-1 | 阿里云 SMS SDK 接入 | `AliyunSmsSender` |
| S4-2 | 短信模板申请与联调 | 控制台操作 |
| S4-3 | `sys_sms_log` 写入 | 成功/失败均记录 |
| S4-4 | 配置密钥走环境变量 | 禁止提交 AK/SK 到 Git |

### 阶段 S5：测试与文档（1 天）

| 编号 | 任务 | 文件 |
|------|------|------|
| S5-1 | 单元测试：`SmsCodeService`、`smsLogin` 注册分支 | `flash-auth-server/src/test` |
| S5-2 | 集成测试：Mock 模式 curl 全流程 | `docs/AUTH_API_TEST.md` 补充 |
| S5-3 | 限流/锁定场景手工测试 | 测试记录 |
| S5-4 | 更新 Swagger `@Tag` / `@Operation` | `AuthController` |

**预估总工时**：约 **4～5 人天**（含短信服务商联调；不含前端）。

---

## 6. 测试用例（验收标准）

### 6.1 发送验证码

```bash
# Mock 模式下，查看 auth-server 日志获取验证码
curl -s -X POST http://localhost:8081/auth/sms/send \
  -H "Content-Type: application/json" \
  -d '{"phone":"13900001111","scene":"LOGIN"}'
```

| 用例 | 预期 |
|------|------|
| 合法手机号首次发送 | 200，`expireSeconds=300` |
| 60s 内重复发送 | 1020 发送过于频繁 |
| 非法手机号 | 1023 格式错误 |
| 超日限额 | 1021 达上限 |

### 6.2 短信登录（新用户自动注册）

```bash
curl -s -X POST http://localhost:8081/auth/sms/login \
  -H "Content-Type: application/json" \
  -d '{"phone":"13900001111","code":"123456"}'
```

| 用例 | 预期 |
|------|------|
| 新手机号 + 正确验证码 | 200，返回 JWT；DB 新增 `sys_user` + `sys_user_role` |
| 已存在手机号 | 200，返回 JWT，不重复建用户 |
| 错误验证码 | 1022；连续 5 次后锁定 |
| 过期验证码 | 1022 |
| 已禁用用户 | `ACCOUNT_DISABLED` |

### 6.3 与现有能力兼容性

| 用例 | 预期 |
|------|------|
| 短信登录后调 `/auth/me` | 正常返回用户信息 |
| 短信登录后 `/auth/logout` | 正常注销 |
| 原 `admin/admin123` 密码登录 | 不受影响 |
| 经网关访问 `/auth/sms/*` | 无需 JWT，白名单放行 |

---

## 7. 前端对接要点（供参考）

| 页面 | 调用接口 | 说明 |
|------|----------|------|
| 登录页 Tab「短信登录」 | `POST /auth/sms/send` → `POST /auth/sms/login` | 60s 倒计时按钮 |
| 新用户引导（可选） | `GET /auth/me` | 根据 `newUser` 跳转完善昵称 |
| Token 存储 | 与密码登录相同 | `localStorage` / Cookie |
| 错误提示 | 映射 1020～1025 | 友好文案 |

---

## 8. 风险与依赖

| 风险 | 影响 | 缓解 |
|------|------|------|
| 短信费用被刷 | 资金损失 | 限流 + Mock 开发 + 图形验证码 |
| 手机号唯一迁移失败 | 建索引失败 | 上线前清洗重复 phone |
| 默认角色权限过大 | 安全漏洞 | 新建 `USER` 最小权限角色 |
| 短信到达率 | 用户无法登录 | 日志监控 + 运营商切换 |
| 用户名冲突 | 自动注册失败 | `u_{phone}` + 冲突时重试雪花 ID |

**外部依赖**：

- 短信服务商账号、签名、模板审核（通常 1～2 工作日）
- Redis（已有）
- 可选：图形验证码服务（v1.1）

---

## 9. 配置清单（上线前检查）

- [ ] `flash.sms.provider` 生产环境设为 `aliyun`（非 `mock`）
- [ ] 阿里云 AK/SK 通过环境变量注入
- [ ] `SecurityConfig` 已放行 `/auth/sms/**`
- [ ] 网关白名单已放行 `/auth/sms/**`
- [ ] `sys_user.uk_phone` 已执行
- [ ] 默认角色权限已评审
- [ ] `docs/AUTH_API_TEST.md` 已更新
- [ ] 短信发送日志可查询

---

## 10. 附录：与现有代码的对照索引

| 模块 | 路径 |
|------|------|
| 认证 Controller | `flash-auth/.../controller/AuthController.java` |
| 登录服务 | `flash-auth/.../service/AuthUserService.java` |
| 防暴力登录 | `flash-auth/.../support/LoginAttemptGuard.java` |
| Auth 安全配置 | `flash-auth/.../config/SecurityConfig.java` |
| 网关白名单 | `flash-gateway/.../filter/SecurityAuthFilter.java` |
| 用户表 DDL | `docker/mysql/init.sql` |
| Admin 用户管理 | `flash-admin/.../service/sys/SysUserAdminService.java` |
| API 测试文档 | `docs/AUTH_API_TEST.md` |

---

## 11. 总结：你需要做的工作（Checklist）

### 决策类（先做）

- [ ] 选择产品方案：登录即注册 / 分离注册 / 仅登录
- [ ] 选择短信服务商并申请签名 + 模板
- [ ] 确定自助注册用户默认角色与权限范围
- [ ] 确定 v1 是否包含密码注册 `/auth/register`

### 开发类

- [ ] 数据库迁移（`uk_phone`、`sys_sms_log`、可选 `USER` 角色）
- [ ] 实现 `SmsCodeService` + `SmsSender`（先 Mock）
- [ ] 实现 `/auth/sms/send`、`/auth/sms/login`
- [ ] 改造 `SecurityConfig` + 网关白名单
- [ ] 对接真实短信 SDK
- [ ] 补充测试与 `AUTH_API_TEST.md`

### 运维类

- [ ] 配置短信 AK/SK 环境变量
- [ ] 监控短信发送成功率与费用
- [ ] 生产关闭 Mock 模式

---

*文档维护：实施过程中若方案变更，请同步更新本章版本号与 §2 决策记录。*
