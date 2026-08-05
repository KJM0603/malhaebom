"""AI-017 누적 정책과 표현 계층의 합성 데이터 검증."""

from __future__ import annotations

import asyncio
from datetime import datetime, timedelta, timezone
import json

import pytest

from app.errors import EvaluationRetryExhaustedError
from app.prompts.growth_feedback import build_growth_feedback_prompts
from app.schemas.growth import (
    GrowthEvaluationRequest,
    GrowthMetricCode,
    GrowthStatus,
    IndividualReportHistoryItem,
)
from app.services.growth_feedback import GrowthFeedbackService
from app.services.growth_history import GrowthHistoryError
from app.services.growth_policy import analyze_growth
from app.services.structured_llm import StructuredLlmExecutor


class MockGrowthClient:
    def __init__(self, responses: list[str]) -> None:
        self.responses = list(responses)
        self.calls: list[tuple[str, str]] = []

    async def generate_growth_feedback(
        self,
        *,
        system_prompt: str,
        user_prompt: str,
    ) -> str:
        self.calls.append((system_prompt, user_prompt))
        return self.responses.pop(0)


def _executor(max_attempts: int = 1) -> StructuredLlmExecutor:
    return StructuredLlmExecutor(
        attempt_timeout_seconds=1,
        total_timeout_seconds=5,
        max_attempts=max_attempts,
        retry_base_delay_seconds=0,
    )


def _request(
    normalized_successes: list[int],
    *,
    reliability: float = 0.9,
    rubric_versions: list[str] | None = None,
) -> GrowthEvaluationRequest:
    start = datetime(2026, 7, 1, tzinfo=timezone.utc)
    metric_codes = list(GrowthMetricCode)
    sessions = []
    versions = rubric_versions or ["rubric-v1"] * len(normalized_successes)
    for session_index, normalized_success in enumerate(
        normalized_successes,
        start=1,
    ):
        metrics = []
        for metric_index, metric_code in enumerate(metric_codes, start=1):
            success_count = (
                2 - normalized_success
                if metric_code == GrowthMetricCode.TOPIC_SHIFT
                else normalized_success
            )
            metrics.append(
                {
                    "metric_code": metric_code,
                    "success_count": success_count,
                    "opportunity_count": 2,
                    "evidence_transcript_ids": [
                        session_index * 100 + metric_index
                    ],
                }
            )
        sessions.append(
            {
                "individual_report_id": 1000 + session_index,
                "debate_room_id": 2000 + session_index,
                "completed_at": start + timedelta(days=session_index),
                "observation": {
                    "rubric_version": versions[session_index - 1],
                    "observation_schema_version": "growth-observation-v1",
                    "session_reliability": reliability,
                    "preparation_type": "prepared",
                    "topic_difficulty": "medium",
                    "role_codes": ["opening"],
                    "metrics": metrics,
                },
            }
        )
    return GrowthEvaluationRequest.model_validate(
        {"user_id": 77, "sessions": sessions}
    )


def _narrative(
    status: GrowthStatus = GrowthStatus.IMPROVING,
) -> str:
    return _narrative_by_code(
        {f"P{number}": status for number in range(1, 5)}
    )


def _narrative_by_code(statuses: dict[str, GrowthStatus]) -> str:
    """기준별로 다른 growth_status를 반환하는 LLM 응답을 만든다."""

    return json.dumps(
        {
            "consistent_strengths_summary": (
                "여러 토론에서 상대의 말을 존중하며 답하려는 태도가 이어졌어요."
            ),
            "notable_growth_summary": (
                "최근 토론에서 여러 기준의 긍정적인 변화가 관찰됐어요."
            ),
            "priority_next_action": (
                "주장 뒤에 근거와의 연결을 한 문장으로 설명하세요."
            ),
            "overall_summary": (
                "존중하는 태도를 이어가면서 근거를 설명하는 연습을 해 보세요."
            ),
            "criteria": [
                {
                    "criterion_code": code,
                    "growth_status": statuses[code],
                    "observation": "최근 관찰에서 행동 성공 비율이 높아졌어요.",
                    "student_message": "좋은 흐름을 다음 토론에도 이어가 보세요.",
                    "next_action": "주장 뒤에 이유를 한 문장 덧붙이세요.",
                    "suggested_phrase": "그 이유는 다음과 같습니다.",
                }
                for code in sorted(statuses)
            ],
            "limitations": [],
        },
        ensure_ascii=False,
    )


