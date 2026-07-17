from pydantic_settings import BaseSettings, SettingsConfigDict

""" 配置类 """


class Settings(BaseSettings):
    """ 配置类 """

    # 配置模型 ， 参数从 .env 文件中读取
    model_config = SettingsConfigDict(env_file=".env", env_file_encoding="utf-8", extra="ignore")

    openai_api_key: str = "sk-2865879a2e0743949abb1d88b21c2c7f" # OpenAI API 密钥
    openai_api_base: str = "https://api.deepseek.com" # OpenAI API 基础 URL
    openai_model: str = "deepseek-chat" # OpenAI 模型
    flash_oms_base_url: str = "http://localhost:8082" # OMS 基础 URL
    flash_wms_base_url: str = "http://localhost:8083" # WMS 基础 URL
    flash_internal_rpc_secret: str = "flash-internal-rpc-shared-secret-2026-key" # 内部 RPC 密钥
    alert_schedule_minutes: int = 30 # 预警调度间隔时间
    alert_risk_threshold_days: int = 3 # 预警阈值天数-waring
    alert_critical_threshold_days: int = 1 # 严重阈值天数-critical
    ai_service_host: str = "0.0.0.0" # AI 服务主机
    ai_service_port: int = 8000 # AI 服务端口
    log_level: str = "INFO" # 日志级别
    http_timeout_seconds: float = 5.0 # HTTP 超时时间
    llm_timeout_seconds: float = 15.0 # LLM 超时时间
    redis_url: str = "redis://10.104.0.111:6379/0" # Redis 连接地址
    alert_lock_key: str = "ai:alert:lock" # 预警分布式锁 Key
    alert_lock_ttl_seconds: int = 300 # 预警锁过期时间（5 分钟）
    alert_cache_key: str = "ai:alert:latest" # 最新预警缓存 Key
    alert_cache_ttl_seconds: int = 3600 # 最新预警缓存 TTL（1 小时）


settings = Settings() # 配置实例，方便在其他地方使用
