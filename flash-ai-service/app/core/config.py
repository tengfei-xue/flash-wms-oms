from pydantic_settings import BaseSettings, SettingsConfigDict

"""配置文件"""

class Settings(BaseSettings):
    model_config = SettingsConfigDict(env_file=".env", env_file_encoding="utf-8")

    openai_api_key: str = "sk-2865879a2e0743949abb1d88b21c2c7f"
    openai_api_base: str = "https://api.deepseek.com"
    openai_model: str = "deepseek-v4-flash"
    flash_oms_base_url: str = "http://localhost:8082"
    flash_wms_base_url: str = "http://localhost:8083"
    alert_schedule_minutes: int = 30


settings = Settings()
