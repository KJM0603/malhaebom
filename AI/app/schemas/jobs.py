"""Asynchronous AI job contracts."""

from datetime import datetime
from enum import StrEnum
from typing import Any
from uuid import UUID

from pydantic import BaseModel, Field


class JobType(StrEnum):
    """Supported AI job types."""

    TRANSCRIPTION = "TRANSCRIPTION"
    EVALUATION = "EVALUATION"


class JobStatus(StrEnum):
    """Lifecycle shared by every AI job."""

    PENDING = "PENDING"
    PROCESSING = "PROCESSING"
    COMPLETED = "COMPLETED"
    FAILED = "FAILED"


class JobAccepted(BaseModel):
    """Response body returned when a job is accepted."""

    job_id: UUID = Field(alias="jobId")
    job_type: JobType = Field(alias="jobType")
    status: JobStatus
    room_id: int = Field(alias="roomId")
    transcript_id: int | None = Field(default=None, alias="transcriptId")
    retry_count: int = Field(default=0, alias="retryCount")
    created_at: datetime = Field(alias="createdAt")


class JobFailure(BaseModel):
    """Failure recorded for an asynchronous job."""

    code: str
    message: str


class JobRecord(JobAccepted):
    """Current state and optional result of a job."""

    progress: int = Field(default=0, ge=0, le=100)
    result: dict[str, Any] | None = None
    failure: JobFailure | None = None
    started_at: datetime | None = Field(default=None, alias="startedAt")
    completed_at: datetime | None = Field(default=None, alias="completedAt")
