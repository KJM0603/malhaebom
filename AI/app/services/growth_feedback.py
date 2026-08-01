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
    GrowthMetricAnalysis,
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


_STATUS_PRIORITY = {
    GrowthStatus.DECLINING: 0,
    GrowthStatus.NEEDS_FOCUS: 1,
    GrowthStatus.IMPROVING: 2,
    GrowthStatus.CONSISTENTLY_STRONG: 3,
    GrowthStatus.STABLE: 4,
    GrowthStatus.INSUFFICIENT_EVIDENCE: 5,
}


def _criterion_metrics(
    analysis: GrowthAnalysis,
    criterion_code: IndividualCriterionCode,
) -> list[GrowthMetricAnalysis]:
    return [
        metric
        for metric in analysis.metrics
        if metric.criterion_code == criterion_code
    ]


def _criterion_status(metrics: list[GrowthMetricAnalysis]) -> GrowthStatus:
    sufficient = [metric for metric in metrics if metric.sufficient]
    if not sufficient:
        return GrowthStatus.INSUFFICIENT_EVIDENCE
    return min(
        (metric.growth_status for metric in sufficient),
        key=lambda status: _STATUS_PRIORITY[status],
    )


def _criterion_band(metrics: list[GrowthMetricAnalysis]) -> int | None:
    rates = [
        metric.window_rate
        for metric in metrics
        if metric.sufficient and metric.window_rate is not None
    ]
    if not rates:
        return None
    average = sum(rates) / len(rates)
    if average >= 0.80:
        return 3
    if average >= 0.50:
        return 2
    return 1


def validate_growth_narrative(
    *,
    analysis: GrowthAnalysis,
    narrative: GrowthNarrativeResult,
) -> None:
    """LLM이 기준 코드나 코드 판정 상태를 변경하지 못하게 한다."""

    expected = {
        code: _criterion_status(_criterion_metrics(analysis, code))
        for code in IndividualCriterionCode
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
        for criterion in narrative.criteria
    ):
        return narrative.consistent_strengths_summary
    return (
        f"최근 {analysis.session_count}건의 기록에서는 여러 토론에 걸쳐 "
        "꾸준히 잘한다고 단정할 수 있는 항목이 아직 충분하지 않아요. "
        "최근 달라진 모습은 아래 성장 내용에서 확인해 보세요."
    )


class GrowthFeedbackService:
    """최신 개인 리포트 3~5건으로 안전한 누적 리포트를 생성한다."""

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
        criteria = []
        for code in IndividualCriterionCode:
            generated = narratives_by_code[code]
            criteria.append(
                GrowthCriterionReport(
                    criterion_code=code,
                    current_band=_criterion_band(
                        _criterion_metrics(analysis, code)
                    ),
                    growth_status=generated.growth_status,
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
            notable_growth_summary=narrative.notable_growth_summary,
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
