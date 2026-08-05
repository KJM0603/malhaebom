"""Per-debate growth observations stored with an individual report."""

from __future__ import annotations

from enum import StrEnum

from pydantic import BaseModel, Field, model_validator


RUBRIC_VERSION = "individual-rubric-v1"
GROWTH_OBSERVATION_SCHEMA_VERSION = "growth-observation-v1"


class GrowthMetricCode(StrEnum):
    """Observable behavior metrics accumulated across debates."""

    CLAIM_EVIDENCE = "claim_evidence"
    EXPLAINED_LINK = "explained_link"
    SOURCE_CONTEXT = "source_context"
    DIRECT_RESPONSE = "direct_response"
    TOPIC_SHIFT = "topic_shift"
    ACCURATE_REBUTTAL = "accurate_rebuttal"
    REVISION_USE = "revision_use"
    CLARITY = "clarity"
    RESPECTFUL_RESPONSE = "respectful_response"


class SessionMetricObservation(BaseModel):
    """Successes, opportunities, and evidence for one debate metric."""

    metric_code: GrowthMetricCode
    success_count: int = Field(ge=0)
    opportunity_count: int = Field(ge=0)
    evidence_transcript_ids: list[int] = Field(default_factory=list)

    @model_validator(mode="after")
    def validate_counts_and_evidence(self) -> SessionMetricObservation:
        if self.success_count > self.opportunity_count:
            raise ValueError("success_count must not exceed opportunity_count")
        if any(value <= 0 for value in self.evidence_transcript_ids):
            raise ValueError("evidence transcript ids must be positive")
        if len(self.evidence_transcript_ids) != len(
            set(self.evidence_transcript_ids)
        ):
            raise ValueError("evidence transcript ids must be unique")
        if self.opportunity_count == 0 and self.evidence_transcript_ids:
            raise ValueError(
                "metric without opportunities must not contain evidence"
            )
        return self


class GrowthObservation(BaseModel):
    """Payload stored in individual_report.growth_observation_json."""

    rubric_version: str = Field(min_length=1, max_length=50)
    observation_schema_version: str = Field(min_length=1, max_length=50)
    session_reliability: float = Field(ge=0, le=1)
    preparation_type: str | None = Field(default=None, max_length=100)
    topic_difficulty: str | None = Field(default=None, max_length=100)
    role_codes: list[str] = Field(default_factory=list)
    metrics: list[SessionMetricObservation]

    @model_validator(mode="after")
    def validate_metric_codes(self) -> GrowthObservation:
        codes = [metric.metric_code for metric in self.metrics]
        if set(codes) != set(GrowthMetricCode) or len(codes) != len(set(codes)):
            raise ValueError(
                "growth observation must contain every metric exactly once"
            )
        if len(self.role_codes) != len(set(self.role_codes)):
            raise ValueError("growth observation role codes must be unique")
        return self


def empty_growth_observation() -> GrowthObservation:
    """Return a valid observation for legacy or no-transcript reports."""

    return GrowthObservation(
        rubric_version=RUBRIC_VERSION,
        observation_schema_version=GROWTH_OBSERVATION_SCHEMA_VERSION,
        session_reliability=0,
        role_codes=[],
        metrics=[
            SessionMetricObservation(
                metric_code=metric_code,
                success_count=0,
                opportunity_count=0,
                evidence_transcript_ids=[],
            )
            for metric_code in GrowthMetricCode
        ],
    )
