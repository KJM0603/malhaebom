"""Speech-to-text request contract derived from the debate operation guide."""

from enum import StrEnum

from pydantic import AnyHttpUrl, BaseModel, Field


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
    team_id: TeamId
    format: str = Field(min_length=1, max_length=100)
    stage: str = Field(min_length=1, max_length=100)
    role: str = Field(min_length=1, max_length=100)
    sequence: int = Field(gt=0)
    target_speaker_id: str | None = Field(default=None, max_length=100)
    time_limit_seconds: int | None = Field(default=None, gt=0)
    audio_url: AnyHttpUrl
    language: str = Field(default="ko", min_length=2, max_length=10)


class TranscriptionResponse(BaseModel):
    """Job result returned after GMS Whisper transcription."""

    text: str
    language: str
    model: str
