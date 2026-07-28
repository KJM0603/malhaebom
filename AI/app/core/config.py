"""Environment-backed application configuration."""

from functools import lru_cache

from pydantic import AliasChoices, Field
from pydantic_settings import BaseSettings, SettingsConfigDict


class Settings(BaseSettings):
    """AI 계약과 GMS 전사 처리에서 함께 사용하는 설정."""

    model_config = SettingsConfigDict(
        env_prefix="AI_",
        env_file=".env",
        env_file_encoding="utf-8",
        extra="ignore",
        populate_by_name=True,
    )

    app_name: str = "malhaebom-ai"
    environment: str = "local"
    version: str = "0.1.0"
    api_prefix: str = "/internal/ai/v1"
    request_timeout_seconds: float = Field(default=30.0, gt=0)
    backend_base_url: str = "http://backend:8080"
    gms_key: str | None = Field(
        default=None,
        validation_alias=AliasChoices("GMS_KEY", "AI_GMS_KEY"),
    )
    gms_transcription_url: str = Field(
        default=(
            "https://gms.ssafy.io/gmsapi/"
            "api.openai.com/v1/audio/transcriptions"
        ),
        validation_alias=AliasChoices("GMS_TRANSCRIPTION_URL", "AI_GMS_TRANSCRIPTION_URL"),
    )
    gms_model: str = Field(
        default="whisper-1",
        validation_alias=AliasChoices("GMS_MODEL", "AI_GMS_MODEL"),
    )
    gms_timeout_seconds: float = Field(
        default=60.0,
        gt=0,
        validation_alias=AliasChoices("GMS_TIMEOUT_SECONDS", "AI_GMS_TIMEOUT_SECONDS"),
    )
    max_audio_bytes: int = Field(
        default=25 * 1024 * 1024,
        gt=0,
        validation_alias=AliasChoices("MAX_AUDIO_BYTES", "AI_MAX_AUDIO_BYTES"),
    )


@lru_cache
def get_settings() -> Settings:
    """Return a cached settings instance."""

    return Settings()
