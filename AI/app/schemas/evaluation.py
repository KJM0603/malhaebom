"""토론 피드백 LLM v1.9 입력·결과 계약."""

from __future__ import annotations

from datetime import datetime
from enum import StrEnum

from pydantic import BaseModel, Field, model_validator

from app.schemas.growth_observation import (
    GrowthObservation,
    empty_growth_observation,
)


class TeamSide(StrEnum):
    """평가 대상 토론 진영."""

    AFF = "AFF"
    NEG = "NEG"


class Rating(StrEnum):
    """평가 기준의 수행 수준."""

    STRONG = "strong"
    PARTIAL = "partial"
    NEEDS_IMPROVEMENT = "needs_improvement"
    NOT_ASSESSABLE = "not_assessable"


class TeamCriterionCode(StrEnum):
    """팀 평가 기준 코드."""

    T1 = "T1"
    T2 = "T2"
    T3 = "T3"
    T4 = "T4"


class IndividualCriterionCode(StrEnum):
    """개인 평가 기준 코드."""

    P1 = "P1"
    P2 = "P2"
    P3 = "P3"
    P4 = "P4"


class EvaluationTranscript(BaseModel):
    """평가에 사용하는 STT 발언 한 건.

    Empty content is accepted because recorder/STT failures can leave a
    transcript row with an empty string.  The evaluation service classifies
    that row as insufficient material instead of rejecting the whole request.
    """

    transcript_id: int = Field(gt=0)
    role: str = Field(min_length=1, max_length=100)
    stage_order: int = Field(gt=0)
    content: str = Field(min_length=0)
    spoken_at: datetime
    ended_at: datetime

    @model_validator(mode="after")
    def validate_time_range(self) -> EvaluationTranscript:
        """종료 시각이 발언 시작 이후인지 검증한다."""

        if self.ended_at <= self.spoken_at:
            raise ValueError("ended_at must be later than spoken_at")
        return self


class EvaluationUser(BaseModel):
    """한 팀에 속한 평가 대상 사용자와 모든 발언."""

    user_id: int = Field(gt=0)
    transcripts: list[EvaluationTranscript] = Field(default_factory=list)

    @model_validator(mode="after")
    def validate_transcript_ids(self) -> EvaluationUser:
        """사용자 안에서 발언 식별자가 중복되지 않도록 한다."""

        transcript_ids = [
            transcript.transcript_id for transcript in self.transcripts
        ]
        if len(transcript_ids) != len(set(transcript_ids)):
            raise ValueError("transcript_id values must be unique per user")
        return self


class EvaluationTeam(BaseModel):
    """찬성 또는 반대 팀의 평가 입력."""

    side: TeamSide
    team_name: str = Field(min_length=1, max_length=100)
    users: list[EvaluationUser] = Field(min_length=1)

    @model_validator(mode="after")
    def validate_user_ids(self) -> EvaluationTeam:
        """한 팀 안에서 사용자 식별자가 중복되지 않도록 한다."""

        user_ids = [user.user_id for user in self.users]
        if len(user_ids) != len(set(user_ids)):
            raise ValueError("user_id values must be unique per team")
        return self


class EvaluationRequest(BaseModel):
    """모든 STT 완료 후 생성하는 v1.9 LLM 평가 입력."""

    debate_room_id: int = Field(gt=0)
    topic: str = Field(min_length=1, max_length=500)
    format: str = Field(min_length=1, max_length=100)
    teams: list[EvaluationTeam] = Field(min_length=2, max_length=2)

    @model_validator(mode="after")
    def validate_references(self) -> EvaluationRequest:
        """양 진영과 사용자·발언 식별자의 전체 유일성을 검증한다."""

        sides = [team.side for team in self.teams]
        if set(sides) != {TeamSide.AFF, TeamSide.NEG}:
            raise ValueError("teams must contain AFF and NEG exactly once")

        user_ids = [user.user_id for team in self.teams for user in team.users]
        if len(user_ids) != len(set(user_ids)):
            raise ValueError("user_id values must be unique across teams")

        transcript_ids = [
            transcript.transcript_id
            for team in self.teams
            for user in team.users
            for transcript in user.transcripts
        ]
        if len(transcript_ids) != len(set(transcript_ids)):
            raise ValueError("transcript_id values must be unique across debate")
        return self