def _metric_request(
    overrides: dict[GrowthMetricCode, list[tuple[int, int]]],
    *,
    default: list[tuple[int, int]],
) -> GrowthEvaluationRequest:
    """지표별 (성공, 기회) 세션 값을 직접 지정한 요청을 만든다."""

    start = datetime(2026, 7, 1, tzinfo=timezone.utc)
    sessions = []
    for session_index in range(1, len(default) + 1):
        metrics = []
        for metric_index, metric_code in enumerate(GrowthMetricCode, start=1):
            success, opportunity = overrides.get(metric_code, default)[
                session_index - 1
            ]
            metrics.append(
                {
                    "metric_code": metric_code,
                    "success_count": success,
                    "opportunity_count": opportunity,
                    "evidence_transcript_ids": (
                        [session_index * 100 + metric_index]
                        if opportunity
                        else []
                    ),
                }
            )
        sessions.append(
            {
                "individual_report_id": 1000 + session_index,
                "debate_room_id": 2000 + session_index,
                "completed_at": start + timedelta(days=session_index),
                "observation": {
                    "rubric_version": "rubric-v1",
                    "observation_schema_version": "growth-observation-v1",
                    "session_reliability": 0.9,
                    "preparation_type": "prepared",
                    "topic_difficulty": "medium",
                    "role_codes": ["opening"],
                    "metrics": metrics,
                },
            }
        )
    return GrowthEvaluationRequest.model_validate(
        {"user_id": 77, "sessions": sessions}
    )


def _diverging_request() -> GrowthEvaluationRequest:
    """P4의 두 지표 판정이 갈리는 요청을 만든다.

    clarity는 stable, respectful_response는 consistently_strong이 되어 기준
    단위 판정(consistently_strong)이 어느 지표와도 다수결로 일치하지 않는다.
    """

    return _metric_request(
        {GrowthMetricCode.RESPECTFUL_RESPONSE: [(2, 2), (2, 2)]},
        default=[(1, 2), (1, 2)],
    )


def _prompt_payload(user_prompt: str) -> dict:
    """프롬프트에 실제로 실린 분석 JSON을 되읽는다."""

    return json.loads(user_prompt[user_prompt.index("{") :])


def _history() -> list[IndividualReportHistoryItem]:
    start = datetime(2026, 7, 1, tzinfo=timezone.utc)
    roles = ["opening", "cross_examination", "final_statement"]
    reports = []
    for session_index, normalized_success in enumerate((0, 1, 2), start=1):
        metrics = []
        for metric_index, metric_code in enumerate(GrowthMetricCode, start=1):
            success_count = (
                2 - normalized_success
                if metric_code == GrowthMetricCode.TOPIC_SHIFT
                else normalized_success
            )
            metrics.append(
                {
                    "metric_code": metric_code,
                    "success_count": success_count,
                    "opportunity_count": 2,
                    "evidence_transcript_ids": [
                        session_index * 100 + metric_index
                    ],
                }
            )
        reports.append(
            IndividualReportHistoryItem.model_validate(
                {
                    "individual_report_id": 1000 + session_index,
                    "debate_room_id": 2000 + session_index,
                    "completed_at": start + timedelta(days=session_index),
                    "report": {
                        "user_id": 77,
                        "priority_improvement": "Connect the evidence.",
                        "criteria": [
                            {
                                "criterion_code": f"P{number}",
                                "rating": "partial",
                                "observation": "Observed behavior.",
                                "improvement": "Try one concrete action.",
                                "transcript_feedbacks": [],
                            }
                            for number in range(1, 5)
                        ],
                        "growth_observation": {
                            "rubric_version": "individual-rubric-v1",
                            "observation_schema_version": (
                                "growth-observation-v1"
                            ),
                            "session_reliability": 0.9,
                            "preparation_type": "prepared",
                            "topic_difficulty": "medium",
                            "role_codes": [roles[session_index - 1]],
                            "metrics": metrics,
                        },
                    },
                }
            )
        )
    return reports


