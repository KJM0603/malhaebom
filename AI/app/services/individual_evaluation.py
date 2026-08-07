"""AI-011 대상 사용자별 P1~P4 평가와 실제 발언 근거 생성."""

from __future__ import annotations

import asyncio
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
    IndividualUtteranceFeedback,
    Rating,
    TranscriptFeedback,
    UtteranceCriterionFeedback,
)
from app.schemas.evaluation_generation import (
    GeneratedCriterion,
    IndividualEvaluationGenerationResult,
    rating_evidence_error,
)
from app.schemas.growth_observation import (
    GROWTH_OBSERVATION_SCHEMA_VERSION,
    RUBRIC_VERSION,
    GrowthMetricCode,
    GrowthObservation,
    SessionMetricObservation,
    empty_growth_observation,
)
from app.services.debate_structure import (
    ResponseOpportunity,
    response_opportunity,
)
from app.services.evaluation_material import (
    assess_transcript_text,
    has_assessable_material,
    key_utterance_limit,
)
from app.services.structured_llm import StructuredLlmExecutor
from app.services.student_text import (
    replace_side_codes,
    replace_side_codes_optional,
)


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
    *,
    has_transcripts: bool = False,
) -> IndividualEvaluationResult:
    """자료가 없는 사용자의 결과를 판단 불가로 구성한다."""

    # 학생용 문장 규칙은 "수행", "단편적" 같은 평가 용어를 금지한다.
    # 기준마다 무엇을 살펴볼 수 없었는지가 다르므로 문구를 분화한다
    # (네 기준에 같은 문장이 복사되는 것은 Judge 검수에서 지적된 사항).
    reasons = {
        IndividualCriterionCode.P1: "주장과 근거를",
        IndividualCriterionCode.P2: "상대 의견에 어떻게 답했는지를",
        IndividualCriterionCode.P3: "맡은 역할을 어떻게 해냈는지를",
        IndividualCriterionCode.P4: "말하는 표현을",
    }
    prefix = (
        "완료된 발언이 없어서"
        if not has_transcripts
        else "발언이 비어 있거나 너무 짧아서"
    )

    criteria = [
        IndividualCriterionResult(
            criterion_code=criterion_code,
            rating=Rating.NOT_ASSESSABLE,
            observation=(
                f"{prefix} {reasons[criterion_code]} 살펴보기 어려워요."
            ),
            improvement=(
                "평가 가능한 발언이 확보된 뒤 해당 기준의 개선점을 "
                "안내할 수 있어요."
            ),
            transcript_feedbacks=[],
        )
        for criterion_code in IndividualCriterionCode
    ]
    return IndividualEvaluationResult(
        user_id=user_id,
        priority_improvement=(
            "평가 자료가 충분하지 않아 우선 개선점을 제안하기 어려워요."
        ),
        criteria=criteria,
        utterance_feedbacks=[],
        growth_observation=empty_growth_observation(),
    )


# 대응 기회 자체가 없던 토론의 P2 문구. 수행이 나빴다는 뜻이 아니라
# 판단할 기회가 없었다는 뜻이 드러나야 하고, 사유별로 사실이 달라진다.
_NO_RESPONSE_OPPORTUNITY_OBSERVATIONS = {
    ResponseOpportunity.NO_OPPONENT_MATERIAL: (
        "상대 팀에서 답할 만한 발언이 확인되지 않아, 상대 의견에 답하는 "
        "모습을 살펴보기 어려웠어요."
    ),
    ResponseOpportunity.ONLY_BEFORE_OPPONENT: (
        "상대 팀보다 먼저 말하는 차례만 있어서, 상대 의견에 답하는 모습을 "
        "확인할 기회가 없었어요."
    ),
}
_NO_RESPONSE_OPPORTUNITY_IMPROVEMENT = (
    "다음 토론에서 질문이나 반론 차례가 생기면 상대 의견에 직접 답해 보세요."
)
# 최우선 개선점을 다시 고를 때의 우선순위. 개선이 시급한 등급이 먼저다.
_PRIORITY_SEVERITY = {
    Rating.NEEDS_IMPROVEMENT: 0,
    Rating.PARTIAL: 1,
    Rating.STRONG: 2,
}
# 상대 발언에 대응하는 행동을 세는 지표들. 대응 기회가 없으면 기회 수가
# 0이어야 하며, 그렇지 않으면 성장 이력에 없는 기회가 누적된다.
_RESPONSE_METRIC_CODES = frozenset(
    {
        GrowthMetricCode.DIRECT_RESPONSE,
        GrowthMetricCode.TOPIC_SHIFT,
        GrowthMetricCode.ACCURATE_REBUTTAL,
    }
)


