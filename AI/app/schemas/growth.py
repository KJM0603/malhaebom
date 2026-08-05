"""AI-017 개인 누적 성장 리포트 입력·계산·출력 계약."""

from __future__ import annotations

from datetime import datetime
from enum import StrEnum

from pydantic import BaseModel, Field, model_validator

from app.schemas.evaluation import (
    IndividualCriterionCode,
    IndividualEvaluationResult,
)
from app.schemas.growth_observation import (
    GrowthMetricCode,
    GrowthObservation,
)


class MetricDirection(StrEnum):
    HIGHER_IS_BETTER = "higher_is_better"
    LOWER_IS_BETTER = "lower_is_better"


class GrowthStatus(StrEnum):
    IMPROVING = "improving"
    CONSISTENTLY_STRONG = "consistently_strong"
    STABLE = "stable"
    NEEDS_FOCUS = "needs_focus"
    DECLINING = "declining"
    INSUFFICIENT_EVIDENCE = "insufficient_evidence"


class GrowthReportStatus(StrEnum):
    READY = "ready"
    NOT_ELIGIBLE = "not_eligible"


class GrowthSessionInput(BaseModel):
    """누적 리포트 계산에 사용하는 완료된 개인 리포트 한 건."""

    individual_report_id: int = Field(gt=0)
    debate_room_id: int = Field(gt=0)
    completed_at: datetime
    observation: GrowthObservation


class IndividualReportHistoryItem(BaseModel):
    """Completed individual report metadata supplied by Backend."""

    individual_report_id: int = Field(gt=0)
    debate_room_id: int = Field(gt=0)
    completed_at: datetime
    report: IndividualEvaluationResult


class GrowthEvaluationRequest(BaseModel):
    """Backend가 AI-017에 전달할 한 사용자의 개인 리포트 이력."""

    user_id: int = Field(gt=0)
    sessions: list[GrowthSessionInput] = Field(default_factory=list)

    @model_validator(mode="after")
    def validate_session_ids(self) -> GrowthEvaluationRequest:
        report_ids = [
            session.individual_report_id for session in self.sessions
        ]
        debate_ids = [session.debate_room_id for session in self.sessions]
        if len(report_ids) != len(set(report_ids)):
            raise ValueError("individual_report_id values must be unique")
        if len(debate_ids) != len(set(debate_ids)):
            raise ValueError("debate_room_id values must be unique")
        return self


class MetricSessionValue(BaseModel):
    individual_report_id: int = Field(gt=0)
    debate_room_id: int = Field(gt=0)
    normalized_rate: float = Field(ge=0, le=1)
    opportunity_count: int = Field(ge=0)
    reliability: float = Field(ge=0, le=1)


class GrowthSessionAudit(BaseModel):
    individual_report_id: int = Field(gt=0)
    debate_room_id: int = Field(gt=0)
    completed_at: datetime
    reliability: float = Field(ge=0, le=1)
    preparation_type: str | None
    topic_difficulty: str | None
    role_codes: list[str]


class GrowthMetricAnalysis(BaseModel):
    """학생 문장을 생성하기 전의 결정적 지표 계산 결과."""

    metric_code: GrowthMetricCode
    criterion_code: IndividualCriterionCode
    direction: MetricDirection
    sufficient: bool
    window_rate: float | None = Field(default=None, ge=0, le=1)
    current_band: int | None = Field(default=None, ge=1, le=3)
    endpoint_delta: float | None = Field(default=None, ge=-1, le=1)
    weighted_slope: float | None = None
    growth_status: GrowthStatus
    session_values: list[MetricSessionValue]
    evidence_transcript_ids: list[int]
    limitations: list[str]


class GrowthCriterionAnalysis(BaseModel):
    """지표 판정을 기준 단위로 집계한 결정적 결과.

    LLM이 지표 단위 판정을 보고 기준 단위 상태를 추론하면 집계 규칙을 알 수
    없어 표현이 코드 판정과 어긋난다. 집계는 정책 엔진이 확정하고 LLM은 이
    값을 그대로 표현한다.
    """

    criterion_code: IndividualCriterionCode
    growth_status: GrowthStatus
    current_band: int | None = Field(default=None, ge=1, le=3)
    sufficient: bool
    source_metric_codes: list[GrowthMetricCode]
    insufficient_metric_codes: list[GrowthMetricCode]


class GrowthAnalysis(BaseModel):
    """최신 2~5건을 선택한 정책 엔진 결과이자 내부 감사 자료."""

    status: GrowthReportStatus
    user_id: int = Field(gt=0)
    required_session_count: int = 2
    session_count: int = Field(ge=0, le=5)
    source_individual_report_ids: list[int]
    source_debate_room_ids: list[int]
    window_from: datetime | None
    window_to: datetime | None
    growth_policy_version: str
    rubric_version: str | None
    observation_schema_version: str | None
    session_contexts: list[GrowthSessionAudit]
    metrics: list[GrowthMetricAnalysis]
    criteria: list[GrowthCriterionAnalysis]
    limitations: list[str]


class GrowthCriterionNarrative(BaseModel):
    criterion_code: IndividualCriterionCode
    growth_status: GrowthStatus
    observation: str = Field(min_length=1)
    student_message: str = Field(min_length=1)
    next_action: str = Field(min_length=1)
    suggested_phrase: str | None = Field(default=None, min_length=1)


class GrowthNarrativeResult(BaseModel):
    """LLM이 계산 없이 표현만 담당하는 학생용 문장."""

    consistent_strengths_summary: str = Field(min_length=1)
    notable_growth_summary: str = Field(min_length=1)
    priority_next_action: str = Field(min_length=1)
    overall_summary: str = Field(min_length=1)
    criteria: list[GrowthCriterionNarrative] = Field(
        min_length=4,
        max_length=4,
    )
    limitations: list[str]

    @model_validator(mode="after")
    def validate_criteria(self) -> GrowthNarrativeResult:
        codes = [criterion.criterion_code for criterion in self.criteria]
        if set(codes) != set(IndividualCriterionCode):
            raise ValueError("growth criteria must contain P1-P4 exactly once")
        if len(codes) != len(set(codes)):
            raise ValueError("growth criterion codes must be unique")
        return self


class GrowthCriterionReport(BaseModel):
    criterion_code: IndividualCriterionCode
    current_band: int | None = Field(default=None, ge=1, le=3)
    growth_status: GrowthStatus
    observation: str = Field(min_length=1)
    student_message: str = Field(min_length=1)
    next_action: str = Field(min_length=1)
    suggested_phrase: str | None = Field(default=None, min_length=1)


class GrowthPublicReport(BaseModel):
    user_id: int = Field(gt=0)
    session_count: int = Field(ge=2, le=5)
    window_from: datetime
    window_to: datetime
    consistent_strengths_summary: str = Field(min_length=1)
    notable_growth_summary: str = Field(min_length=1)
    priority_next_action: str = Field(min_length=1)
    overall_summary: str = Field(min_length=1)
    criteria: list[GrowthCriterionReport] = Field(
        min_length=4,
        max_length=4,
    )
    limitations: list[str]


class GrowthEvaluationResult(BaseModel):
    """Backend가 user_ai_report에 저장할 public/audit 묶음."""

    status: GrowthReportStatus
    current_session_count: int = Field(ge=0, le=5)
    required_session_count: int = 2
    source_individual_report_ids: list[int]
    public_report: GrowthPublicReport | None
    audit: GrowthAnalysis
    input_fingerprint: str | None
