"""토론 세션별 전사·피드백 컨텍스트를 보관하는 process-local store."""

from __future__ import annotations

import hashlib
import json
import time
from datetime import datetime
from enum import StrEnum
from threading import RLock
from typing import TYPE_CHECKING

from pydantic import BaseModel, ConfigDict, Field, model_validator

from app.errors import DebateContextError
from app.schemas.transcription import TeamId, TranscriptionRequest, TranscriptionResponse

if TYPE_CHECKING:
    from app.schemas.recorder import ActivateRequest, TurnManifest


TEAM_CRITERIA = {
    "T1": "입장과 논증 구성",
    "T2": "근거의 적절한 사용",
    "T3": "질문·응답·반론",
    "T4": "장점 종합과 발전",
}
INDIVIDUAL_CRITERIA = {
    "P1": "주장과 근거 구성",
    "P2": "상대 입장 이해와 직접 대응",
    "P3": "역할 수행과 팀 기여",
    "P4": "명료하고 존중하는 표현",
}


class Rating(StrEnum):
    """평가 기준의 결과 상태."""

    STRONG = "strong"
    PARTIAL = "partial"
    NEEDS_IMPROVEMENT = "needs_improvement"
    NOT_ASSESSABLE = "not_assessable"


class DebateStatus(StrEnum):
    """토론 세션의 진행 상태."""

    IN_PROGRESS = "IN_PROGRESS"
    ENDED = "ENDED"


class FeedbackStatus(StrEnum):
    """토론 종료 후 피드백 생성 상태."""

    NOT_REQUESTED = "NOT_REQUESTED"
    PROCESSING = "PROCESSING"
    COMPLETED = "COMPLETED"
    FAILED = "FAILED"


class TranscriptionStatus(StrEnum):
    """발언별 STT 처리 상태."""

    PENDING = "PENDING"
    PROCESSING = "PROCESSING"
    COMPLETED = "COMPLETED"
    FAILED = "FAILED"


class CriterionReport(BaseModel):
    """팀 또는 개인 평가 기준 하나의 결과."""

    criterion_id: str
    criterion_name: str
    rating: Rating | None = None
    observation: str = ""
    evidence_utterance_ids: list[str] = Field(default_factory=list)
    improvement: str = ""
    not_assessable_reason: str | None = None


def _team_criteria() -> list[CriterionReport]:
    return [
        CriterionReport(criterion_id=criterion_id, criterion_name=criterion_name)
        for criterion_id, criterion_name in TEAM_CRITERIA.items()
    ]


def _individual_criteria() -> list[CriterionReport]:
    return [
        CriterionReport(criterion_id=criterion_id, criterion_name=criterion_name)
        for criterion_id, criterion_name in INDIVIDUAL_CRITERIA.items()
    ]


class TeamReport(BaseModel):
    strategy_summary: str = ""
    priority_improvement: str = ""
    criteria: list[CriterionReport] = Field(default_factory=_team_criteria)


class IndividualReport(BaseModel):
    criteria: list[CriterionReport] = Field(default_factory=_individual_criteria)


class UtteranceFeedback(BaseModel):
    observation: str = ""
    improvement: str = ""


class UtteranceContext(BaseModel):
    """미리 배정된 발언 메타데이터와 나중에 채워질 전사 결과."""

    model_config = ConfigDict(populate_by_name=True)

    utterance_id: str
    transcript_id: int | None = Field(default=None, alias="transcriptId")
    recording_id: str | None = Field(default=None, alias="recordingId")
    order: int
    role: str
    criterion_ids: list[str] = Field(default_factory=list)
    # 컨텍스트 생성 시에는 비어 있고 STT 성공 시에만 채워진다.
    content: str | None = None
    transcription_status: TranscriptionStatus = TranscriptionStatus.PENDING
    language: str | None = None
    model: str | None = None
    failure_code: str | None = Field(default=None, alias="failureCode")
    sync_error_code: str | None = Field(default=None, alias="syncErrorCode")
    start_time: float | None = Field(default=None, alias="startTime")
    end_time: float | None = Field(default=None, alias="endTime")
    feedback: UtteranceFeedback = Field(default_factory=UtteranceFeedback)


class UserContext(BaseModel):
    user_id: str
    individual_reports: IndividualReport = Field(default_factory=IndividualReport)
    utterances: dict[str, UtteranceContext] = Field(default_factory=dict)


class TeamContext(BaseModel):
    team_id: TeamId
    team_name: str = ""
    stance: TeamId
    team_reports: TeamReport = Field(default_factory=TeamReport)
    users: dict[str, UserContext] = Field(default_factory=dict)


