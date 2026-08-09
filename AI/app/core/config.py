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
    # root logger 미설정 시 WARNING 미만이 전부 버려져 평가 진행 로그
    # (GMS 호출 시작·finish_reason 등)가 컨테이너 로그에 남지 않는다.
    log_level: str = Field(
        default="INFO",
        validation_alias=AliasChoices("LOG_LEVEL", "AI_LOG_LEVEL"),
    )
    version: str = "0.1.0"
    api_prefix: str = "/internal/ai/v1"
    rabbitmq_url: str = Field(
        default="amqp://malhaebom:malhaebom-local@localhost:5672/",
        validation_alias=AliasChoices("RABBITMQ_URL", "AI_RABBITMQ_URL"),
    )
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
    # 추론형 모델(gpt-5 계열)은 기본 설정에서 completion 예산 전체를 내부
    # 추론에 소모해 본문을 내지 못한다. None이면 요청에 포함하지 않아
    # 기존 모델의 동작이 바뀌지 않는다.
    gms_evaluation_reasoning_effort: str | None = Field(
        default=None,
        validation_alias=AliasChoices(
            "GMS_EVALUATION_REASONING_EFFORT",
            "AI_GMS_EVALUATION_REASONING_EFFORT",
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
    # Recorder service-to-service credentials are intentionally independent.
    recorder_be_to_ai_token: str = Field(default="", validation_alias=AliasChoices("RECORDER_BE_TO_AI_TOKEN", "RECORDER_TOKEN"))
    recorder_ai_to_be_token: str = Field(default="", validation_alias=AliasChoices("RECORDER_AI_TO_BE_TOKEN", "CALLBACK_TOKEN"))
    # Backward-compatible field names for existing local test/config callers.
    recorder_token: str = ""
    callback_token: str = ""
    livekit_recorder_url: str = Field(default="ws://livekit:7880", validation_alias=AliasChoices("LIVEKIT_RECORDER_URL"))
    recorder_temp_dir: str = Field(default="/tmp/malhaebom-recorder", validation_alias=AliasChoices("RECORDER_TEMP_DIR"))
    recorder_queue_capacity: int = Field(default=256, ge=1, le=100000, validation_alias=AliasChoices("RECORDER_QUEUE_CAPACITY"))
    recorder_boundary_buffer_ms: int = Field(default=250, ge=0, le=5000, validation_alias=AliasChoices("RECORDER_BOUNDARY_BUFFER_MS"))
    recorder_max_clock_skew_ms: int = Field(default=250, ge=0, le=10000, validation_alias=AliasChoices("RECORDER_MAX_CLOCK_SKEW_MS"))
    recorder_max_concurrent_stt: int = Field(default=4, ge=1, le=32, validation_alias=AliasChoices("AI_STT_MAX_CONCURRENCY", "RECORDER_MAX_CONCURRENT_STT"))
    recorder_callback_timeout_seconds: float = Field(
        default=10.0,
        gt=0,
        validation_alias=AliasChoices("RECORDER_CALLBACK_TIMEOUT_SECONDS"),
    )
    recorder_callback_max_attempts: int = Field(
        default=3,
        ge=1,
        le=10,
        validation_alias=AliasChoices("RECORDER_CALLBACK_MAX_ATTEMPTS"),
    )
    recorder_callback_retry_base_delay_seconds: float = Field(
        default=0.05,
        ge=0,
        le=60,
        validation_alias=AliasChoices(
            "RECORDER_CALLBACK_RETRY_BASE_DELAY_SECONDS"
        ),
    )
    recorder_failed_artifact_ttl_seconds: float = Field(
        default=3600.0,
        gt=0,
        validation_alias=AliasChoices("RECORDER_FAILED_ARTIFACT_TTL_SECONDS"),
    )
    recorder_idempotency_ttl_seconds: float = Field(
        default=3600.0,
        gt=0,
        validation_alias=AliasChoices("RECORDER_IDEMPOTENCY_TTL_SECONDS"),
    )


@lru_cache
def get_settings() -> Settings:
    """Return a cached settings instance."""

    return Settings()
