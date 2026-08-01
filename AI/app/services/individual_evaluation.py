"""AI-011 대상 사용자별 P1~P4 평가와 실제 발언 근거 생성."""

from __future__ import annotations

import re

from app.clients.evaluation_llm import EvaluationLlmClient
from app.errors import EvaluationInvalidResponseError
from app.prompts.individual_evaluation import (
    build_individual_evaluation_prompts,
)
from app.schemas.evaluation import (
    EvaluationRequest,
    EvaluationTranscript,
    IndividualCriterionCode,
    IndividualCriterionResult,
    IndividualEvaluationBatchResult,
    IndividualEvaluationResult,
    Rating,
)
from app.services.structured_llm import StructuredLlmExecutor


class IndividualEvaluationError(Exception):
    """개인 평가 생성 또는 검증 실패의 기본 오류."""


class IndividualEvaluationResponseError(
    EvaluationInvalidResponseError,
    IndividualEvaluationError,
):
    """모델의 개인 평가 결과가 입력 계약과 일치하지 않을 때 발생한다."""


def _normalize_text(value: str) -> str:
    """인용문 검증을 위해 공백만 정규화한다."""

    return re.sub(r"\s+", " ", value).strip()


def _insufficient_individual_report(
    user_id: int,
) -> IndividualEvaluationResult:
    """완료 발언이 없는 사용자의 결과를 판단 불가로 구성한다."""

    criteria = [
        IndividualCriterionResult(
            criterion_code=criterion_code,
            rating=Rating.NOT_ASSESSABLE,
            observation=(
                "완료된 개인 발언이 없어 이 평가 기준의 수행 수준을 "
                "판단하기 어렵습니다."
            ),
            improvement=(
                "평가 가능한 발언이 확보된 뒤 해당 기준의 개선점을 "
                "안내할 수 있습니다."
            ),
            transcript_feedbacks=[],
        )
        for criterion_code in IndividualCriterionCode
    ]
    return IndividualEvaluationResult(
        user_id=user_id,
        priority_improvement=(
            "평가 자료가 충분하지 않아 우선 개선점을 제안하기 어렵습니다."
        ),
        criteria=criteria,
        utterance_feedbacks=[],
    )


def _user_transcripts(
    request: EvaluationRequest,
) -> dict[int, dict[int, EvaluationTranscript]]:
    """입력 발언을 사용자와 transcript_id로 색인한다."""

    return {
        user.user_id: {
            transcript.transcript_id: transcript
            for transcript in user.transcripts
        }
        for team in request.teams
        for user in team.users
    }


def validate_individual_evaluation_result(
    *,
    target_user_id: int,
    transcripts: dict[int, EvaluationTranscript],
    result: IndividualEvaluationResult,
) -> None:
    """대상 사용자와 개인 평가 근거 발언·인용 관계를 검증한다."""

    if result.user_id != target_user_id:
        raise IndividualEvaluationResponseError(
            "individual evaluation user_id does not match target user"
        )

    for criterion in result.criteria:
        for feedback in criterion.transcript_feedbacks:
            transcript = transcripts.get(feedback.transcript_id)
            if transcript is None:
                raise IndividualEvaluationResponseError(
                    "individual criterion feedback must reference a transcript "
                    "owned by the evaluated user"
                )
            if _normalize_text(feedback.quoted_text) not in _normalize_text(
                transcript.content
            ):
                raise IndividualEvaluationResponseError(
                    "quoted_text must appear in the referenced transcript"
                )

    expected_transcript_ids = set(transcripts)
    actual_transcript_ids = {
        feedback.transcript_id for feedback in result.utterance_feedbacks
    }
    if actual_transcript_ids != expected_transcript_ids:
        raise IndividualEvaluationResponseError(
            "utterance feedbacks must contain every transcript owned by the "
            "evaluated user exactly once"
        )

    for utterance_feedback in result.utterance_feedbacks:
        transcript = transcripts[utterance_feedback.transcript_id]
        for feedback in utterance_feedback.feedbacks:
            if _normalize_text(feedback.quoted_text) not in _normalize_text(
                transcript.content
            ):
                raise IndividualEvaluationResponseError(
                    "utterance feedback quoted_text must appear in the "
                    "referenced transcript"
                )


class IndividualEvaluationService:
    """참여자를 한 명씩 평가하고 토론 전체 개인 결과를 조립한다."""

    def __init__(
        self,
        client: EvaluationLlmClient,
        executor: StructuredLlmExecutor,
    ) -> None:
        self._client = client
        self._executor = executor

    async def evaluate_user(
        self,
        request: EvaluationRequest,
        target_user_id: int,
    ) -> IndividualEvaluationResult:
        """대상 사용자 한 명을 평가하고 자기 발언 근거만 허용한다."""

        transcripts_by_user = _user_transcripts(request)
        if target_user_id not in transcripts_by_user:
            raise ValueError("target_user_id must exist in evaluation request")

        target_transcripts = transcripts_by_user[target_user_id]
        if not target_transcripts:
            return _insufficient_individual_report(target_user_id)

        prompts = build_individual_evaluation_prompts(request, target_user_id)
        return await self._executor.execute(
            operation=lambda: self._client.generate_individual_evaluation(
                system_prompt=prompts.system_prompt,
                user_prompt=prompts.user_prompt,
            ),
            result_schema=IndividualEvaluationResult,
            semantic_validator=lambda generated: (
                validate_individual_evaluation_result(
                    target_user_id=target_user_id,
                    transcripts=target_transcripts,
                    result=generated,
                )
            ),
            operation_name="individual_evaluation",
        )

    async def evaluate_all(
        self,
        request: EvaluationRequest,
    ) -> IndividualEvaluationBatchResult:
        """입력 순서대로 모든 참여자의 개인 평가를 생성한다."""

        user_ids = [
            user.user_id for team in request.teams for user in team.users
        ]
        reports = [
            await self.evaluate_user(request, user_id) for user_id in user_ids
        ]
        return IndividualEvaluationBatchResult(
            debate_room_id=request.debate_room_id,
            individual_reports=reports,
        )