def test_growth_prompt_uses_student_facing_polite_language_policy() -> None:
    analysis = analyze_growth(_request([0, 1, 2]))

    prompts = build_growth_feedback_prompts(analysis)

    assert '총평·관찰·요약은 "~했어요"' in prompts.system_prompt
    assert "논증: 주장과 근거가 이어지는 흐름" in prompts.system_prompt
    assert '"~해 보세요"처럼 존중하는 권유형' in prompts.system_prompt


def test_less_than_two_sessions_does_not_call_llm() -> None:
    client = MockGrowthClient([])
    service = GrowthFeedbackService(client, _executor())

    result = asyncio.run(service.generate(_request([0])))

    assert result.status == "not_eligible"
    assert result.current_session_count == 1
    assert result.required_session_count == 2
    assert result.public_report is None
    assert result.input_fingerprint is None
    assert client.calls == []


def test_two_sessions_generate_growth_report_and_audit() -> None:
    client = MockGrowthClient(
        [_narrative(status=GrowthStatus.NEEDS_FOCUS)]
    )
    service = GrowthFeedbackService(client, _executor())

    result = asyncio.run(
        service.generate(
            _request([0, 1]),
        )
    )

    assert result.status == "ready"
    assert result.public_report is not None
    assert result.public_report.session_count == 2
    assert result.public_report.consistent_strengths_summary.startswith(
        "최근 2건의 기록에서는"
    )
    assert "단정할 수 있는 항목이 아직 충분하지 않아요" in (
        result.public_report.consistent_strengths_summary
    )
    # needs_focus만 있어 improving 판정이 없으므로 두 요약 모두 코드 문장으로
    # 바뀐다. 다음 행동과 총평은 LLM 문장을 그대로 쓴다.
    assert result.public_report.notable_growth_summary.startswith(
        "최근 2건의 기록만으로는"
    )
    assert result.public_report.priority_next_action.startswith("주장 뒤에")
    assert result.public_report.overall_summary.startswith("존중하는 태도")
    assert len(result.public_report.criteria) == 4
    assert all(
        criterion.growth_status == "needs_focus"
        for criterion in result.public_report.criteria
    )
    assert result.input_fingerprint is not None
    assert len(result.input_fingerprint) == 64
    assert all(metric.sufficient for metric in result.audit.metrics)
    assert len(client.calls) == 1


def test_notable_growth_summary_is_blocked_without_improving() -> None:
    """improving 판정이 없으면 LLM 문장을 쓰지 않는다."""

    client = MockGrowthClient(
        [_narrative(status=GrowthStatus.CONSISTENTLY_STRONG)]
    )
    service = GrowthFeedbackService(client, _executor())

    result = asyncio.run(service.generate(_request([2, 2, 2])))

    assert result.public_report is not None
    assert result.public_report.notable_growth_summary.startswith("최근 3건")
    assert "뚜렷하게 달라졌다고" in (
        result.public_report.notable_growth_summary
    )


def test_notable_growth_summary_keeps_llm_narrative_when_improving() -> None:
    client = MockGrowthClient([_narrative(status=GrowthStatus.IMPROVING)])
    service = GrowthFeedbackService(client, _executor())

    result = asyncio.run(service.generate(_request([0, 1, 2])))

    assert result.public_report is not None
    assert result.public_report.notable_growth_summary.startswith("최근 토론")


