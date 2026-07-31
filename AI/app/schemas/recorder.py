"""Internal Backend/recorder protocol models."""
from datetime import datetime
from enum import StrEnum
from pydantic import BaseModel, Field, ConfigDict, model_validator


class RecorderStatus(StrEnum):
    PREPARING = "PREPARING"
    READY = "READY"
    ARMED = "ARMED"
    RECORDING = "RECORDING"
    DEGRADED = "DEGRADED"
    STOPPED = "STOPPED"
    FAILED = "FAILED"


class TurnManifest(BaseModel):
    model_config = ConfigDict(populate_by_name=True)
    transcript_id: str = Field(min_length=1, alias="transcriptId")
    recording_id: str = Field(min_length=1, alias="recordingId")
    user_id: str = Field(min_length=1, alias="userId")
    participant_identity: str = Field(min_length=1, alias="participantIdentity")
    stage_order: int = Field(ge=0, alias="stageOrder")

    @model_validator(mode="before")
    @classmethod
    def normalize_backend_ids(cls, value):
        if isinstance(value, dict):
            value = dict(value)
            for key in ("transcriptId", "recordingId", "userId", "participantIdentity"):
                if key in value and value[key] is not None:
                    value[key] = str(value[key])
        return value


class PrepareRequest(BaseModel):
    model_config = ConfigDict(populate_by_name=True)
    event_id: str = Field(min_length=1, alias="eventId")
    session_id: str = Field(min_length=1, alias="sessionId")
    debate_room_id: str = Field(min_length=1, alias="debateRoomId")
    room_name: str = Field(min_length=1, alias="roomName")
    livekit_token: str = Field(min_length=1, alias="livekitToken")
    expected_participant_identities: list[str] = Field(min_length=1, alias="expectedParticipantIdentities")
    backend_sent_at: datetime | None = Field(default=None, alias="backendSentAt")

    @model_validator(mode="before")
    @classmethod
    def normalize_room_id(cls, value):
        if isinstance(value, dict) and value.get("debateRoomId") is not None:
            value = dict(value)
            value["debateRoomId"] = str(value["debateRoomId"])
        return value


class ActivateRequest(BaseModel):
    model_config = ConfigDict(populate_by_name=True)
    event_id: str = Field(min_length=1, alias="eventId")
    session_id: str | None = Field(default=None, min_length=1, alias="sessionId")
    debate_room_id: str = Field(min_length=1, alias="debateRoomId")
    baseline_state_version: int | None = Field(default=None, ge=0, alias="baselineStateVersion")
    armed_state_version: int | None = Field(default=None, ge=0, alias="armedStateVersion")
    initial_effective_at: datetime | None = Field(default=None, alias="initialEffectiveAt")
    turns: list[TurnManifest] = Field(default_factory=list, alias="turns")
    # Legacy aliases accepted while old backend callers are migrated.
    state_version: int | None = Field(default=None, ge=0, alias="stateVersion")
    effective_at: datetime | None = Field(default=None, alias="effectiveAt")
    manifest: list[TurnManifest] | None = Field(default=None, alias="manifest")

    @model_validator(mode="before")
    @classmethod
    def normalize_room_id(cls, value):
        if isinstance(value, dict) and value.get("debateRoomId") is not None:
            value = dict(value)
            value["debateRoomId"] = str(value["debateRoomId"])
        return value

    @property
    def effective_turns(self) -> list[TurnManifest]:
        return self.turns or self.manifest or []

    @property
    def effective_state_version(self) -> int:
        return self.armed_state_version if self.armed_state_version is not None else (self.state_version or 0)


class TransitionRequest(BaseModel):
    model_config = ConfigDict(populate_by_name=True)
    event_id: str = Field(min_length=1, alias="eventId")
    session_id: str | None = Field(default=None, min_length=1, alias="sessionId")
    state_version: int = Field(ge=0, alias="stateVersion")
    effective_at: datetime = Field(alias="effectiveAt")
    active_turns: list[TurnManifest] = Field(default_factory=list, alias="activeTurns")
    finished: bool = False

    @model_validator(mode="before")
    @classmethod
    def normalize_room_id(cls, value):
        if isinstance(value, dict) and value.get("debateRoomId") is not None:
            value = dict(value)
            value["debateRoomId"] = str(value["debateRoomId"])
        return value


class CancelRequest(BaseModel):
    model_config = ConfigDict(populate_by_name=True)
    event_id: str = Field(min_length=1, alias="eventId")
    debate_room_id: str = Field(min_length=1, alias="debateRoomId")
    reason: str = Field(min_length=1)

    @model_validator(mode="before")
    @classmethod
    def normalize_room_id(cls, value):
        if isinstance(value, dict) and value.get("debateRoomId") is not None:
            value = dict(value)
            value["debateRoomId"] = str(value["debateRoomId"])
        return value


class RecorderResponse(BaseModel):
    model_config = ConfigDict(populate_by_name=True)
    event_id: str = Field(alias="eventId")
    status: RecorderStatus
    state_version: int | None = Field(default=None, alias="stateVersion")
    manifest_hash: str | None = Field(default=None, alias="manifestHash")
    expected_count: int = Field(default=0, alias="expectedCount")
    subscribed_pump_count: int = Field(default=0, alias="subscribedPumpCount")
    worker_received_at: datetime | None = Field(
        default=None, alias="workerReceivedAt"
    )
    worker_sent_at: datetime | None = Field(default=None, alias="workerSentAt")


class TranscriptResult(BaseModel):
    recording_id: str = Field(min_length=1)
    transcript_id: str = Field(min_length=1)
    status: str
    text: str | None = None
    error_code: str | None = None
