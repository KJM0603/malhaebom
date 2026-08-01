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
    evaluation_attempt_timeout_seconds: float = Field(default=60.0, gt=0)
    evaluation_total_timeout_seconds: float = Field(default=300.0, gt=0)
    evaluation_max_attempts: int = Field(default=3, ge=1, le=5)
    evaluation_retry_base_delay_seconds: float = Field(default=0.2, ge=0)
    gms_key: str | None = Field(
        default=None,
        validation_alias=AliasChoices("GMS_KEY", "AI_GMS_KEY"),
    )
    gms_evaluation_url: str = Field(
        default=(
            "https://gms.ssafy.io/gmsapi/"
            "api.openai.com/v1/chat/completions"
        ),
        validation_alias=AliasChoices(
            "GMS_EVALUATION_URL",
            "AI_GMS_EVALUATION_URL",
        ),
    )
    gms_evaluation_model: str = Field(
        default="gpt-5.4-nano",
        validation_alias=AliasChoices(
            "GMS_EVALUATION_MODEL",
            "AI_GMS_EVALUATION_MODEL",
        ),
    )
    gms_evaluation_max_completion_tokens: int = Field(
        default=8192,
        gt=0,
        validation_alias=AliasChoices(
            "GMS_EVALUATION_MAX_COMPLETION_TOKENS",
            "AI_GMS_EVALUATION_MAX_COMPLETION_TOKENS",
        ),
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
    # MinIO는 AI 컨테이너 내부에서 접근하므로 Compose 서비스 이름을 기본값으로 사용한다.
    minio_endpoint: str = Field(
        default="minio:9000",
        validation_alias=AliasChoices("MINIO_ENDPOINT", "AI_MINIO_ENDPOINT"),
    )
    minio_access_key: str | None = Field(
        default=None,
        validation_alias=AliasChoices("MINIO_ACCESS_KEY", "AI_MINIO_ACCESS_KEY"),
    )
    minio_secret_key: str | None = Field(
        default=None,
        validation_alias=AliasChoices("MINIO_SECRET_KEY", "AI_MINIO_SECRET_KEY"),
    )
    minio_bucket: str = Field(
        default="stt-audio",
        validation_alias=AliasChoices("MINIO_BUCKET", "AI_MINIO_BUCKET"),
    )
    minio_secure: bool = Field(
        default=False,
        validation_alias=AliasChoices("MINIO_SECURE", "AI_MINIO_SECURE"),
    )


@lru_cache
def get_settings() -> Settings:
    """Return a cached settings instance."""

    return Settings()
