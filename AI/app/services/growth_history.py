"""Convert completed individual reports into an AI-017 growth request."""

from __future__ import annotations

from app.schemas.growth import (
    GrowthEvaluationRequest,
    GrowthSessionInput,
    IndividualReportHistoryItem,
)


class GrowthHistoryError(ValueError):
    """A report history item does not belong to the requested user."""


def build_growth_evaluation_request(
    *,
    user_id: int,
    reports: list[IndividualReportHistoryItem],
) -> GrowthEvaluationRequest:
    """Build a growth request without changing stored observations."""

    sessions = []
    for item in reports:
        if item.report.user_id != user_id:
            raise GrowthHistoryError(
                "individual report history must belong to the requested user"
            )
        sessions.append(
            GrowthSessionInput(
                individual_report_id=item.individual_report_id,
                debate_room_id=item.debate_room_id,
                completed_at=item.completed_at,
                observation=item.report.growth_observation,
            )
        )
    return GrowthEvaluationRequest(user_id=user_id, sessions=sessions)
