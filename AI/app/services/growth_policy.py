"""AI-017 누적 성장 지표를 LLM 없이 동일하게 판정하는 정책 엔진."""

from __future__ import annotations

from dataclasses import dataclass
from statistics import median

from app.schemas.evaluation import IndividualCriterionCode
from app.schemas.growth import (
    GrowthAnalysis,
    GrowthCriterionAnalysis,
    GrowthEvaluationRequest,
    GrowthMetricAnalysis,
    GrowthMetricCode,
    GrowthReportStatus,
    GrowthSessionAudit,
    GrowthSessionInput,
    GrowthStatus,
    MetricDirection,
    MetricSessionValue,
)


GROWTH_POLICY_VERSION = "growth-policy-v2"
MINIMUM_SESSIONS = 2
MAXIMUM_SESSIONS = 5
MINIMUM_RELIABILITY = 0.70

# 기준 하나에 여러 지표가 묶이므로 그중 무엇을 대표로 쓸지 정해야 한다. 학생에게
# 먼저 알려야 하는 판정을 앞에 두고, 변화가 없는 stable을 가장 뒤에 둔다.
CRITERION_STATUS_PRIORITY: dict[GrowthStatus, int] = {
    GrowthStatus.DECLINING: 0,
    GrowthStatus.NEEDS_FOCUS: 1,
    GrowthStatus.IMPROVING: 2,
    GrowthStatus.CONSISTENTLY_STRONG: 3,
    GrowthStatus.STABLE: 4,
    GrowthStatus.INSUFFICIENT_EVIDENCE: 5,
}


@dataclass(frozen=True)
class MetricPolicy:
    criterion_code: IndividualCriterionCode
    direction: MetricDirection
    minimum_opportunities: int


METRIC_POLICIES: dict[GrowthMetricCode, MetricPolicy] = {
    GrowthMetricCode.CLAIM_EVIDENCE: MetricPolicy(
        IndividualCriterionCode.P1,
        MetricDirection.HIGHER_IS_BETTER,
        3,
    ),
    GrowthMetricCode.EXPLAINED_LINK: MetricPolicy(
        IndividualCriterionCode.P1,
        MetricDirection.HIGHER_IS_BETTER,
        3,
    ),
    GrowthMetricCode.SOURCE_CONTEXT: MetricPolicy(
        IndividualCriterionCode.P1,
        MetricDirection.HIGHER_IS_BETTER,
        3,
    ),
    GrowthMetricCode.DIRECT_RESPONSE: MetricPolicy(
        IndividualCriterionCode.P2,
        MetricDirection.HIGHER_IS_BETTER,
        4,
    ),
    GrowthMetricCode.TOPIC_SHIFT: MetricPolicy(
        IndividualCriterionCode.P2,
        MetricDirection.LOWER_IS_BETTER,
        4,
    ),
    GrowthMetricCode.ACCURATE_REBUTTAL: MetricPolicy(
        IndividualCriterionCode.P3,
        MetricDirection.HIGHER_IS_BETTER,
        3,
    ),
    GrowthMetricCode.REVISION_USE: MetricPolicy(
        IndividualCriterionCode.P3,
        MetricDirection.HIGHER_IS_BETTER,
        2,
    ),
    GrowthMetricCode.CLARITY: MetricPolicy(
        IndividualCriterionCode.P4,
        MetricDirection.HIGHER_IS_BETTER,
        4,
    ),
    GrowthMetricCode.RESPECTFUL_RESPONSE: MetricPolicy(
        IndividualCriterionCode.P4,
        MetricDirection.HIGHER_IS_BETTER,
        3,
    ),
}


def select_growth_window(
    request: GrowthEvaluationRequest,
) -> list[GrowthSessionInput]:
    """완료 시각과 ID로 정렬한 최신 최대 5건을 선택한다."""

    ordered = sorted(
        request.sessions,
        key=lambda session: (
            session.completed_at,
            session.debate_room_id,
            session.individual_report_id,
        ),
    )
    return ordered[-MAXIMUM_SESSIONS:]


