"""Debate evaluation request contract."""

from pydantic import BaseModel, Field

from app.schemas.transcription import DebateStage, DebateTeam


class TranscriptInput(BaseModel):
    """One ordered utterance supplied by the Backend."""

    transcript_id: int = Field(gt=0, alias="transcriptId")
    speaker_id: int = Field(gt=0, alias="speakerId")
    team: DebateTeam
    stage: DebateStage
    sequence: int = Field(gt=0)
    original_text: str = Field(min_length=1, alias="originalText")
    refined_text: str | None = Field(default=None, alias="refinedText")
    confidence: float | None = Field(default=None, ge=0, le=1)


class EvaluationRequest(BaseModel):
    """Request an asynchronous team and individual evaluation."""

    room_id: int = Field(gt=0, alias="roomId")
    topic: str = Field(min_length=1, max_length=500)
    transcripts: list[TranscriptInput] = Field(min_length=1)
