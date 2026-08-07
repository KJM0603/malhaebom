"""LLM이 판단 내용만 반환하도록 제한한 provider 전용 평가 스키마."""

from __future__ import annotations

from pydantic import BaseModel, Field, model_validator

from app.schemas.evaluation import Rating
from app.schemas.growth_observation import GrowthMetricCode


class GeneratedEvidenceFeedback(BaseModel):
    """입력 배열의 근거 순번과 해당 근거에 대한 피드백."""

    transcript_index: int = Field(ge=0)
    observation: str = Field(min_length=1)
    improvement: str = Field(min_length=1)
    suggested_phrase: str | None = Field(default=None, min_length=1)


class GeneratedCriterion(BaseModel):
    """코드가 T1~T4 또는 P1~P4에 결합할 기준 평가 내용.

    필드 선언 순서는 생성 순서다.  strict Structured Outputs는 schema의
    property 순서대로 키를 생성하므로, `rating`을 앞에 두면 모델이 관찰을
    쓰기 전에 판정을 확정하고 뒤이어 그 판정을 정당화하는 문장을 쓴다.
    관찰과 개선점을 먼저 쓰게 해서 근거가 판정을 이끌도록 한다.

    `rating`은 `evidence_feedbacks`보다 앞에 둔다.  not_assessable이면 근거를
    비워야 하므로(아래 validator), 근거를 먼저 생성하면 판정과 충돌해 검증
    실패가 늘어난다.
    """

    observation: str = Field(min_length=1)
    improvement: str = Field(min_length=1)
    rating: Rating
    evidence_feedbacks: list[GeneratedEvidenceFeedback] = Field(
        default_factory=list,
        max_length=2,
    )

    @model_validator(mode="after")
    def validate_evidence(self) -> GeneratedCriterion:
        indexes = [
            feedback.transcript_index
            for feedback in self.evidence_feedbacks
        ]
        if len(indexes) != len(set(indexes)):
            raise ValueError("evidence transcript indexes must be unique")
        return self


def rating_evidence_error(criterion: GeneratedCriterion) -> str | None:
    """등급과 근거 유무의 정합성 위반 사유를 돌려준다.

    schema validator가 아니라 semantic 단계에서 검사한다. 판정이 구조적으로
    확정되는 기준(예: 대응 기회가 없는 P2)은 서비스가 모델 응답을 통째로
    버리므로, 버려질 내용 때문에 재시도를 소모하고 평가 전체가 실패하면
    안 되기 때문이다. 호출자가 기준별로 검사 여부를 정한다.
    """

    if criterion.rating == Rating.NOT_ASSESSABLE and criterion.evidence_feedbacks:
        return "not assessable criterion must not contain evidence"
    if criterion.rating != Rating.NOT_ASSESSABLE and not criterion.evidence_feedbacks:
        return "assessable criterion must contain at least one evidence feedback"
    return None


class GeneratedTeamReport(BaseModel):
    strategy_summary: str = Field(min_length=1)
    priority_improvement: str = Field(min_length=1)
    t1: GeneratedCriterion
    t2: GeneratedCriterion
    t3: GeneratedCriterion
    t4: GeneratedCriterion


class TeamEvaluationGenerationResult(BaseModel):
    """AFF·NEG의 확정 식별자를 제외한 팀 평가 생성 결과."""

    aff: GeneratedTeamReport
    neg: GeneratedTeamReport


class GeneratedUtteranceCriterionFeedback(BaseModel):
    observation: str = Field(min_length=1)
    improvement: str = Field(min_length=1)
    suggested_phrase: str | None = Field(default=None, min_length=1)


class GeneratedUtteranceFeedback(BaseModel):
    """LLM이 선정한 주요 발언과 P1~P4 발언별 피드백."""

    transcript_index: int = Field(ge=0)
    p1: GeneratedUtteranceCriterionFeedback | None
    p2: GeneratedUtteranceCriterionFeedback | None
    p3: GeneratedUtteranceCriterionFeedback | None
    p4: GeneratedUtteranceCriterionFeedback | None

    @model_validator(mode="after")
    def validate_at_least_one_feedback(
        self,
    ) -> GeneratedUtteranceFeedback:
        if all(
            feedback is None
            for feedback in (self.p1, self.p2, self.p3, self.p4)
        ):
            raise ValueError(
                "utterance must contain at least one criterion feedback"
            )
        return self


class GeneratedGrowthMetricObservation(BaseModel):
    """Provider counts and target transcript indexes for one metric."""

    metric_code: GrowthMetricCode
    success_count: int = Field(ge=0)
    opportunity_count: int = Field(ge=0)
    evidence_transcript_indexes: list[int] = Field(default_factory=list)

    @model_validator(mode="after")
    def validate_counts_and_indexes(
        self,
    ) -> GeneratedGrowthMetricObservation:
        if self.success_count > self.opportunity_count:
            raise ValueError("success_count must not exceed opportunity_count")
        if any(index < 0 for index in self.evidence_transcript_indexes):
            raise ValueError("evidence transcript indexes must be non-negative")
        if len(self.evidence_transcript_indexes) != len(
            set(self.evidence_transcript_indexes)
        ):
            raise ValueError("growth evidence transcript indexes must be unique")
        if self.opportunity_count == 0 and self.evidence_transcript_indexes:
            raise ValueError(
                "metric without opportunities must not contain evidence"
            )
        return self


class IndividualEvaluationGenerationResult(BaseModel):
    """사용자·기준·발언 식별자를 제외한 개인 평가 생성 결과."""

    priority_improvement: str = Field(min_length=1)
    p1: GeneratedCriterion
    p2: GeneratedCriterion
    p3: GeneratedCriterion
    p4: GeneratedCriterion
    utterance_feedbacks: list[GeneratedUtteranceFeedback] = Field(
        max_length=5,
    )
    growth_metrics: list[GeneratedGrowthMetricObservation]

    @model_validator(mode="after")
    def validate_growth_metrics(
        self,
    ) -> IndividualEvaluationGenerationResult:
        codes = [metric.metric_code for metric in self.growth_metrics]
        if set(codes) != set(GrowthMetricCode) or len(codes) != len(set(codes)):
            raise ValueError(
                "growth_metrics must contain every metric exactly once"
            )
        return self
