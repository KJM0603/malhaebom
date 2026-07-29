"""Speech-to-text request contract derived from the debate operation guide."""

from enum import StrEnum

from pydantic import BaseModel, Field, field_validator


class TeamId(StrEnum):
    """Team identifiers used by the LLM evaluation specification v1.5."""

    AFF = "AFF"
    NEG = "NEG"


class TranscriptionRequest(BaseModel):
    """Request transcription for one scheduled utterance.

    Stage and role are strings because the supported debate formats have
    different stage sets. Constraining them to one common five-stage enum would
    discard format-specific stages such as evidence review or issue summary.
    """

    debate_id: str = Field(min_length=1, max_length=100)
    utterance_id: str = Field(min_length=1, max_length=100)
    speaker_id: str = Field(min_length=1, max_length=100)
    # AI-001 호환성을 위해 speaker_id는 유지하고, 새 계약에서는 user_id를 우선 사용한다.
    user_id: str | None = Field(default=None, min_length=1, max_length=100)
    team_id: TeamId
    format: str = Field(min_length=1, max_length=100)
    stage: str = Field(min_length=1, max_length=100)
    role: str = Field(min_length=1, max_length=100)
    sequence: int = Field(gt=0)
    target_speaker_id: str | None = Field(default=None, max_length=100)
    time_limit_seconds: int | None = Field(default=None, gt=0)
    audio_key: str = Field(min_length=1, max_length=1024)
    language: str = Field(default="ko", min_length=2, max_length=10)

    @field_validator("audio_key")
    @classmethod
    def validate_audio_key(cls, value: str) -> str:
        """MinIO bucket 밖으로 벗어날 수 있는 object key를 차단한다."""

        key = value.strip()
        if (
            not key
            or key.startswith("/")
            or "\\" in key
            or any(part in {"", ".", ".."} for part in key.split("/"))
        ):
            raise ValueError("audio_key는 MinIO bucket 내부의 상대 object key여야 합니다.")
        return key

    @property
    def resolved_user_id(self) -> str:
        """컨텍스트 map에서 사용할 사용자 ID를 반환한다."""

        return self.user_id or self.speaker_id


class TranscriptionResponse(BaseModel):
    """Job result returned after GMS Whisper transcription."""

    text: str
    language: str
    model: str
