"""Speech-to-text contracts for recorder-produced artifacts."""
from enum import StrEnum
from pydantic import BaseModel, Field


class TeamId(StrEnum):
    AFF = "AFF"
    NEG = "NEG"


class TranscriptionRequest(BaseModel):
    debate_id: str = Field(min_length=1, max_length=100)
    utterance_id: str = Field(min_length=1, max_length=100)
    speaker_id: str = Field(min_length=1, max_length=100)
    user_id: str | None = Field(default=None, min_length=1, max_length=100)
    team_id: TeamId
    format: str = Field(min_length=1, max_length=100)
    stage: str = Field(min_length=1, max_length=100)
    role: str = Field(min_length=1, max_length=100)
    sequence: int = Field(gt=0)
    target_speaker_id: str | None = Field(default=None, max_length=100)
    time_limit_seconds: int | None = Field(default=None, gt=0)
    audio_path: str = Field(min_length=1, max_length=2048)
    language: str = Field(default="ko", min_length=2, max_length=10)

    @property
    def resolved_user_id(self) -> str:
        return self.user_id or self.speaker_id


class TranscriptionResponse(BaseModel):
    text: str
    language: str
    model: str