class DebateContext(BaseModel):
    """토론 세션 하나의 전체 컨텍스트."""

    debate_id: str
    topic: str = ""
    format: str = ""
    # Backend의 컨텍스트 생성 요청은 이미 실행 중인 토론에서만 들어온다.
    status: DebateStatus = DebateStatus.IN_PROGRESS
    feedback_status: FeedbackStatus = FeedbackStatus.NOT_REQUESTED
    projection_degraded: bool = Field(default=False, alias="projectionDegraded")
    teams: dict[str, TeamContext] = Field(default_factory=dict)


class UtteranceContextCreateRequest(BaseModel):
    """STT 전에 Backend가 등록하는 발언 메타데이터."""

    model_config = ConfigDict(populate_by_name=True)

    utterance_id: str = Field(min_length=1, max_length=100)
    order: int = Field(gt=0)
    role: str = Field(min_length=1, max_length=50)
    criterion_ids: list[str] = Field(default_factory=list)
    start_time: float | None = Field(default=None, alias="startTime", ge=0)
    end_time: float | None = Field(default=None, alias="endTime", gt=0)

    @model_validator(mode="after")
    def validate_time_range(self) -> "UtteranceContextCreateRequest":
        if self.start_time is not None and self.end_time is not None:
            if self.end_time <= self.start_time:
                raise ValueError("endTime must be greater than startTime")
        return self


class UserContextCreateRequest(BaseModel):
    user_id: str = Field(min_length=1, max_length=100)
    utterances: list[UtteranceContextCreateRequest] = Field(default_factory=list)

    @model_validator(mode="after")
    def validate_utterances(self) -> "UserContextCreateRequest":
        ids = [utterance.utterance_id for utterance in self.utterances]
        if len(ids) != len(set(ids)):
            raise ValueError("utterance_id values must be unique per user")
        return self


class TeamContextCreateRequest(BaseModel):
    team_id: TeamId
    team_name: str = Field(default="", max_length=100)
    stance: TeamId
    users: list[UserContextCreateRequest] = Field(default_factory=list)

    @model_validator(mode="after")
    def validate_team(self) -> "TeamContextCreateRequest":
        if self.team_id != self.stance:
            raise ValueError("team_id and stance must match")
        user_ids = [user.user_id for user in self.users]
        if len(user_ids) != len(set(user_ids)):
            raise ValueError("user_id values must be unique per team")
        utterance_ids = [
            utterance.utterance_id
            for user in self.users
            for utterance in user.utterances
        ]
        if len(utterance_ids) != len(set(utterance_ids)):
            raise ValueError("utterance_id values must be unique per team")
        return self


class DebateContextCreateRequest(BaseModel):
    """토론 생성 시 Backend가 전달하는 사전 등록 정보."""

    debate_id: str = Field(min_length=1, max_length=100)
    topic: str = Field(min_length=1, max_length=500)
    format: str = Field(default="", max_length=30)
    teams: list[TeamContextCreateRequest] = Field(min_length=2, max_length=2)

    @model_validator(mode="after")
    def validate_teams(self) -> "DebateContextCreateRequest":
        team_ids = [team.team_id for team in self.teams]
        if set(team_ids) != {TeamId.AFF, TeamId.NEG}:
            raise ValueError("teams must contain AFF and NEG exactly once")
        return self


class DebateStatusUpdateRequest(BaseModel):
    status: DebateStatus