def analyze_growth(request: GrowthEvaluationRequest) -> GrowthAnalysis:
    """관찰값으로 공개 문장 이전의 모든 성장 판정을 계산한다."""

    sessions = select_growth_window(request)
    report_ids = [session.individual_report_id for session in sessions]
    debate_ids = [session.debate_room_id for session in sessions]
    window_from = sessions[0].completed_at if sessions else None
    window_to = sessions[-1].completed_at if sessions else None
    session_contexts = [_session_audit(session) for session in sessions]

    if len(sessions) < MINIMUM_SESSIONS:
        return GrowthAnalysis(
            status=GrowthReportStatus.NOT_ELIGIBLE,
            user_id=request.user_id,
            session_count=len(sessions),
            source_individual_report_ids=report_ids,
            source_debate_room_ids=debate_ids,
            window_from=window_from,
            window_to=window_to,
            growth_policy_version=GROWTH_POLICY_VERSION,
            rubric_version=(
                sessions[0].observation.rubric_version if sessions else None
            ),
            observation_schema_version=(
                sessions[0].observation.observation_schema_version
                if sessions
                else None
            ),
            session_contexts=session_contexts,
            metrics=[],
            criteria=[],
            limitations=[
                "완료된 토론이 2개 이상 모이면 성장 리포트를 볼 수 있어요."
            ],
        )

    rubric_versions = {
        session.observation.rubric_version for session in sessions
    }
    observation_schema_versions = {
        session.observation.observation_schema_version
        for session in sessions
    }
    version_consistent = (
        len(rubric_versions) == 1
        and len(observation_schema_versions) == 1
    )
    metrics = [
        _analyze_metric(
            metric_code,
            policy,
            sessions,
            version_consistent=version_consistent,
        )
        for metric_code, policy in METRIC_POLICIES.items()
    ]
    limitations = []
    if not version_consistent:
        limitations.append(
            "평가 기준이나 기록 방식이 다른 토론은 바로 비교하지 않았어요."
        )
    if _has_context_variation(sessions):
        limitations.append(
            "토론에서 맡은 역할이나 준비 조건이 달라서 변화는 조심해서 "
            "살펴봐야 해요."
        )
    if any(not metric.sufficient for metric in metrics):
        limitations.append(
            "일부 항목은 살펴볼 기회나 믿을 수 있는 기록이 부족해서 변화 "
            "방향을 정하지 않았어요."
        )

    return GrowthAnalysis(
        status=GrowthReportStatus.READY,
        user_id=request.user_id,
        session_count=len(sessions),
        source_individual_report_ids=report_ids,
        source_debate_room_ids=debate_ids,
        window_from=window_from,
        window_to=window_to,
        growth_policy_version=GROWTH_POLICY_VERSION,
        rubric_version=(
            next(iter(rubric_versions)) if len(rubric_versions) == 1 else None
        ),
        observation_schema_version=(
            next(iter(observation_schema_versions))
            if len(observation_schema_versions) == 1
            else None
        ),
        session_contexts=session_contexts,
        metrics=metrics,
        criteria=analyze_criteria(metrics),
        limitations=limitations,
    )


def analyze_criteria(
    metrics: list[GrowthMetricAnalysis],
) -> list[GrowthCriterionAnalysis]:
    """지표 판정을 P1~P4 기준 단위 판정으로 집계한다."""

    criteria = []
    for criterion_code in IndividualCriterionCode:
        owned = [
            metric
            for metric in metrics
            if metric.criterion_code == criterion_code
        ]
        sufficient = [metric for metric in owned if metric.sufficient]
        criteria.append(
            GrowthCriterionAnalysis(
                criterion_code=criterion_code,
                growth_status=_criterion_status(sufficient),
                current_band=_criterion_band(sufficient),
                sufficient=bool(sufficient),
                source_metric_codes=[
                    metric.metric_code for metric in sufficient
                ],
                insufficient_metric_codes=[
                    metric.metric_code
                    for metric in owned
                    if not metric.sufficient
                ],
            )
        )
    return criteria


def _criterion_status(
    sufficient: list[GrowthMetricAnalysis],
) -> GrowthStatus:
    """근거가 부족한 지표는 제외하고 우선순위가 가장 높은 판정을 고른다."""

    if not sufficient:
        return GrowthStatus.INSUFFICIENT_EVIDENCE
    return min(
        (metric.growth_status for metric in sufficient),
        key=lambda status: CRITERION_STATUS_PRIORITY[status],
    )


def _criterion_band(
    sufficient: list[GrowthMetricAnalysis],
) -> int | None:
    rates = [
        metric.window_rate
        for metric in sufficient
        if metric.window_rate is not None
    ]
    if not rates:
        return None
    return _band(sum(rates) / len(rates))


def _session_audit(session: GrowthSessionInput) -> GrowthSessionAudit:
    observation = session.observation
    return GrowthSessionAudit(
        individual_report_id=session.individual_report_id,
        debate_room_id=session.debate_room_id,
        completed_at=session.completed_at,
        reliability=observation.session_reliability,
        preparation_type=observation.preparation_type,
        topic_difficulty=observation.topic_difficulty,
        role_codes=observation.role_codes,
    )


def _has_context_variation(sessions: list[GrowthSessionInput]) -> bool:
    contexts = {
        (
            session.observation.preparation_type,
            session.observation.topic_difficulty,
            tuple(sorted(session.observation.role_codes)),
        )
        for session in sessions
    }
    return len(contexts) > 1


