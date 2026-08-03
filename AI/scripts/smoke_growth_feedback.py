"""Run AI-017 with three synthetic completed reports for one student."""

from __future__ import annotations

import argparse
import asyncio
from datetime import datetime, timedelta, timezone
from json import dumps
from pathlib import Path
import sys
from time import perf_counter


AI_DIR = Path(__file__).resolve().parents[1]
PROJECT_DIR = AI_DIR.parent
sys.path.insert(0, str(AI_DIR))

from app.clients.gms_evaluation import GmsEvaluationLlmClient  # noqa: E402
from app.core.config import Settings  # noqa: E402
from app.schemas.growth import (  # noqa: E402
    GrowthMetricCode,
    IndividualReportHistoryItem,
)
from app.services.growth_feedback import GrowthFeedbackService  # noqa: E402
from app.services.growth_history import (  # noqa: E402
    build_growth_evaluation_request,
)
from app.services.growth_policy import analyze_growth  # noqa: E402
from app.services.structured_llm import StructuredLlmExecutor  # noqa: E402


def synthetic_history() -> list[IndividualReportHistoryItem]:
    """Create three debates with different roles and improving observations."""

    start = datetime(2026, 7, 1, tzinfo=timezone.utc)
    roles = ["opening", "cross_examination", "final_statement"]
    reports = []
    for session_index, normalized_success in enumerate((0, 1, 2), start=1):
        metrics = []
        for metric_index, metric_code in enumerate(GrowthMetricCode, start=1):
            observed_success = (
                2 - normalized_success
                if metric_code == GrowthMetricCode.TOPIC_SHIFT
                else normalized_success
            )
            metrics.append(
                {
                    "metric_code": metric_code,
                    "success_count": observed_success,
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
                        "priority_improvement": "Connect evidence clearly.",
                        "criteria": [
                            {
                                "criterion_code": f"P{number}",
                                "rating": "partial",
                                "observation": "A behavior was observed.",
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


async def run_smoke(*, validate_only: bool = False) -> int:
    reports = synthetic_history()
    request = build_growth_evaluation_request(user_id=77, reports=reports)
    analysis = analyze_growth(request)
    if validate_only:
        print(
            "status=READY mode=validate-only "
            f"sessions={analysis.session_count} "
            f"metrics={len(analysis.metrics)}"
        )
        return 0

    settings = Settings(_env_file=PROJECT_DIR / ".env")
    if not settings.gms_key:
        print("status=FAILED code=GMS_NOT_CONFIGURED")
        return 1

    service = GrowthFeedbackService(
        GmsEvaluationLlmClient(settings),
        StructuredLlmExecutor.from_settings(settings),
    )
    started_at = perf_counter()
    result = await service.generate_from_reports(user_id=77, reports=reports)
    elapsed_seconds = perf_counter() - started_at
    print(
        f"status=COMPLETED model={settings.gms_evaluation_model} "
        f"elapsed_seconds={elapsed_seconds:.2f}"
    )
    print(dumps(result.model_dump(mode="json"), ensure_ascii=False, indent=2))
    return 0


def parse_args() -> argparse.Namespace:
    parser = argparse.ArgumentParser()
    parser.add_argument(
        "--validate-only",
        action="store_true",
        help="Validate the three-report input without calling GMS.",
    )
    return parser.parse_args()


if __name__ == "__main__":
    arguments = parse_args()
    raise SystemExit(
        asyncio.run(run_smoke(validate_only=arguments.validate_only))
    )