class TranscriptFeedback(BaseModel):
    """평가 기준의 근거가 되는 실제 발언 피드백."""

    transcript_id: int = Field(gt=0)
    quoted_text: str = Field(min_length=1)
    observation: str = Field(min_length=1)
    improvement: str = Field(min_length=1)
    suggested_phrase: str | None = Field(default=None, min_length=1)


class TeamCriterionResult(BaseModel):
    """팀 평가 기준 한 개의 결과."""

    criterion_code: TeamCriterionCode
    rating: Rating
    observation: str = Field(min_length=1)
    improvement: str = Field(min_length=1)
    transcript_feedbacks: list[TranscriptFeedback] = Field(
        default_factory=list,
        max_length=2,
    )

    @model_validator(mode="after")
    def validate_feedbacks(self) -> TeamCriterionResult:
        """근거 발언 중복과 판단 불가 결과의 근거 연결을 막는다."""

        transcript_ids = [
            feedback.transcript_id for feedback in self.transcript_feedbacks
        ]
        if len(transcript_ids) != len(set(transcript_ids)):
            raise ValueError(
                "team criterion transcript feedback ids must be unique"
            )
        if self.rating == Rating.NOT_ASSESSABLE and self.transcript_feedbacks:
            raise ValueError(
                "not assessable team criterion must not contain transcript feedbacks"
            )
        return self


class IndividualCriterionResult(BaseModel):
    """개인 평가 기준 한 개의 결과."""

    criterion_code: IndividualCriterionCode
    rating: Rating
    observation: str = Field(min_length=1)
    improvement: str = Field(min_length=1)
    transcript_feedbacks: list[TranscriptFeedback] = Field(
        default_factory=list,
        max_length=2,
    )

    @model_validator(mode="after")
    def validate_feedbacks(self) -> IndividualCriterionResult:
        """개인 기준의 근거 발언 중복과 판단 불가 근거를 막는다."""

        transcript_ids = [
            feedback.transcript_id for feedback in self.transcript_feedbacks
        ]
        if len(transcript_ids) != len(set(transcript_ids)):
            raise ValueError(
                "individual criterion transcript feedback ids must be unique"
            )
        if self.rating == Rating.NOT_ASSESSABLE and self.transcript_feedbacks:
            raise ValueError(
                "not assessable individual criterion must not contain "
                "transcript feedbacks"
            )
        return self


class UtteranceCriterionFeedback(BaseModel):
    """개별 발언에서 관찰한 한 가지 개인 평가 기준 피드백."""

    criterion_code: IndividualCriterionCode
    quoted_text: str = Field(min_length=1)
    observation: str = Field(min_length=1)
    improvement: str = Field(min_length=1)
    suggested_phrase: str | None = Field(default=None, min_length=1)


class IndividualUtteranceFeedback(BaseModel):
    """대상 학생의 주요 발언 하나에 대한 다시보기 피드백."""

    transcript_id: int = Field(gt=0)
    feedbacks: list[UtteranceCriterionFeedback] = Field(
        min_length=1,
        max_length=4,
    )

    @model_validator(mode="after")
    def validate_criterion_codes(self) -> IndividualUtteranceFeedback:
        codes = [feedback.criterion_code for feedback in self.feedbacks]
        if len(codes) != len(set(codes)):
            raise ValueError(
                "utterance feedback criterion codes must be unique"
            )
        return self


