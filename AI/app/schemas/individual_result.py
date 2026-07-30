"""AI-016 개인 평가와 다시보기용 발언별 피드백 결과 계약."""

from __future__ import annotations

from pydantic import BaseModel, Field, model_validator

from app.schemas.evaluation import (
    IndividualCriterionCode,
    IndividualEvaluationResult,
)


class CriterionTranscriptFeedback(BaseModel):
    """발언 하나에 연결된 개인 평가 기준 피드백."""

    criterion_code: IndividualCriterionCode
    quoted_text: str = Field(min_length=1)
    observation: str = Field(min_length=1)
    improvement: str = Field(min_length=1)
    suggested_phrase: str | None = Field(default=None, min_length=1)


class TranscriptFeedbackResult(BaseModel):
    """토론 다시보기에서 발언 ID로 조회할 피드백 목록."""

    transcript_id: int = Field(gt=0)
    feedbacks: list[CriterionTranscriptFeedback] = Field(min_length=1)

    @model_validator(mode="after")
    def validate_feedbacks(self) -> TranscriptFeedbackResult:
        """한 발언에 같은 개인 기준 피드백이 중복되지 않도록 한다."""

        criterion_codes = [
            feedback.criterion_code for feedback in self.feedbacks
        ]
        if len(criterion_codes) != len(set(criterion_codes)):
            raise ValueError(
                "transcript feedback criterion_code values must be unique"
            )
        return self


class IndividualResultBundle(BaseModel):
    """개인 기준별 평가와 발언별 재배열 결과를 함께 전달한다."""

    debate_room_id: int = Field(gt=0)
    individual_reports: list[IndividualEvaluationResult] = Field(min_length=1)
    transcript_feedbacks: list[TranscriptFeedbackResult] = Field(
        default_factory=list
    )

    @model_validator(mode="after")
    def validate_users_and_transcripts(self) -> IndividualResultBundle:
        """사용자 결과와 발언별 결과 식별자의 중복을 막는다."""

        user_ids = [report.user_id for report in self.individual_reports]
        if len(user_ids) != len(set(user_ids)):
            raise ValueError("individual report user_id values must be unique")

        transcript_ids = [
            feedback.transcript_id for feedback in self.transcript_feedbacks
        ]
        if len(transcript_ids) != len(set(transcript_ids)):
            raise ValueError(
                "transcript feedback transcript_id values must be unique"
            )
        return self
