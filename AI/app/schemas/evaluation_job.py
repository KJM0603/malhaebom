"""검증 완료 후 evaluation job에 원자적으로 저장할 내부 결과."""

from pydantic import BaseModel, Field

from app.schemas.evaluation import (
    IndividualEvaluationResult,
    TeamEvaluationResult,
)
from app.schemas.individual_result import TranscriptFeedbackResult


class EvaluationJobResult(BaseModel):
    """팀·개인·발언별 결과가 모두 성공한 평가 결과."""

    debate_room_id: int = Field(gt=0)
    team_reports: list[TeamEvaluationResult] = Field(min_length=2, max_length=2)
    individual_reports: list[IndividualEvaluationResult] = Field(min_length=1)
    transcript_feedbacks: list[TranscriptFeedbackResult] = Field(
        default_factory=list
    )
