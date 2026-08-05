"""AI-017 누적 판정과 LLM 표현을 분리해 최종 결과를 조립한다."""

from __future__ import annotations

import hashlib
import json

from app.clients.evaluation_llm import EvaluationLlmClient
from app.errors import EvaluationInvalidResponseError
from app.prompts.growth_feedback import build_growth_feedback_prompts
from app.schemas.evaluation import IndividualCriterionCode
from app.schemas.growth import (
    GrowthAnalysis,
    GrowthCriterionReport,
    GrowthEvaluationRequest,
    GrowthEvaluationResult,
    GrowthNarrativeResult,
    GrowthPublicReport,
    GrowthReportStatus,
    GrowthStatus,
    IndividualReportHistoryItem,
)
from app.services.growth_history import build_growth_evaluation_request
from app.services.growth_policy import analyze_growth
from app.services.structured_llm import StructuredLlmExecutor


class GrowthFeedbackResponseError(EvaluationInvalidResponseError):
    """LLM 표현이 코드가 확정한 누적 상태와 다를 때 발생한다."""


def validate_growth_narrative(
    *,
    analysis: GrowthAnalysis,
    narrative: GrowthNarrativeResult,
) -> None:
    """LLM이 기준 코드나 코드 판정 상태를 변경하지 못하게 한다."""

    expected = {
        criterion.criterion_code: criterion.growth_status
        for criterion in analysis.criteria
    }
    actual = {
        criterion.criterion_code: criterion.growth_status
        for criterion in narrative.criteria
    }
    if actual != expected:
        raise GrowthFeedbackResponseError(
            "growth narrative statuses must match deterministic analysis"
        )


def _input_fingerprint(analysis: GrowthAnalysis) -> str:
    payload = {
        "user_id": analysis.user_id,
        "growth_policy_version": analysis.growth_policy_version,
        "rubric_version": analysis.rubric_version,
        "observation_schema_version": analysis.observation_schema_version,
        "source_individual_report_ids": (
            analysis.source_individual_report_ids
        ),
    }
    encoded = json.dumps(
        payload,
        ensure_ascii=False,
        sort_keys=True,
        separators=(",", ":"),
    ).encode("utf-8")
    return hashlib.sha256(encoded).hexdigest()


def _consistent_strengths_summary(
    *,
    analysis: GrowthAnalysis,
    narrative: GrowthNarrativeResult,
) -> str:
    """꾸준한 강점 판정이 없을 때 LLM의 과도한 단정을 차단한다."""

    if any(
        criterion.growth_status == GrowthStatus.CONSISTENTLY_STRONG
        for criterion in analysis.criteria
    ):
        return narrative.consistent_strengths_summary
    return (
        f"최근 {analysis.session_count}건의 기록에서는 여러 토론에 걸쳐 "
        "꾸준히 잘한다고 단정할 수 있는 항목이 아직 충분하지 않아요. "
        "최근 달라진 모습은 아래에서 확인해 보세요."
    )


def _notable_growth_summary(
    *,
    analysis: GrowthAnalysis,
    narrative: GrowthNarrativeResult,
) -> str:
    """변화 판정이 없을 때 LLM이 없는 성장을 단정하지 못하게 한다.

    improving은 창 전체에서 15%p 이상 오르고 최근이 일관될 때만 나온다. 그
    판정이 하나도 없으면 달라졌다고 쓸 근거가 없다.
    """

    if any(
        criterion.growth_status == GrowthStatus.IMPROVING
        for criterion in analysis.criteria
    ):
        return narrative.notable_growth_summary
    return (
        f"최근 {analysis.session_count}건의 기록만으로는 뚜렷하게 달라졌다고 "
        "말할 수 있는 항목이 아직 없어요. 아래 실행 행동을 다음 토론에서 "
        "해 보면 달라지는 모습을 확인할 수 있어요."
    )


class GrowthFeedbackService:
    """최신 개인 리포트 2~5건으로 안전한 누적 리포트를 생성한다."""

    def __init__(
        self,
        client: EvaluationLlmClient,
        executor: StructuredLlmExecutor,
    ) -> None:
        self._client = client
        self._executor = executor

    async def generate(
        self,
        request: GrowthEvaluationRequest,
    ) -> GrowthEvaluationResult:
        analysis = analyze_growth(request)
        if analysis.status == GrowthReportStatus.NOT_ELIGIBLE:
            return GrowthEvaluationResult(
                status=analysis.status,
                current_session_count=analysis.session_count,
                source_individual_report_ids=(
                    analysis.source_individual_report_ids
                ),
                public_report=None,
                audit=analysis,
                input_fingerprint=None,
            )

        prompts = build_growth_feedback_prompts(analysis)
        narrative = await self._executor.execute(
            operation=lambda: self._client.generate_growth_feedback(
                system_prompt=prompts.system_prompt,
                user_prompt=prompts.user_prompt,
            ),
            result_schema=GrowthNarrativeResult,
            semantic_validator=lambda generated: validate_growth_narrative(
                analysis=analysis,
                narrative=generated,
            ),
            operation_name="individual_growth_feedback",
        )
        narratives_by_code = {
            criterion.criterion_code: criterion
            for criterion in narrative.criteria
        }
        decisions_by_code = {
            criterion.criterion_code: criterion
            for criterion in analysis.criteria
        }
        criteria = []
        for code in IndividualCriterionCode:
            generated = narratives_by_code[code]
            decided = decisions_by_code[code]
            criteria.append(
                GrowthCriterionReport(
                    criterion_code=code,
                    current_band=decided.current_band,
                    growth_status=decided.growth_status,
                    observation=generated.observation,
                    student_message=generated.student_message,
                    next_action=generated.next_action,
                    suggested_phrase=generated.suggested_phrase,
                )
            )

        if analysis.window_from is None or analysis.window_to is None:
            raise RuntimeError("ready growth analysis must have a time window")
        public_report = GrowthPublicReport(
            user_id=analysis.user_id,
            session_count=analysis.session_count,
            window_from=analysis.window_from,
            window_to=analysis.window_to,
            consistent_strengths_summary=(
                _consistent_strengths_summary(
                    analysis=analysis,
                    narrative=narrative,
                )
            ),
            notable_growth_summary=(
                _notable_growth_summary(
                    analysis=analysis,
                    narrative=narrative,
                )
            ),
            priority_next_action=narrative.priority_next_action,
            overall_summary=narrative.overall_summary,
            criteria=criteria,
            limitations=narrative.limitations,
        )
        return GrowthEvaluationResult(
            status=GrowthReportStatus.READY,
            current_session_count=analysis.session_count,
            source_individual_report_ids=(
                analysis.source_individual_report_ids
            ),
            public_report=public_report,
            audit=analysis,
            input_fingerprint=_input_fingerprint(analysis),
        )

    async def generate_from_reports(
        self,
        *,
        user_id: int,
        reports: list[IndividualReportHistoryItem],
    ) -> GrowthEvaluationResult:
        """Generate a report directly from completed individual reports."""

        request = build_growth_evaluation_request(
            user_id=user_id,
            reports=reports,
        )
        return await self.generate(request)