class TeamEvaluationResult(BaseModel):
    """한 팀의 전략 요약과 T1~T4 결과."""

    team_name: str = Field(min_length=1, max_length=100)
    side: TeamSide
    strategy_summary: str = Field(min_length=1)
    priority_improvement: str = Field(min_length=1)
    criteria: list[TeamCriterionResult] = Field(min_length=4, max_length=4)

    @model_validator(mode="after")
    def validate_criteria(self) -> TeamEvaluationResult:
        """T1~T4가 정확히 한 번씩 존재하는지 검증한다."""

        codes = [criterion.criterion_code for criterion in self.criteria]
        if set(codes) != set(TeamCriterionCode) or len(codes) != len(set(codes)):
            raise ValueError("team criteria must contain T1-T4 exactly once")
        return self


class TeamEvaluationBatchResult(BaseModel):
    """AI-009·010에서 생성하는 양 팀 요약 및 평가 결과."""

    debate_room_id: int = Field(gt=0)
    team_reports: list[TeamEvaluationResult] = Field(min_length=2, max_length=2)

    @model_validator(mode="after")
    def validate_team_reports(self) -> TeamEvaluationBatchResult:
        """AFF·NEG 결과가 정확히 한 번씩 존재하도록 한다."""

        sides = [report.side for report in self.team_reports]
        if set(sides) != {TeamSide.AFF, TeamSide.NEG} or len(sides) != len(
            set(sides)
        ):
            raise ValueError("team reports must contain AFF and NEG exactly once")
        return self


class IndividualEvaluationResult(BaseModel):
    """사용자 한 명의 P1~P4 통합 결과."""

    user_id: int = Field(gt=0)
    priority_improvement: str = Field(min_length=1)
    criteria: list[IndividualCriterionResult] = Field(min_length=4, max_length=4)
    utterance_feedbacks: list[IndividualUtteranceFeedback] = Field(
        default_factory=list,
        max_length=5,
    )
    growth_observation: GrowthObservation = Field(
        default_factory=empty_growth_observation
    )

    @model_validator(mode="after")
    def validate_criteria(self) -> IndividualEvaluationResult:
        """P1~P4가 정확히 한 번씩 존재하는지 검증한다."""

        codes = [criterion.criterion_code for criterion in self.criteria]
        if set(codes) != set(IndividualCriterionCode) or len(codes) != len(
            set(codes)
        ):
            raise ValueError("individual criteria must contain P1-P4 exactly once")
        transcript_ids = [
            feedback.transcript_id for feedback in self.utterance_feedbacks
        ]
        if len(transcript_ids) != len(set(transcript_ids)):
            raise ValueError(
                "individual utterance feedback transcript ids must be unique"
            )
        return self


class IndividualEvaluationBatchResult(BaseModel):
    """AI-011에서 생성하는 토론 참여자 전체의 개인 평가 결과."""

    debate_room_id: int = Field(gt=0)
    individual_reports: list[IndividualEvaluationResult] = Field(min_length=1)

    @model_validator(mode="after")
    def validate_individual_reports(self) -> IndividualEvaluationBatchResult:
        """동일한 사용자의 개인 결과가 중복되지 않도록 한다."""

        user_ids = [report.user_id for report in self.individual_reports]
        if len(user_ids) != len(set(user_ids)):
            raise ValueError("individual report user_id values must be unique")
        return self


class EvaluationResult(BaseModel):
    """LLM이 반환해야 하는 v1.9 최종 JSON 객체."""

    debate_room_id: int = Field(gt=0)
    team_reports: list[TeamEvaluationResult] = Field(min_length=2, max_length=2)
    individual_reports: list[IndividualEvaluationResult] = Field(min_length=1)

    @model_validator(mode="after")
    def validate_reports(self) -> EvaluationResult:
        """양 팀 결과와 사용자별 단일 결과를 검증한다."""

        sides = [report.side for report in self.team_reports]
        if set(sides) != {TeamSide.AFF, TeamSide.NEG}:
            raise ValueError("team_reports must contain AFF and NEG exactly once")

        user_ids = [report.user_id for report in self.individual_reports]
        if len(user_ids) != len(set(user_ids)):
            raise ValueError("individual report user_id values must be unique")
        return self
