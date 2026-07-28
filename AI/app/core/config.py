"""Environment-backed application configuration."""

from functools import lru_cache

from pydantic import Field
from pydantic_settings import BaseSettings, SettingsConfigDict


class Settings(BaseSettings):
    """Configuration shared by the STT and evaluation modules."""

    model_config = SettingsConfigDict(
        env_prefix="AI_",
        env_file=".env",
        env_file_encoding="utf-8",
        extra="ignore",
    )

    app_name: str = "malhaebom-ai"
    environment: str = "local"
    version: str = "0.1.0"
    api_prefix: str = "/internal/ai/v1"
    request_timeout_seconds: int = Field(default=30, ge=1)
    backend_base_url: str = "http://backend:8080"


@lru_cache
def get_settings() -> Settings:
    """Return a cached settings instance."""

    return Settings()
