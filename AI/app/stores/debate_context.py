"""토론 세션별 전사·피드백 컨텍스트를 보관하는 process-local store."""

from __future__ import annotations

from enum import StrEnum

from pydantic import BaseModel, ConfigDict, Field, model_validator

from app.errors import DebateContextError
from app.schemas.transcription import TeamId, TranscriptionRequest, TranscriptionResponse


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
    order: int
    role: str
    stage: str | None = None
    criterion_ids: list[str] = Field(default_factory=list)
    # 컨텍스트 생성 시에는 비어 있고 STT 성공 시에만 채워진다.
    content: str | None = None
    transcription_status: TranscriptionStatus = TranscriptionStatus.PENDING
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
    # Backend의 컨텍스트 생성 요청은 이미 실행 중인 토론에서만 들어온다.
    status: DebateStatus = DebateStatus.IN_PROGRESS
    feedback_status: FeedbackStatus = FeedbackStatus.NOT_REQUESTED
    teams: dict[str, TeamContext] = Field(default_factory=dict)


class UtteranceContextCreateRequest(BaseModel):
    """STT 전에 Backend가 등록하는 발언 메타데이터."""

    model_config = ConfigDict(populate_by_name=True)

    utterance_id: str = Field(min_length=1, max_length=100)
    order: int = Field(gt=0)
    role: str = Field(min_length=1, max_length=100)
    stage: str | None = Field(default=None, max_length=100)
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

    def __init__(self) -> None:
        self._sessions: dict[str, DebateContext] = {}

    def get(self, debate_id: str) -> DebateContext | None:
        return self._sessions.get(debate_id)

    def require(self, debate_id: str) -> DebateContext:
        session = self.get(debate_id)
        if session is None:
            raise DebateContextError(
                code="DEBATE_CONTEXT_NOT_FOUND",
                message="토론 컨텍스트를 찾을 수 없습니다.",
                status_code=404,
            )
        return session

    def create(self, payload: DebateContextCreateRequest) -> DebateContext:
        """Backend가 보낸 토론·팀·사용자·발언 구조를 먼저 생성한다."""

        if payload.debate_id in self._sessions:
            raise DebateContextError(
                code="DEBATE_CONTEXT_ALREADY_EXISTS",
                message="이미 생성된 토론 컨텍스트입니다.",
                status_code=409,
            )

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
            status=DebateStatus.IN_PROGRESS,
            teams=teams,
        )
        self._sessions[payload.debate_id] = session
        return session

    def transition_status(
        self,
        debate_id: str,
        new_status: DebateStatus,
    ) -> DebateContext:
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
        return session

    def update_topic(self, debate_id: str, topic: str) -> DebateContext:
        session = self.require(debate_id)
        session.topic = topic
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

    def validate_transcription_target(self, payload: TranscriptionRequest) -> None:
        """STT 접수 전에 기존 발언과 요청의 대상을 검증한다."""

        session = self.require(payload.debate_id)
        if session.status != DebateStatus.IN_PROGRESS:
            raise DebateContextError(
                code="DEBATE_NOT_IN_PROGRESS",
                message="진행 중인 토론만 전사를 요청할 수 있습니다.",
                status_code=409,
            )
        utterance = self._target(payload)
        if (
            utterance.order != payload.sequence
            or utterance.role != payload.role
            or (
                utterance.stage is not None
                and utterance.stage != payload.stage
            )
        ):
            raise DebateContextError(
                code="UTTERANCE_METADATA_MISMATCH",
                message="전사 요청의 발언 메타데이터가 사전 등록 정보와 다릅니다.",
                status_code=409,
            )

    def mark_transcription_processing(self, payload: TranscriptionRequest) -> None:
        self._target(payload).transcription_status = TranscriptionStatus.PROCESSING

    def record_transcription(
        self,
        payload: TranscriptionRequest,
        result: TranscriptionResponse,
    ) -> DebateContext:
        """사전 등록된 발언의 content와 STT 상태만 갱신한다."""

        session = self.require(payload.debate_id)
        utterance = self._target(payload)
        utterance.content = result.text
        utterance.transcription_status = TranscriptionStatus.COMPLETED
        return session

    def mark_transcription_failed(self, payload: TranscriptionRequest) -> None:
        self._target(payload).transcription_status = TranscriptionStatus.FAILED

    def reset_transcription(self, payload: TranscriptionRequest) -> None:
        self._target(payload).transcription_status = TranscriptionStatus.PENDING

    def clear(self) -> None:
        self._sessions.clear()


debate_context_store = DebateContextStore()