def _replacement_priority_improvement(
    criteria: list[IndividualCriterionResult],
) -> str | None:
    """남은 평가 가능 기준에서 최우선 개선점을 다시 고른다.

    모델의 priority_improvement가 P2 판정에서 나왔다면 "상대 의견에 답하는
    연습이 필요해요"처럼 관찰되지 않은 결함을 지적하게 되어 판단 불가와
    모순된다. 어느 기준에서 나온 문장인지 알 수 있는 구조가 없어서, 남은
    기준 중 가장 시급한 것의 개선점으로 결정적으로 대체한다.
    """

    candidates = [
        criterion
        for criterion in criteria
        if criterion.rating != Rating.NOT_ASSESSABLE
    ]
    if not candidates:
        return None
    candidates.sort(
        key=lambda criterion: (
            _PRIORITY_SEVERITY[criterion.rating],
            criterion.criterion_code,
        )
    )
    return candidates[0].improvement


def _without_response_opportunity(
    result: IndividualEvaluationResult,
    opportunity: ResponseOpportunity,
) -> IndividualEvaluationResult:
    """대응 기회가 없던 토론의 P2를 판단 불가로 확정한다.

    모델이 P2를 수행 실패로 판정했더라도 입력에서 대응 기회가 없었음이
    확정되면 결과를 덮어쓴다. 판정만 바꾸면 근거·주요 발언·성장 지표·
    최우선 개선점이 서로 어긋나므로 함께 정리한다.
    """

    criteria = [
        (
            IndividualCriterionResult(
                criterion_code=IndividualCriterionCode.P2,
                rating=Rating.NOT_ASSESSABLE,
                observation=_NO_RESPONSE_OPPORTUNITY_OBSERVATIONS[opportunity],
                improvement=_NO_RESPONSE_OPPORTUNITY_IMPROVEMENT,
                transcript_feedbacks=[],
            )
            if criterion.criterion_code == IndividualCriterionCode.P2
            else criterion
        )
        for criterion in result.criteria
    ]

    utterance_feedbacks = []
    for utterance_feedback in result.utterance_feedbacks:
        kept = [
            feedback
            for feedback in utterance_feedback.feedbacks
            if feedback.criterion_code != IndividualCriterionCode.P2
        ]
        if not kept:
            continue
        utterance_feedbacks.append(
            IndividualUtteranceFeedback(
                transcript_id=utterance_feedback.transcript_id,
                feedbacks=kept,
            )
        )

    observation = result.growth_observation
    metrics = [
        (
            SessionMetricObservation(
                metric_code=metric.metric_code,
                success_count=0,
                opportunity_count=0,
                evidence_transcript_ids=[],
            )
            if metric.metric_code in _RESPONSE_METRIC_CODES
            else metric
        )
        for metric in observation.metrics
    ]
    assessable_count = sum(
        criterion.rating != Rating.NOT_ASSESSABLE for criterion in criteria
    )
    return IndividualEvaluationResult(
        user_id=result.user_id,
        priority_improvement=(
            _replacement_priority_improvement(criteria)
            or _NO_RESPONSE_OPPORTUNITY_IMPROVEMENT
        ),
        criteria=criteria,
        utterance_feedbacks=utterance_feedbacks,
        growth_observation=GrowthObservation(
            rubric_version=observation.rubric_version,
            observation_schema_version=observation.observation_schema_version,
            session_reliability=(
                assessable_count / len(IndividualCriterionCode)
            ),
            preparation_type=observation.preparation_type,
            topic_difficulty=observation.topic_difficulty,
            role_codes=observation.role_codes,
            metrics=metrics,
        ),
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


def _ordered_user_transcripts(
    request: EvaluationRequest,
) -> dict[int, list[EvaluationTranscript]]:
    return {
        user.user_id: sorted(
            user.transcripts,
            key=lambda transcript: (
                transcript.stage_order,
                transcript.spoken_at,
                transcript.transcript_id,
            ),
        )
        for team in request.teams
        for user in team.users
    }


def _validate_generated_individual_result(
    generated: IndividualEvaluationGenerationResult,
    transcripts: list[EvaluationTranscript],
    overridden_fields: frozenset[str] = frozenset(),
) -> None:
    """모델 응답의 참조 관계를 검사한다.

    `overridden_fields`는 서비스가 결과를 통째로 덮어쓸 기준이다. 버려질
    내용의 정합성 위반으로 재시도를 소모하고 평가 전체가 실패하지 않도록
    등급·근거 정합성 검사에서 제외한다. 근거 index 범위 검사는 조립
    단계에서 실제로 참조되므로 제외하지 않는다.
    """

    transcript_count = len(transcripts)
    for field_name in ("p1", "p2", "p3", "p4"):
        criterion = getattr(generated, field_name)
        if any(
            evidence.transcript_index >= transcript_count
            for evidence in criterion.evidence_feedbacks
        ):
            raise IndividualEvaluationResponseError(
                "individual evidence index is outside the target transcript "
                "list"
            )
        if field_name in overridden_fields:
            continue
        evidence_error = rating_evidence_error(criterion)
        if evidence_error is not None:
            raise IndividualEvaluationResponseError(evidence_error)

    selected_indexes = [
        feedback.transcript_index
        for feedback in generated.utterance_feedbacks
    ]
    if any(index >= transcript_count for index in selected_indexes):
        raise IndividualEvaluationResponseError(
            "key utterance index is outside the target transcript list"
        )
    if len(selected_indexes) != len(set(selected_indexes)):
        raise IndividualEvaluationResponseError(
            "key utterance indexes must be unique"
        )
    if len(selected_indexes) > key_utterance_limit(transcripts):
        raise IndividualEvaluationResponseError(
            "key utterance count exceeds the v1.11 participant limit"
        )

    normalized_selected_texts: list[str] = []
    for feedback in generated.utterance_feedbacks:
        transcript = transcripts[feedback.transcript_index]
        if not assess_transcript_text(transcript.content).is_sufficient:
            raise IndividualEvaluationResponseError(
                "non-substantive transcript must not be a key utterance"
            )
        normalized_selected_texts.append(
            _normalize_text(transcript.content).casefold()
        )
        for field_name in ("p1", "p2", "p3", "p4"):
            utterance_criterion = getattr(feedback, field_name)
            criterion = getattr(generated, field_name)
            if (
                utterance_criterion is not None
                and criterion.rating == Rating.NOT_ASSESSABLE
            ):
                raise IndividualEvaluationResponseError(
                    "not assessable criterion must not have key utterance "
                    "feedback"
                )
    if len(normalized_selected_texts) != len(set(normalized_selected_texts)):
        raise IndividualEvaluationResponseError(
            "duplicate transcript content must not be selected repeatedly"
        )

    if any(
        index >= transcript_count
        for metric in generated.growth_metrics
        for index in metric.evidence_transcript_indexes
    ):
        raise IndividualEvaluationResponseError(
            "growth evidence index is outside the target transcript list"
        )


def _assemble_generated_criterion(
    *,
    criterion_code: IndividualCriterionCode,
    generated: GeneratedCriterion,
    transcripts: list[EvaluationTranscript],
) -> IndividualCriterionResult:
    return IndividualCriterionResult(
        criterion_code=criterion_code,
        rating=generated.rating,
        observation=replace_side_codes(generated.observation),
        improvement=replace_side_codes(generated.improvement),
        transcript_feedbacks=[
            TranscriptFeedback(
                transcript_id=transcripts[item.transcript_index].transcript_id,
                quoted_text=transcripts[item.transcript_index].content,
                observation=replace_side_codes(item.observation),
                improvement=replace_side_codes(item.improvement),
                suggested_phrase=replace_side_codes_optional(
                    item.suggested_phrase
                ),
            )
            for item in generated.evidence_feedbacks
        ],
    )


def _assemble_generated_individual_result(
    *,
    target_user_id: int,
    generated: IndividualEvaluationGenerationResult,
    transcripts: list[EvaluationTranscript],
) -> IndividualEvaluationResult:
    criteria = [
        _assemble_generated_criterion(
            criterion_code=criterion_code,
            generated=getattr(generated, field_name),
            transcripts=transcripts,
        )
        for criterion_code, field_name in (
            (IndividualCriterionCode.P1, "p1"),
            (IndividualCriterionCode.P2, "p2"),
            (IndividualCriterionCode.P3, "p3"),
            (IndividualCriterionCode.P4, "p4"),
        )
    ]
    utterance_feedbacks = []
    for generated_feedback in sorted(
        generated.utterance_feedbacks,
        key=lambda feedback: feedback.transcript_index,
    ):
        transcript = transcripts[generated_feedback.transcript_index]
        feedbacks = []
        for criterion_code, field_name in (
            (IndividualCriterionCode.P1, "p1"),
            (IndividualCriterionCode.P2, "p2"),
            (IndividualCriterionCode.P3, "p3"),
            (IndividualCriterionCode.P4, "p4"),
        ):
            item = getattr(generated_feedback, field_name)
            if item is None:
                continue
            feedbacks.append(
                UtteranceCriterionFeedback(
                    criterion_code=criterion_code,
                    quoted_text=transcript.content,
                    observation=replace_side_codes(item.observation),
                    improvement=replace_side_codes(item.improvement),
                    suggested_phrase=replace_side_codes_optional(
                        item.suggested_phrase
                    ),
                )
            )
        utterance_feedbacks.append(
            IndividualUtteranceFeedback(
                transcript_id=transcript.transcript_id,
                feedbacks=feedbacks,
            )
        )
    assessable_count = sum(
        criterion.rating != Rating.NOT_ASSESSABLE for criterion in criteria
    )
    role_codes = list(dict.fromkeys(transcript.role for transcript in transcripts))
    growth_observation = GrowthObservation(
        rubric_version=RUBRIC_VERSION,
        observation_schema_version=GROWTH_OBSERVATION_SCHEMA_VERSION,
        session_reliability=assessable_count / len(IndividualCriterionCode),
        role_codes=role_codes,
        metrics=[
            SessionMetricObservation(
                metric_code=metric.metric_code,
                success_count=metric.success_count,
                opportunity_count=metric.opportunity_count,
                evidence_transcript_ids=[
                    transcripts[index].transcript_id
                    for index in metric.evidence_transcript_indexes
                ],
            )
            for metric in generated.growth_metrics
        ],
    )
    return IndividualEvaluationResult(
        user_id=target_user_id,
        priority_improvement=replace_side_codes(
            generated.priority_improvement
        ),
        criteria=criteria,
        utterance_feedbacks=utterance_feedbacks,
        growth_observation=growth_observation,
    )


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
    if not actual_transcript_ids.issubset(expected_transcript_ids):
        raise IndividualEvaluationResponseError(
            "key utterance feedback must reference a transcript owned by the "
            "evaluated user"
        )
    if len(result.utterance_feedbacks) > key_utterance_limit(
        transcripts.values()
    ):
        raise IndividualEvaluationResponseError(
            "key utterance count exceeds the v1.11 participant limit"
        )

    criteria_by_code = {
        criterion.criterion_code: criterion for criterion in result.criteria
    }
    selected_texts: list[str] = []
    for utterance_feedback in result.utterance_feedbacks:
        transcript = transcripts[utterance_feedback.transcript_id]
        if not assess_transcript_text(transcript.content).is_sufficient:
            raise IndividualEvaluationResponseError(
                "non-substantive transcript must not have utterance feedback"
            )
        selected_texts.append(_normalize_text(transcript.content).casefold())
        for feedback in utterance_feedback.feedbacks:
            if (
                criteria_by_code[feedback.criterion_code].rating
                == Rating.NOT_ASSESSABLE
            ):
                raise IndividualEvaluationResponseError(
                    "not assessable criterion must not have utterance feedback"
                )
            if _normalize_text(feedback.quoted_text) not in _normalize_text(
                transcript.content
            ):
                raise IndividualEvaluationResponseError(
                    "utterance feedback quoted_text must appear in the "
                    "referenced transcript"
                )
    if len(selected_texts) != len(set(selected_texts)):
        raise IndividualEvaluationResponseError(
            "duplicate transcript content must not be selected repeatedly"
        )

    for metric in result.growth_observation.metrics:
        if any(
            transcript_id not in transcripts
            for transcript_id in metric.evidence_transcript_ids
        ):
            raise IndividualEvaluationResponseError(
                "growth evidence must reference a transcript owned by the "
                "evaluated user"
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
        ordered_transcripts_by_user = _ordered_user_transcripts(request)
        if target_user_id not in transcripts_by_user:
            raise ValueError("target_user_id must exist in evaluation request")

        target_transcripts = transcripts_by_user[target_user_id]
        if not target_transcripts:
            return _insufficient_individual_report(target_user_id)

        # A transcript row is not sufficient evidence.  Short-circuit blank
        # and fragment-only input before the LLM can misread it as a missed
        # performance opportunity and return needs_improvement.
        if not has_assessable_material(target_transcripts.values()):
            return _insufficient_individual_report(
                target_user_id,
                has_transcripts=True,
            )

        prompts = build_individual_evaluation_prompts(request, target_user_id)
        ordered_target_transcripts = ordered_transcripts_by_user[target_user_id]
        # 대응 기회가 없으면 P2는 모델 응답과 무관하게 확정된다. 버려질
        # P2 때문에 재시도가 소모되지 않도록 검증에서 먼저 제외한다.
        opportunity = response_opportunity(request, target_user_id)
        overridden_fields = (
            frozenset()
            if opportunity == ResponseOpportunity.POSSIBLE
            else frozenset({"p2"})
        )
        generated = await self._executor.execute(
            operation=lambda: self._client.generate_individual_evaluation(
                system_prompt=prompts.system_prompt,
                user_prompt=prompts.user_prompt,
            ),
            result_schema=IndividualEvaluationGenerationResult,
            semantic_validator=lambda value: (
                _validate_generated_individual_result(
                    value,
                    ordered_target_transcripts,
                    overridden_fields,
                )
            ),
            operation_name="individual_evaluation",
        )
        result = _assemble_generated_individual_result(
            target_user_id=target_user_id,
            generated=generated,
            transcripts=ordered_target_transcripts,
        )
        # 대응 기회의 존재 여부는 판단 대상이 아니라 입력에서 확정되는
        # 사실이다. 모델이 없는 기회를 있다고 판정해도 여기서 되돌린다.
        if opportunity != ResponseOpportunity.POSSIBLE:
            result = _without_response_opportunity(result, opportunity)
        validate_individual_evaluation_result(
            target_user_id=target_user_id,
            transcripts=target_transcripts,
            result=result,
        )
        return result

    async def evaluate_all(
        self,
        request: EvaluationRequest,
    ) -> IndividualEvaluationBatchResult:
        """모든 참여자의 개인 평가를 동시에 생성하고 입력 순서로 반환한다."""

        user_ids = [
            user.user_id for team in request.teams for user in team.users
        ]
        # 사용자별 평가는 서로 독립이므로 GMS 호출을 병렬로 보낸다.
        # gather는 입력 순서를 보존하므로 기존 순차 결과와 순서가 같다.
        reports = list(
            await asyncio.gather(
                *(
                    self.evaluate_user(request, user_id)
                    for user_id in user_ids
                )
            )
        )
        return IndividualEvaluationBatchResult(
            debate_room_id=request.debate_room_id,
            individual_reports=reports,
        )
