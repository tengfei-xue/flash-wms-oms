import json
from pydantic_settings import BaseSettings, SettingsConfigDict

""" 配置类 """

class Settings(BaseSettings):
    model_config = SettingsConfigDict(env_file=".env", env_file_encoding="utf-8", extra="ignore")# 配置文件

    # 优先读环境变量 OPENAI_API_KEY；仓库内不保留真实密钥
    openai_api_key: str = ""# OpenAI API Key（用 OPENAI_API_KEY 环境变量注入）
    openai_api_base: str = "https://api.siliconflow.cn/v1"
    openai_model: str = "deepseek-ai/DeepSeek-V4.1-Flash"# OpenAI 模型
    flash_oms_base_url: str = "http://localhost:8082"# Flash OMS 基础 URL
    flash_wms_base_url: str = "http://localhost:8083"# Flash WMS 基础 URL
    flash_internal_rpc_secret: str = ""# Flash 内部 RPC 密钥

    # 下游鉴权：网关仅认 JWT，AI 服务需自带服务账号登录换取 Token
    flash_auth_base_url: str = "http://localhost:8081"# Auth 服务基础 URL
    flash_service_username: str = "admin"# 服务账号
    flash_service_password: str = "admin123"# 服务账号密码

    alert_schedule_minutes: int = 30# 预警调度分钟间隔
    alert_risk_threshold_days: int = 3# 预警风险阈值天数
    alert_critical_threshold_days: int = 1# 预警严重阈值天数


    ai_service_host: str = "0.0.0.0"# AI 服务主机
    ai_service_port: int = 8000# AI 服务端口
    log_level: str = "INFO"# 日志级别
    http_timeout_seconds: float = 15.0# HTTP 超时秒数
    llm_timeout_seconds: float = 60.0# LLM 超时秒数
    # LLM 输出 token 上限：客服话术/预警摘要均为短文本。
    # 注意：推理型模型会先消耗 reasoning_tokens 再输出正文。实测单批 8 个卡点时
    # reasoning 可达 4800+ tokens，上限过小（如 2000）会截断 JSON 正文，
    # 导致解析失败并降级。6000 可覆盖 reasoning + 批量决策正文。
    llm_max_tokens: int = 6000

    # Redis（有密码时形如 redis://:password@host:6379/0）
    # 真实地址与口令通过 REDIS_URL 环境变量注入，仓库内不保留
    redis_url: str = "redis://localhost:6379/8"# Redis URL
    alert_lock_key: str = "flash:ai:alert:lock"# 预警锁键
    alert_lock_ttl_seconds: int = 300# 预警锁 TTL 秒数
    alert_cache_key: str = "flash:ai:alert:latest"# 预警缓存键（仅最新一条）
    alert_cache_ttl_seconds: int = 3600# 预警缓存 TTL 秒数

    # MySQL：预警历史落库（表 ai_inventory_alert）
    # 真实地址与口令通过 MYSQL_HOST / MYSQL_PASSWORD 等环境变量注入
    mysql_host: str = "localhost"# MySQL 主机
    mysql_port: int = 3306# MySQL 端口
    mysql_user: str = "root"# MySQL 用户
    mysql_password: str = ""# MySQL 密码（用 MYSQL_PASSWORD 环境变量注入）
    mysql_database: str = "flash_wms_oms"# MySQL 库名

    # Chroma：SOP 向量索引持久化目录
    chroma_persist_dir: str = "./data/chroma_sop"# Chroma 持久化路径
    # 启动时是否 delete+重建集合；HA 副本应设 CHROMA_BUILD_ON_START=false，只读已有索引
    chroma_build_on_start: bool = True

    # Embedding 模型：默认 all-MiniLM-L6-v2 为英文模型，中文短文本区分度差
    # （正负样本相似度区间重叠），故改用中文优化的 Qwen3-Embedding。
    # 留空则回落 Chroma 本地默认模型。
    embedding_api_key: str = ""# Embedding API Key（留空则用本地默认模型）
    embedding_api_base: str = "https://api.siliconflow.cn/v1"# Embedding API 地址
    embedding_model: str = "Qwen/Qwen3-Embedding-0.6B"# Embedding 模型名

    # 预警推送：通用 Webhook；空则关闭
    alert_webhook_url: str = "http://localhost:8084/ai/alerts/webhook"
    # INFO < WARNING < CRITICAL；达到该等级才推送
    alert_webhook_min_level: str = "CRITICAL"
    # Webhook 载荷模式：wecom=企微 text+flashAlert；raw=仅 POST flashAlert（如 flash-admin /ai/alerts/webhook）
    alert_webhook_mode: str = "raw"

    # RAG / 会话
    cs_prompt_version: str = "cs_v1.0"# CS 提示版本
    alert_prompt_version: str = "alert_v1.0"# 预警提示版本
    cs_session_ttl_seconds: int = 3600# CS 会话 TTL 秒数
    cs_session_max_turns: int = 6# CS 会话最大轮数

    # 异常订单扫描关注的状态（逗号分隔）：含真正异常态 + 履约中关注态
    exception_order_statuses: str = "WMS_EXCEPTIONAL,DELIVER_EXCEPTIONAL,DELIVERING,WAITING_RIDER"

    # 工程：限流（每分钟）
    rate_limit_per_minute: int = 30
    # 进程内鉴权（默认关闭，便于本地联调）
    ai_auth_enabled: bool = False
    # 与 Gateway 一致的 JWT secret（可选）；或仅校验 Internal Secret
    ai_jwt_secret: str = "flash-wms-oms-jwt-secret-key-2026-must-be-long-enough"


settings = Settings() # 配置实例，方便在其他地方使用