class DebateContextStore:
    """토론 세션 ID를 key로 사용하는 process-local 전역 map."""

    def __init__(self, context_ttl_seconds: float = 3600.0) -> None:
        if context_ttl_seconds <= 0:
            raise ValueError("context_ttl_seconds must be positive")
        self._context_ttl_seconds = context_ttl_seconds
        self._sessions: dict[str, DebateContext] = {}
        self._context_fingerprints: dict[str, str] = {}
        self._recorder_sessions: dict[str, str] = {}
        self._transcript_index: dict[
            tuple[str, str], tuple[str, str, str]
        ] = {}
        self._last_activity: dict[str, float] = {}
        self._lock = RLock()

    def _remove_unlocked(self, debate_id: str) -> None:
        self._sessions.pop(debate_id, None)
        self._context_fingerprints.pop(debate_id, None)
        self._recorder_sessions.pop(debate_id, None)
        self._last_activity.pop(debate_id, None)
        for key in [key for key in self._transcript_index if key[0] == debate_id]:
            self._transcript_index.pop(key, None)

    @staticmethod
    def _all_transcriptions_terminal(session: DebateContext) -> bool:
        return all(
            utterance.transcription_status
            in {TranscriptionStatus.COMPLETED, TranscriptionStatus.FAILED}
            for team in session.teams.values()
            for user in team.users.values()
            for utterance in user.utterances.values()
        )

    @staticmethod
    def _pending_context_replaceable(
        session: DebateContext, request: "ActivateRequest"
    ) -> bool:
        if session.topic != request.topic or session.format != request.format:
            return False
        existing_slots = {
            (team_id, user.user_id, utterance.order, utterance.role)
            for team_id, team in session.teams.items()
            for user in team.users.values()
            for utterance in user.utterances.values()
        }
        requested_slots = {
            (
                DebateContextStore._team_id(turn.team).value,
                turn.user_id,
                turn.stage_order,
                turn.role,
            )
            for turn in request.effective_turns
        }
        return (
            session.status == DebateStatus.IN_PROGRESS
            and existing_slots == requested_slots
            and all(
                utterance.transcription_status == TranscriptionStatus.PENDING
                and utterance.content is None
                for team in session.teams.values()
                for user in team.users.values()
                for utterance in user.utterances.values()
            )
        )

    def _touch_unlocked(self, debate_id: str) -> None:
        self._last_activity[debate_id] = time.monotonic()

    def _prune_unlocked(self) -> None:
        now = time.monotonic()
        expired = [
            debate_id
            for debate_id, session in self._sessions.items()
            if session.status == DebateStatus.ENDED
            and self._all_transcriptions_terminal(session)
            and now - self._last_activity.get(debate_id, 0.0) >= self._context_ttl_seconds
        ]
        for debate_id in expired:
            self._remove_unlocked(debate_id)

    def prune_orphaned_recorder_contexts(
        self, active_debate_ids: set[str]
    ) -> int:
        """Close idle recorder projections whose worker session disappeared."""

        with self._lock:
            self._prune_unlocked()
            now = time.monotonic()
            orphaned = 0
            for debate_id, session in list(self._sessions.items()):
                if session.status != DebateStatus.IN_PROGRESS:
                    continue
                recorder_session = self._recorder_sessions.get(debate_id)
                if recorder_session is None or debate_id in active_debate_ids:
                    continue
                if now - self._last_activity.get(debate_id, 0.0) < self._context_ttl_seconds:
                    continue
                for team in session.teams.values():
                    for user in team.users.values():
                        for utterance in user.utterances.values():
                            if utterance.transcription_status in {
                                TranscriptionStatus.PENDING,
                                TranscriptionStatus.PROCESSING,
                            }:
                                utterance.failure_code = "RECORDER_SESSION_ORPHANED"
                                utterance.transcription_status = TranscriptionStatus.FAILED
                session.projection_degraded = True
                session.status = DebateStatus.ENDED
                self._touch_unlocked(debate_id)
                orphaned += 1
            return orphaned

    def get(self, debate_id: str) -> DebateContext | None:
        with self._lock:
            self._prune_unlocked()
            session = self._sessions.get(debate_id)
            if session is not None:
                self._touch_unlocked(debate_id)
            return session

    def require(self, debate_id: str) -> DebateContext:
        with self._lock:
            self._prune_unlocked()
            session = self._sessions.get(debate_id)
            if session is None:
                raise DebateContextError(
                    code="DEBATE_CONTEXT_NOT_FOUND",
                    message="토론 컨텍스트를 찾을 수 없습니다.",
                    status_code=404,
                )
            self._touch_unlocked(debate_id)
            return session

    def create(self, payload: DebateContextCreateRequest) -> DebateContext:
        """Backend가 보낸 토론·팀·사용자·발언 구조를 먼저 생성한다."""

        with self._lock:
            self._prune_unlocked()
            if payload.debate_id in self._sessions:
                raise DebateContextError(
                    code="DEBATE_CONTEXT_ALREADY_EXISTS",
                    message="이미 생성된 토론 컨텍스트입니다.",
                    status_code=409,
                )
            return self._create_unlocked(payload)

    def _create_unlocked(
        self, payload: DebateContextCreateRequest
    ) -> DebateContext:
        """Create a context while the caller owns the store lock."""

        teams: dict[str, TeamContext] = {}
        for team_payload in payload.teams:
            users: dict[str, UserContext] = {}
            for user_payload in team_payload.users:
                utterances = {
                    utterance.utterance_id: UtteranceContext.model_validate(
                        utterance.model_dump(by_alias=False)
                    )
                    for utterance in user_payload.utterances
                }
                users[user_payload.user_id] = UserContext(
                    user_id=user_payload.user_id,
                    utterances=utterances,
                )
            team_id = team_payload.team_id.value
            teams[team_id] = TeamContext(
                team_id=team_payload.team_id,
                team_name=team_payload.team_name,
                stance=team_payload.stance,
                users=users,
            )

        session = DebateContext(
            debate_id=payload.debate_id,
            topic=payload.topic,
            format=payload.format,
            status=DebateStatus.IN_PROGRESS,
            teams=teams,
        )
        self._sessions[payload.debate_id] = session
        self._touch_unlocked(payload.debate_id)
        return session

    def ensure_from_recorder_manifest(
        self, request: "ActivateRequest"
    ) -> DebateContext:
        """Idempotently register every recorder transcript before arming it."""

        turns = request.effective_turns
        semantic_turns = sorted(
            (
                {
                    "transcriptId": turn.transcript_id,
                    "userId": turn.user_id,
                    "participantIdentity": turn.participant_identity,
                    "stageOrder": turn.stage_order,
                    "team": turn.team,
                    "role": turn.role,
                }
                for turn in turns
            ),
            key=lambda turn: (turn["stageOrder"], turn["transcriptId"]),
        )
        semantic_payload = {
            "debateRoomId": request.debate_room_id,
            "topic": request.topic,
            "format": request.format,
            "turns": semantic_turns,
        }
        fingerprint = hashlib.sha256(
            json.dumps(
                semantic_payload,
                ensure_ascii=False,
                sort_keys=True,
                separators=(",", ":"),
            ).encode("utf-8")
        ).hexdigest()

        with self._lock:
            self._prune_unlocked()
            self._validate_recorder_ids(request)
            existing = self._sessions.get(request.debate_room_id)
            if existing is not None:
                if (
                    self._context_fingerprints.get(request.debate_room_id) != fingerprint
                    and self._pending_context_replaceable(existing, request)
                ):
                    self._remove_unlocked(request.debate_room_id)
                    existing = None
                if (
                    existing is not None
                    and self._context_fingerprints.get(request.debate_room_id) != fingerprint
                ):
                    raise DebateContextError(
                        code="DEBATE_CONTEXT_CONFLICT",
                        message="기존 토론 컨텍스트와 recorder manifest가 다릅니다.",
                        status_code=409,
                    )
                if existing is not None:
                    self._refresh_pending_recording_ids(request)
                    self._recorder_sessions[request.debate_room_id] = request.session_id
                    self._touch_unlocked(request.debate_room_id)
                    return existing

            users_by_team: dict[TeamId, dict[str, list["TurnManifest"]]] = {
                TeamId.AFF: {},
                TeamId.NEG: {},
            }
            for turn in turns:
                team_id = self._team_id(turn.team)
                users_by_team[team_id].setdefault(turn.user_id, []).append(turn)

            teams: list[TeamContextCreateRequest] = []
            for team_id, team_name in (
                (TeamId.AFF, "찬성"),
                (TeamId.NEG, "반대"),
            ):
                users = [
                    UserContextCreateRequest(
                        user_id=user_id,
                        utterances=[
                            UtteranceContextCreateRequest(
                                utterance_id=turn.transcript_id,
                                order=turn.stage_order,
                                role=turn.role,
                            )
                            for turn in sorted(
                                user_turns,
                                key=lambda item: (item.stage_order, item.transcript_id),
                            )
                        ],
                    )
                    for user_id, user_turns in sorted(
                        users_by_team[team_id].items()
                    )
                ]
                teams.append(
                    TeamContextCreateRequest(
                        team_id=team_id,
                        team_name=team_name,
                        stance=team_id,
                        users=users,
                    )
                )

            session = self._create_unlocked(
                DebateContextCreateRequest(
                    debate_id=request.debate_room_id,
                    topic=request.topic,
                    format=request.format,
                    teams=teams,
                )
            )
            for turn in turns:
                team_id = self._team_id(turn.team).value
                utterance = session.teams[team_id].users[turn.user_id].utterances[
                    turn.transcript_id
                ]
                utterance.transcript_id = int(turn.transcript_id)
                utterance.recording_id = turn.recording_id
                self._transcript_index[
                    (request.debate_room_id, turn.transcript_id)
                ] = (team_id, turn.user_id, turn.transcript_id)
            self._context_fingerprints[request.debate_room_id] = fingerprint
            self._recorder_sessions[request.debate_room_id] = request.session_id
            self._touch_unlocked(request.debate_room_id)
            return session

    @staticmethod
    def _team_id(team: str) -> TeamId:
        if team == "pro":
            return TeamId.AFF
        if team == "con":
            return TeamId.NEG
        raise DebateContextError(
            code="DEBATE_CONTEXT_TEAM_INVALID",
            message="지원하지 않는 토론 팀 값입니다.",
            status_code=409,
        )

    @staticmethod
    def _positive_id(value: str, field_name: str) -> None:
        try:
            numeric = int(value)
        except (TypeError, ValueError) as exc:
            raise DebateContextError(
                code="DEBATE_CONTEXT_ID_INVALID",
                message=f"{field_name} must be a positive integer",
                status_code=409,
            ) from exc
        if numeric <= 0:
            raise DebateContextError(
                code="DEBATE_CONTEXT_ID_INVALID",
                message=f"{field_name} must be a positive integer",
                status_code=409,
            )

    def _validate_recorder_ids(self, request: "ActivateRequest") -> None:
        self._positive_id(request.debate_room_id, "debateRoomId")
        seen_transcripts: set[str] = set()
        for turn in request.effective_turns:
            self._positive_id(turn.transcript_id, "transcriptId")
            self._positive_id(turn.user_id, "userId")
            if turn.transcript_id in seen_transcripts:
                raise DebateContextError(
                    code="DEBATE_CONTEXT_TRANSCRIPT_DUPLICATE",
                    message="토론 내 transcriptId는 중복될 수 없습니다.",
                    status_code=409,
                )
            seen_transcripts.add(turn.transcript_id)

    def _refresh_pending_recording_ids(self, request: "ActivateRequest") -> None:
        pending_updates: list[tuple[UtteranceContext, str]] = []
        for turn in request.effective_turns:
            utterance = self._target_by_transcript_unlocked(
                request.debate_room_id, turn.transcript_id
            )
            if utterance.recording_id == turn.recording_id:
                continue
            if (
                utterance.transcription_status != TranscriptionStatus.PENDING
                or utterance.content is not None
            ):
                raise DebateContextError(
                    code="DEBATE_CONTEXT_RECORDING_CONFLICT",
                    message="이미 처리된 발언의 recordingId를 변경할 수 없습니다.",
                    status_code=409,
                )
            pending_updates.append((utterance, turn.recording_id))
        for utterance, recording_id in pending_updates:
            utterance.recording_id = recording_id
            utterance.sync_error_code = None

    def transition_status(
        self,
        debate_id: str,
        new_status: DebateStatus,
    ) -> DebateContext:
        with self._lock:
            session = self.require(debate_id)
            if new_status == session.status:
                return session
            allowed = {
                DebateStatus.IN_PROGRESS: {DebateStatus.ENDED},
                DebateStatus.ENDED: set(),
            }
            if new_status not in allowed[session.status]:
                raise DebateContextError(
                    code="INVALID_DEBATE_STATUS_TRANSITION",
                    message="현재 토론 상태에서는 요청한 상태로 변경할 수 없습니다.",
                    status_code=409,
                )
            session.status = new_status
            self._touch_unlocked(debate_id)
            return session

    def update_topic(self, debate_id: str, topic: str) -> DebateContext:
        with self._lock:
            session = self.require(debate_id)
            session.topic = topic
            self._touch_unlocked(debate_id)
            return session

    def _target(self, payload: TranscriptionRequest) -> UtteranceContext:
        session = self.require(payload.debate_id)
        team_id = payload.team_id.value
        team = session.teams.get(team_id)
        if team is None:
            raise DebateContextError(
                code="TEAM_NOT_FOUND",
                message="토론 컨텍스트에서 팀을 찾을 수 없습니다.",
                status_code=404,
            )
        user_id = payload.resolved_user_id
        user = team.users.get(user_id)
        if user is None:
            raise DebateContextError(
                code="USER_NOT_FOUND",
                message="토론 컨텍스트에서 사용자를 찾을 수 없습니다.",
                status_code=404,
            )
        utterance = user.utterances.get(payload.utterance_id)
        if utterance is None:
            raise DebateContextError(
                code="UTTERANCE_NOT_FOUND",
                message="토론 컨텍스트에서 발언을 찾을 수 없습니다.",
                status_code=404,
            )
        return utterance

    def _target_by_transcript_unlocked(
        self, debate_id: str, transcript_id: str
    ) -> UtteranceContext:
        location = self._transcript_index.get((debate_id, transcript_id))
        if location is None:
            raise DebateContextError(
                code="CONTEXT_PROJECTION_MISSING",
                message="recorder transcript의 store 위치를 찾을 수 없습니다.",
                status_code=409,
            )
        team_id, user_id, utterance_id = location
        session = self._sessions.get(debate_id)
        if session is None:
            raise DebateContextError(
                code="DEBATE_CONTEXT_NOT_FOUND",
                message="토론 컨텍스트를 찾을 수 없습니다.",
                status_code=404,
            )
        try:
            return session.teams[team_id].users[user_id].utterances[utterance_id]
        except KeyError as exc:
            raise DebateContextError(
                code="CONTEXT_PROJECTION_MISSING",
                message="recorder transcript의 store 위치가 유효하지 않습니다.",
                status_code=409,
            ) from exc

    @staticmethod
    def _require_recording(
        utterance: UtteranceContext, recording_id: str
    ) -> None:
        if utterance.recording_id != recording_id:
            raise DebateContextError(
                code="DEBATE_CONTEXT_RECORDING_CONFLICT",
                message="recordingId가 현재 토론 컨텍스트와 다릅니다.",
                status_code=409,
            )

    def mark_processing_by_transcript(
        self, debate_id: str, transcript_id: str, recording_id: str
    ) -> DebateContext:
        with self._lock:
            session = self.require(debate_id)
            utterance = self._target_by_transcript_unlocked(
                debate_id, transcript_id
            )
            self._require_recording(utterance, recording_id)
            if utterance.transcription_status == TranscriptionStatus.PROCESSING:
                return session
            if utterance.transcription_status != TranscriptionStatus.PENDING:
                raise DebateContextError(
                    code="DEBATE_CONTEXT_TERMINAL_IMMUTABLE",
                    message="종료된 전사 상태를 PROCESSING으로 변경할 수 없습니다.",
                    status_code=409,
                )
            utterance.transcription_status = TranscriptionStatus.PROCESSING
            self._touch_unlocked(debate_id)
            return session

    def record_completed_by_transcript(
        self,
        debate_id: str,
        transcript_id: str,
        recording_id: str,
        *,
        text: str,
        language: str,
        model: str,
    ) -> DebateContext:
        with self._lock:
            session = self.require(debate_id)
            utterance = self._target_by_transcript_unlocked(
                debate_id, transcript_id
            )
            self._require_recording(utterance, recording_id)
            if utterance.transcription_status == TranscriptionStatus.COMPLETED:
                if (
                    utterance.content == text
                    and utterance.language == language
                    and utterance.model == model
                    and utterance.failure_code is None
                ):
                    return session
                raise DebateContextError(
                    code="DEBATE_CONTEXT_TERMINAL_CONFLICT",
                    message="기존 완료 전사 결과와 다른 terminal 결과입니다.",
                    status_code=409,
                )
            if utterance.transcription_status == TranscriptionStatus.FAILED:
                raise DebateContextError(
                    code="DEBATE_CONTEXT_TERMINAL_CONFLICT",
                    message="실패한 전사 결과를 완료 상태로 덮어쓸 수 없습니다.",
                    status_code=409,
                )
            utterance.content = text
            utterance.language = language
            utterance.model = model
            utterance.failure_code = None
            utterance.sync_error_code = None
            utterance.transcription_status = TranscriptionStatus.COMPLETED
            self._touch_unlocked(debate_id)
            return session

    def record_failed_by_transcript(
        self,
        debate_id: str,
        transcript_id: str,
        recording_id: str,
        *,
        failure_code: str,
    ) -> DebateContext:
        with self._lock:
            session = self.require(debate_id)
            utterance = self._target_by_transcript_unlocked(
                debate_id, transcript_id
            )
            self._require_recording(utterance, recording_id)
            if utterance.transcription_status == TranscriptionStatus.FAILED:
                if utterance.failure_code == failure_code:
                    return session
                raise DebateContextError(
                    code="DEBATE_CONTEXT_TERMINAL_CONFLICT",
                    message="기존 실패 전사 결과와 다른 terminal 결과입니다.",
                    status_code=409,
                )
            if utterance.transcription_status == TranscriptionStatus.COMPLETED:
                raise DebateContextError(
                    code="DEBATE_CONTEXT_TERMINAL_CONFLICT",
                    message="완료된 전사 결과를 실패 상태로 덮어쓸 수 없습니다.",
                    status_code=409,
                )
            utterance.failure_code = failure_code
            utterance.sync_error_code = None
            utterance.transcription_status = TranscriptionStatus.FAILED
            self._touch_unlocked(debate_id)
            return session

    def mark_projection_error(
        self, debate_id: str, transcript_id: str, error_code: str
    ) -> None:
        with self._lock:
            session = self._sessions.get(debate_id)
            if session is None:
                return
            session.projection_degraded = True
            self._touch_unlocked(debate_id)
            try:
                utterance = self._target_by_transcript_unlocked(
                    debate_id, transcript_id
                )
            except DebateContextError:
                return
            utterance.sync_error_code = error_code

    @staticmethod
    def _transition_timestamp(effective_at: datetime) -> float:
        if effective_at.tzinfo is None or effective_at.utcoffset() is None:
            raise DebateContextError(
                code="DEBATE_CONTEXT_TIME_INVALID",
                message="effectiveAt은 timezone-aware 값이어야 합니다.",
                status_code=409,
            )
        return effective_at.timestamp()

    def _turn_transition_plan_unlocked(
        self,
        debate_id: str,
        *,
        ended_transcript_ids: list[str],
        started_transcript_ids: list[str],
        timestamp: float,
    ) -> tuple[DebateContext, list[UtteranceContext], list[UtteranceContext]]:
        session = self.require(debate_id)
        ended_updates: list[UtteranceContext] = []
        for transcript_id in ended_transcript_ids:
            utterance = self._target_by_transcript_unlocked(
                debate_id, transcript_id
            )
            if utterance.start_time is None or timestamp <= utterance.start_time:
                raise DebateContextError(
                    code="DEBATE_CONTEXT_TIME_INVALID",
                    message="발언 종료 시각이 시작 시각보다 늦어야 합니다.",
                    status_code=409,
                )
            if utterance.end_time is None:
                ended_updates.append(utterance)
            elif abs(utterance.end_time - timestamp) > 0.000001:
                raise DebateContextError(
                    code="DEBATE_CONTEXT_TIME_CONFLICT",
                    message="기존 발언 종료 시각과 다른 transition입니다.",
                    status_code=409,
                )

        started_updates: list[UtteranceContext] = []
        for transcript_id in started_transcript_ids:
            utterance = self._target_by_transcript_unlocked(
                debate_id, transcript_id
            )
            if utterance.start_time is not None and abs(
                utterance.start_time - timestamp
            ) > 0.000001:
                raise DebateContextError(
                    code="DEBATE_CONTEXT_TIME_CONFLICT",
                    message="기존 발언 시작 시각과 다른 transition입니다.",
                    status_code=409,
                )
            if utterance.start_time is None:
                started_updates.append(utterance)
        return session, ended_updates, started_updates

    def validate_turn_transition(
        self,
        debate_id: str,
        *,
        ended_transcript_ids: list[str],
        started_transcript_ids: list[str],
        effective_at: datetime,
    ) -> None:
        """Validate a recorder boundary without advancing stored state."""

        timestamp = self._transition_timestamp(effective_at)
        with self._lock:
            self._turn_transition_plan_unlocked(
                debate_id,
                ended_transcript_ids=ended_transcript_ids,
                started_transcript_ids=started_transcript_ids,
                timestamp=timestamp,
            )

    def apply_turn_transition(
        self,
        debate_id: str,
        *,
        ended_transcript_ids: list[str],
        started_transcript_ids: list[str],
        effective_at: datetime,
        finished: bool,
    ) -> DebateContext:
        timestamp = self._transition_timestamp(effective_at)
        with self._lock:
            session, ended_updates, started_updates = (
                self._turn_transition_plan_unlocked(
                    debate_id,
                    ended_transcript_ids=ended_transcript_ids,
                    started_transcript_ids=started_transcript_ids,
                    timestamp=timestamp,
                )
            )
            for utterance in ended_updates:
                utterance.end_time = timestamp
            for utterance in started_updates:
                utterance.start_time = timestamp
            if finished:
                session.status = DebateStatus.ENDED
            self._touch_unlocked(debate_id)
            return session

    def record_recorder_delivery_failure(
        self,
        debate_id: str,
        recordings: list[tuple[str, str]],
        *,
        failure_code: str,
    ) -> DebateContext:
        """Mirror Backend's failure of recorder turns not yet sent to STT."""

        with self._lock:
            session = self.require(debate_id)
            targets: list[UtteranceContext] = []
            for transcript_id, recording_id in recordings:
                utterance = self._target_by_transcript_unlocked(
                    debate_id, transcript_id
                )
                self._require_recording(utterance, recording_id)
                targets.append(utterance)
            for utterance in targets:
                if utterance.transcription_status == TranscriptionStatus.PENDING:
                    utterance.failure_code = failure_code
                    utterance.sync_error_code = None
                    utterance.transcription_status = TranscriptionStatus.FAILED
            session.projection_degraded = True
            self._touch_unlocked(debate_id)
            return session

    def discard_pending_debate(
        self, debate_id: str, recorder_session_id: str | None = None
    ) -> bool:
        """Drop a context created by a start attempt that never began recording."""

        with self._lock:
            self._prune_unlocked()
            session = self._sessions.get(debate_id)
            if session is None:
                return False
            if (
                recorder_session_id is not None
                and self._recorder_sessions.get(debate_id) != recorder_session_id
            ):
                return False
            pending_only = all(
                utterance.transcription_status == TranscriptionStatus.PENDING
                and utterance.content is None
                for team in session.teams.values()
                for user in team.users.values()
                for utterance in user.utterances.values()
            )
            if session.status != DebateStatus.IN_PROGRESS or not pending_only:
                session.projection_degraded = True
                self._touch_unlocked(debate_id)
                return False
            self._remove_unlocked(debate_id)
            return True

    def abort_recorder_context(
        self,
        debate_id: str,
        recorder_session_id: str,
        *,
        failure_code: str,
    ) -> bool:
        """Close an abandoned recorder projection with explicit failures."""

        with self._lock:
            self._prune_unlocked()
            session = self._sessions.get(debate_id)
            if session is None or self._recorder_sessions.get(debate_id) != recorder_session_id:
                return False
            for team in session.teams.values():
                for user in team.users.values():
                    for utterance in user.utterances.values():
                        if utterance.transcription_status in {
                            TranscriptionStatus.PENDING,
                            TranscriptionStatus.PROCESSING,
                        }:
                            utterance.failure_code = failure_code
                            utterance.sync_error_code = None
                            utterance.transcription_status = TranscriptionStatus.FAILED
            session.projection_degraded = True
            session.status = DebateStatus.ENDED
            self._touch_unlocked(debate_id)
            return True

    @staticmethod
    def _require_manual_transcription_target(
        utterance: UtteranceContext,
    ) -> None:
        if utterance.recording_id is not None:
            raise DebateContextError(
                code="DEBATE_CONTEXT_RECORDER_MANAGED",
                message="recorder가 관리하는 발언은 수동 STT 경로로 변경할 수 없습니다.",
                status_code=409,
            )

    def validate_transcription_target(self, payload: TranscriptionRequest) -> None:
        """STT 접수 전에 기존 발언과 요청의 대상을 검증한다."""

        with self._lock:
            session = self.require(payload.debate_id)
            if session.status != DebateStatus.IN_PROGRESS:
                raise DebateContextError(
                    code="DEBATE_NOT_IN_PROGRESS",
                    message="진행 중인 토론만 전사를 요청할 수 있습니다.",
                    status_code=409,
                )
            utterance = self._target(payload)
            self._require_manual_transcription_target(utterance)
            if (
                utterance.order != payload.sequence
                or utterance.role != payload.role
            ):
                raise DebateContextError(
                    code="UTTERANCE_METADATA_MISMATCH",
                    message="전사 요청의 발언 메타데이터가 사전 등록 정보와 다릅니다.",
                    status_code=409,
                )

    def mark_transcription_processing(self, payload: TranscriptionRequest) -> None:
        with self._lock:
            utterance = self._target(payload)
            self._require_manual_transcription_target(utterance)
            utterance.transcription_status = TranscriptionStatus.PROCESSING
            self._touch_unlocked(payload.debate_id)

    def record_transcription(
        self,
        payload: TranscriptionRequest,
        result: TranscriptionResponse,
    ) -> DebateContext:
        """사전 등록된 발언의 content와 STT 상태만 갱신한다."""

        with self._lock:
            session = self.require(payload.debate_id)
            utterance = self._target(payload)
            self._require_manual_transcription_target(utterance)
            utterance.content = result.text
            utterance.language = result.language
            utterance.model = result.model
            utterance.failure_code = None
            utterance.transcription_status = TranscriptionStatus.COMPLETED
            self._touch_unlocked(payload.debate_id)
            return session

    def mark_transcription_failed(self, payload: TranscriptionRequest) -> None:
        with self._lock:
            utterance = self._target(payload)
            self._require_manual_transcription_target(utterance)
            utterance.transcription_status = TranscriptionStatus.FAILED
            self._touch_unlocked(payload.debate_id)

    def reset_transcription(self, payload: TranscriptionRequest) -> None:
        with self._lock:
            utterance = self._target(payload)
            self._require_manual_transcription_target(utterance)
            utterance.content = None
            utterance.language = None
            utterance.model = None
            utterance.failure_code = None
            utterance.transcription_status = TranscriptionStatus.PENDING
            self._touch_unlocked(payload.debate_id)

    def clear(self) -> None:
        with self._lock:
            self._sessions.clear()
            self._context_fingerprints.clear()
            self._recorder_sessions.clear()
            self._transcript_index.clear()
            self._last_activity.clear()


debate_context_store = DebateContextStore()
