"""Contract tests for per-debate growth observations."""

import pytest
from pydantic import ValidationError

from app.schemas.growth_observation import (
    GrowthMetricCode,
    GrowthObservation,
)


def _metrics() -> list[dict[str, object]]:
    return [
        {
            "metric_code": metric_code,
            "success_count": 1,
            "opportunity_count": 1,
            "evidence_transcript_ids": [100 + index],
        }
        for index, metric_code in enumerate(GrowthMetricCode)
    ]


def _observation() -> dict[str, object]:
    return {
        "rubric_version": "individual-rubric-v1",
        "observation_schema_version": "growth-observation-v1",
        "session_reliability": 0.75,
        "preparation_type": None,
        "topic_difficulty": None,
        "role_codes": ["opening", "rebuttal"],
        "metrics": _metrics(),
    }


def test_growth_observation_accepts_all_metrics_once() -> None:
    observation = GrowthObservation.model_validate(_observation())

    assert len(observation.metrics) == len(GrowthMetricCode)
    assert observation.session_reliability == 0.75


def test_growth_observation_rejects_missing_metric() -> None:
    payload = _observation()
    payload["metrics"] = _metrics()[:-1]

    with pytest.raises(ValidationError, match="every metric exactly once"):
        GrowthObservation.model_validate(payload)


def test_growth_observation_rejects_evidence_without_opportunity() -> None:
    payload = _observation()
    metrics = _metrics()
    metrics[0]["success_count"] = 0
    metrics[0]["opportunity_count"] = 0
    payload["metrics"] = metrics

    with pytest.raises(ValidationError, match="without opportunities"):
        GrowthObservation.model_validate(payload)