def _analyze_metric(
    metric_code: GrowthMetricCode,
    policy: MetricPolicy,
    sessions: list[GrowthSessionInput],
    *,
    version_consistent: bool,
) -> GrowthMetricAnalysis:
    values: list[MetricSessionValue] = []
    evidence_ids: list[int] = []
    total_success = 0
    total_opportunities = 0

    for session in sessions:
        observed = next(
            (
                metric
                for metric in session.observation.metrics
                if metric.metric_code == metric_code
            ),
            None,
        )
        if observed is None or observed.opportunity_count == 0:
            continue
        raw_rate = observed.success_count / observed.opportunity_count
        normalized_rate = (
            1 - raw_rate
            if policy.direction == MetricDirection.LOWER_IS_BETTER
            else raw_rate
        )
        values.append(
            MetricSessionValue(
                individual_report_id=session.individual_report_id,
                debate_room_id=session.debate_room_id,
                normalized_rate=normalized_rate,
                opportunity_count=observed.opportunity_count,
                reliability=session.observation.session_reliability,
            )
        )
        total_success += (
            observed.opportunity_count - observed.success_count
            if policy.direction == MetricDirection.LOWER_IS_BETTER
            else observed.success_count
        )
        total_opportunities += observed.opportunity_count
        for transcript_id in observed.evidence_transcript_ids:
            if transcript_id not in evidence_ids:
                evidence_ids.append(transcript_id)

    limitations: list[str] = []
    if not version_consistent:
        limitations.append("평가 기준이 서로 달라서 바로 비교하기 어려워요.")
    if len(values) < MINIMUM_SESSIONS:
        limitations.append("평가할 수 있는 토론이 2개보다 적어요.")
    if total_opportunities < policy.minimum_opportunities:
        limitations.append(
            f"확인된 평가 기회가 최소 {policy.minimum_opportunities}회보다 "
            "적어요."
        )
    if values and median(value.reliability for value in values) < (
        MINIMUM_RELIABILITY
    ):
        limitations.append(
            "기록을 믿고 비교하기에 충분한 정도가 기준인 0.70보다 낮아요."
        )

    sufficient = not limitations
    if not sufficient:
        return GrowthMetricAnalysis(
            metric_code=metric_code,
            criterion_code=policy.criterion_code,
            direction=policy.direction,
            sufficient=False,
            window_rate=None,
            current_band=None,
            endpoint_delta=None,
            weighted_slope=None,
            growth_status=GrowthStatus.INSUFFICIENT_EVIDENCE,
            session_values=values,
            evidence_transcript_ids=evidence_ids,
            limitations=limitations,
        )

    window_rate = total_success / total_opportunities
    rates = [value.normalized_rate for value in values]
    endpoint_delta = _endpoint_delta(rates)
    weighted_slope = _weighted_slope(values)
    status = _growth_status(
        window_rate=window_rate,
        endpoint_delta=endpoint_delta,
        weighted_slope=weighted_slope,
        rates=rates,
    )
    return GrowthMetricAnalysis(
        metric_code=metric_code,
        criterion_code=policy.criterion_code,
        direction=policy.direction,
        sufficient=True,
        window_rate=window_rate,
        current_band=_band(window_rate),
        endpoint_delta=endpoint_delta,
        weighted_slope=weighted_slope,
        growth_status=status,
        session_values=values,
        evidence_transcript_ids=evidence_ids,
        limitations=[],
    )


def _endpoint_delta(rates: list[float]) -> float:
    if len(rates) == 3:
        return sum(rates[-2:]) / 2 - rates[0]
    return sum(rates[-2:]) / 2 - sum(rates[:2]) / 2


def _weighted_slope(values: list[MetricSessionValue]) -> float:
    weights = [value.opportunity_count for value in values]
    xs = list(range(len(values)))
    weight_sum = sum(weights)
    mean_x = sum(x * weight for x, weight in zip(xs, weights)) / weight_sum
    mean_y = (
        sum(
            value.normalized_rate * weight
            for value, weight in zip(values, weights)
        )
        / weight_sum
    )
    denominator = sum(
        weight * (x - mean_x) ** 2 for x, weight in zip(xs, weights)
    )
    if denominator == 0:
        return 0.0
    return (
        sum(
            weight
            * (x - mean_x)
            * (value.normalized_rate - mean_y)
            for x, value, weight in zip(xs, values, weights)
        )
        / denominator
    )


def _growth_status(
    *,
    window_rate: float,
    endpoint_delta: float,
    weighted_slope: float,
    rates: list[float],
) -> GrowthStatus:
    recent_average = sum(rates[-2:]) / 2
    early_average = rates[0] if len(rates) == 3 else sum(rates[:2]) / 2
    recent_consistent = all(rate >= early_average for rate in rates[-2:])

    if endpoint_delta <= -0.15 and weighted_slope < 0:
        return GrowthStatus.DECLINING
    if (
        endpoint_delta >= 0.15
        and weighted_slope > 0
        and recent_consistent
    ):
        return GrowthStatus.IMPROVING
    if window_rate >= 0.80 and recent_average >= 0.75:
        return GrowthStatus.CONSISTENTLY_STRONG
    if window_rate < 0.50 and endpoint_delta <= 0:
        return GrowthStatus.NEEDS_FOCUS
    return GrowthStatus.STABLE


def _band(window_rate: float) -> int:
    if window_rate >= 0.80:
        return 3
    if window_rate >= 0.50:
        return 2
    return 1