def test_summaries_do_not_name_screen_sections() -> None:
    """화면 제목이 바뀌어도 AI 문장이 틀리지 않게 섹션 이름을 쓰지 않는다."""

    client = MockGrowthClient(
        [_narrative(status=GrowthStatus.NEEDS_FOCUS)]
    )
    service = GrowthFeedbackService(client, _executor())

    result = asyncio.run(service.generate(_request([0, 0, 0])))

    assert result.public_report is not None
    blocked = result.public_report.consistent_strengths_summary
    assert "성장 내용" not in blocked
    assert "눈에 띄게 성장한 점" not in blocked
    assert "최근 달라진 점" not in blocked


def test_consistently_strong_summary_keeps_llm_narrative() -> None:
    client = MockGrowthClient(
        [_narrative(status=GrowthStatus.CONSISTENTLY_STRONG)]
    )
    service = GrowthFeedbackService(client, _executor())

    result = asyncio.run(service.generate(_request([2, 2, 2])))

    assert result.public_report is not None
    assert result.public_report.consistent_strengths_summary.startswith(
        "여러 토론에서"
    )


def test_three_completed_individual_reports_connect_to_growth_service() -> None:
    client = MockGrowthClient([_narrative()])
    service = GrowthFeedbackService(client, _executor())

    result = asyncio.run(
        service.generate_from_reports(user_id=77, reports=_history())
    )

    assert result.status == "ready"
    assert result.source_individual_report_ids == [1001, 1002, 1003]
    assert result.public_report is not None
    assert result.public_report.session_count == 3
    assert result.audit.session_contexts[0].role_codes == ["opening"]
    assert result.audit.session_contexts[2].role_codes == ["final_statement"]


def test_growth_history_rejects_another_users_report() -> None:
    client = MockGrowthClient([])
    service = GrowthFeedbackService(client, _executor())

    with pytest.raises(GrowthHistoryError):
        asyncio.run(
            service.generate_from_reports(user_id=88, reports=_history())
        )

    assert client.calls == []


def test_latest_five_completed_reports_are_selected() -> None:
    analysis = analyze_growth(_request([0, 0, 0, 1, 1, 2, 2]))

    assert analysis.session_count == 5
    assert analysis.source_individual_report_ids == [
        1003,
        1004,
        1005,
        1006,
        1007,
    ]


def test_low_reliability_is_insufficient_evidence() -> None:
    analysis = analyze_growth(_request([0, 1, 2], reliability=0.69))

    assert all(not metric.sufficient for metric in analysis.metrics)
    assert all(
        metric.growth_status == "insufficient_evidence"
        for metric in analysis.metrics
    )
    assert all(metric.current_band is None for metric in analysis.metrics)


def test_metric_needs_opportunities_in_two_sessions() -> None:
    request = _request([0, 1])
    for metric in request.sessions[-1].observation.metrics:
        metric.success_count = 0
        metric.opportunity_count = 0

    analysis = analyze_growth(request)

    assert all(not metric.sufficient for metric in analysis.metrics)
    assert all(
        "2개보다 적어요" in metric.limitations[0]
        for metric in analysis.metrics
    )


@pytest.mark.parametrize(
    ("successes", "expected"),
    [
        ([2, 2, 2], GrowthStatus.CONSISTENTLY_STRONG),
        ([1, 1, 1], GrowthStatus.STABLE),
        ([0, 0, 0], GrowthStatus.NEEDS_FOCUS),
        ([2, 1, 0], GrowthStatus.DECLINING),
    ],
)
def test_growth_status_rules(
    successes: list[int],
    expected: GrowthStatus,
) -> None:
    analysis = analyze_growth(_request(successes))

    assert all(
        metric.growth_status == expected for metric in analysis.metrics
    )


