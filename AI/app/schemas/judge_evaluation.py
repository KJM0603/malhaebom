"""LLM-as-a-Judge 실험용 판정 스키마.

Judge가 실제 transcript_id를 직접 생성하면 Judge 자신도 ID를 환각할 수
있으므로, 후보 평가와 동일하게 입력에 표시된 순번(index)만 반환하게 하고
코드가 검증한다. criterion_code는 반환하지 않는다 — 고정 필드(p1~p4,
t1~t4)에 코드가 결합한다.
"""

from __future__ import annotations

from enum import Enum

from pydantic import BaseModel, Field, model_validator

from app.schemas.evaluation import Rating

# v1은 후보가 받는 공통 규칙(자료 부족 판정, 조각 발언 처리)을 누락해
# 조각 발언을 수행 실패로 오판했다. v2는 COMMON_EVALUATION_POLICY 전문과
# 소유권 규칙을 포함한다. v1로 생성한 판정은 비교에 사용하지 않는다.
JUDGE_RUBRIC_VERSION = "judge-rubric-v2"


class JudgeRatingAssessment(str, Enum):
    """후보 등급이 독립 판정 대비 적절한지에 대한 평가."""

    APPROPRIATE = "appropriate"
    TOO_HIGH = "too_high"
    TOO_LOW = "too_low"


class JudgeEvidenceAssessment(str, Enum):
    """후보가 사용한 근거 발언의 관련성 평가."""

    RELEVANT = "relevant"
    PARTIALLY_RELEVANT = "partially_relevant"
    IRRELEVANT = "irrelevant"
    NO_EVIDENCE = "no_evidence"


class JudgeFeedbackQuality(str, Enum):
    """학생용 피드백 문장이 발언에 근거하고 실행 가능한지 평가."""

    STRONG = "strong"
    PARTIAL = "partial"
    NEEDS_IMPROVEMENT = "needs_improvement"


class JudgeCriterionJudgement(BaseModel):
    """한 기준에 대한 Judge의 독립 판정과 후보 결과 평가.

    필드 선언 순서는 생성 순서다. 독립 판정(reference_*)을 후보 평가
    필드보다 앞에 두어 Judge가 후보 등급에 정박하기 전에 전사문과
    루브릭만으로 스스로 판정하게 한다.
    """

    reference_rating: Rating
    reference_evidence_indexes: list[int] = Field(default_factory=list)
    candidate_rating: Rating
    rating_assessment: JudgeRatingAssessment
    candidate_evidence_assessment: JudgeEvidenceAssessment
    not_assessable_error: bool
    feedback_quality: JudgeFeedbackQuality
    reason: str = Field(min_length=1)

    @model_validator(mode="after")
    def validate_reference_evidence(self) -> JudgeCriterionJudgement:
        indexes = self.reference_evidence_indexes
        if any(index < 0 for index in indexes):
            raise ValueError("reference evidence indexes must be non-negative")
        if len(indexes) != len(set(indexes)):
            raise ValueError("reference evidence indexes must be unique")
        if self.reference_rating == Rating.NOT_ASSESSABLE and indexes:
            raise ValueError(
                "not assessable reference must not contain evidence"
            )
        if self.reference_rating != Rating.NOT_ASSESSABLE and not indexes:
            raise ValueError(
                "assessable reference must contain at least one evidence index"
            )
        return self


class IndividualJudgeResult(BaseModel):
    """대상 사용자 1명 × 후보 결과 1개에 대한 P1~P4 판정."""

    p1: JudgeCriterionJudgement
    p2: JudgeCriterionJudgement
    p3: JudgeCriterionJudgement
    p4: JudgeCriterionJudgement


class TeamJudgeResult(BaseModel):
    """팀 1개 × 후보 결과 1개에 대한 T1~T4 판정."""

    t1: JudgeCriterionJudgement
    t2: JudgeCriterionJudgement
    t3: JudgeCriterionJudgement
    t4: JudgeCriterionJudgement


def validate_judge_result(
    result: IndividualJudgeResult | TeamJudgeResult,
    *,
    transcript_count: int,
) -> None:
    """Judge의 근거 index가 입력 발언 범위 안에 있는지 검증한다.

    개인 평가는 대상 사용자 발언만, 팀 평가는 해당 팀 발언만 순번으로
    제공되므로 범위 검증이 곧 소유 검증이다.
    """

    field_names = (
        ("p1", "p2", "p3", "p4")
        if isinstance(result, IndividualJudgeResult)
        else ("t1", "t2", "t3", "t4")
    )
    for field_name in field_names:
        judgement: JudgeCriterionJudgement = getattr(result, field_name)
        if any(
            index >= transcript_count
            for index in judgement.reference_evidence_indexes
        ):
            raise ValueError(
                "judge evidence index is outside the input transcript list"
            )
