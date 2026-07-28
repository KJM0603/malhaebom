"""Speech-to-text request contract."""

from enum import StrEnum

from pydantic import AnyHttpUrl, BaseModel, Field


class DebateTeam(StrEnum):
    """Debate side proposed for the Backend-AI contract."""

    PRO = "PRO"
    CON = "CON"


class DebateStage(StrEnum):
    """Debate stages proposed for the Backend-AI contract."""

    OPENING = "OPENING"
    QUESTION = "QUESTION"
    ANSWER = "ANSWER"
    REBUTTAL = "REBUTTAL"
    CLOSING = "CLOSING"


class TranscriptionRequest(BaseModel):
    """Request an asynchronous Korean transcription."""

    room_id: int = Field(gt=0, alias="roomId")
    transcript_id: int = Field(gt=0, alias="transcriptId")
    speaker_id: int = Field(gt=0, alias="speakerId")
    team: DebateTeam
    stage: DebateStage
    sequence: int = Field(gt=0)
    audio_url: AnyHttpUrl = Field(alias="audioUrl")
    language: str = Field(default="ko", min_length=2, max_length=10)