def test_mixed_rubric_versions_are_not_compared() -> None:
    analysis = analyze_growth(
        _request(
            [0, 1, 2],
            rubric_versions=["rubric-v1", "rubric-v1", "rubric-v2"],
        )
    )

    assert all(not metric.sufficient for metric in analysis.metrics)
    assert "평가 기준이나 기록 방식" in analysis.limitations[0]


def test_llm_cannot_change_deterministic_status() -> None:
    client = MockGrowthClient([_narrative(GrowthStatus.STABLE)])
    service = GrowthFeedbackService(client, _executor())

    with pytest.raises(EvaluationRetryExhaustedError):
        asyncio.run(service.generate(_request([0, 1, 2])))


def test_criterion_status_aggregates_metric_statuses_by_priority() -> None:
    analysis = analyze_growth(_diverging_request())

    metrics = {metric.metric_code: metric for metric in analysis.metrics}
    assert metrics[GrowthMetricCode.CLARITY].growth_status == "stable"
    assert metrics[
        GrowthMetricCode.RESPECTFUL_RESPONSE
    ].growth_status == "consistently_strong"

    criteria = {
        criterion.criterion_code: criterion for criterion in analysis.criteria
    }
    assert criteria["P4"].growth_status == "consistently_strong"
    assert criteria["P4"].sufficient is True
    assert criteria["P4"].source_metric_codes == [
        GrowthMetricCode.CLARITY,
        GrowthMetricCode.RESPECTFUL_RESPONSE,
    ]
    assert criteria["P4"].insufficient_metric_codes == []
    assert criteria["P1"].growth_status == "stable"


def test_insufficient_metrics_make_criterion_insufficient() -> None:
    analysis = analyze_growth(_request([0, 1], reliability=0.69))

    assert len(analysis.criteria) == 4
    assert all(
        criterion.growth_status == "insufficient_evidence"
        for criterion in analysis.criteria
    )
    assert all(
        criterion.sufficient is False for criterion in analysis.criteria
    )
    assert all(
        criterion.current_band is None for criterion in analysis.criteria
    )
    assert all(
        criterion.source_metric_codes == []
        for criterion in analysis.criteria
    )
    assert all(
        criterion.insufficient_metric_codes
        for criterion in analysis.criteria
    )


def test_growth_prompt_carries_criterion_level_status() -> None:
    analysis = analyze_growth(_diverging_request())

    prompts = build_growth_feedback_prompts(analysis)
    payload = _prompt_payload(prompts.user_prompt)

    statuses = {
        criterion["criterion_code"]: criterion["growth_status"]
        for criterion in payload["criteria"]
    }
    assert statuses["P4"] == "consistently_strong"
    assert "criteria[].growth_status를 그대로 옮긴다" in prompts.system_prompt
    assert "다시 계산하거나 추론하지 않는다" in prompts.system_prompt


def test_llm_copying_criterion_status_passes_validation() -> None:
    analysis = analyze_growth(_diverging_request())
    client = MockGrowthClient(
        [
            _narrative_by_code(
                {
                    criterion.criterion_code: criterion.growth_status
                    for criterion in analysis.criteria
                }
            )
        ]
    )
    service = GrowthFeedbackService(client, _executor())

    result = asyncio.run(service.generate(_diverging_request()))

    assert result.status == "ready"
    assert result.public_report is not None
    statuses = {
        criterion.criterion_code: criterion.growth_status
        for criterion in result.public_report.criteria
    }
    assert statuses["P4"] == "consistently_strong"
    assert statuses["P1"] == "stable"
    assert len(client.calls) == 1


def test_llm_cannot_infer_criterion_status_from_metric_statuses() -> None:
    """지표 단위 판정을 그대로 올려 쓰면 기준 단위 판정과 어긋나 거부된다."""

    client = MockGrowthClient([_narrative(GrowthStatus.STABLE)])
    service = GrowthFeedbackService(client, _executor())

    with pytest.raises(EvaluationRetryExhaustedError):
        asyncio.run(service.generate(_diverging_request()))
