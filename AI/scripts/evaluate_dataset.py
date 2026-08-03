"""합성 JSON 데이터셋의 팀·개인 평가를 실제 GMS로 검증한다."""

from __future__ import annotations

import argparse
import asyncio
from json import dumps, loads
from pathlib import Path
import sys
from time import perf_counter


AI_DIR = Path(__file__).resolve().parents[1]
PROJECT_DIR = AI_DIR.parent
sys.path.insert(0, str(AI_DIR))

from app.clients.gms_evaluation import GmsEvaluationLlmClient  # noqa: E402
from app.core.config import Settings  # noqa: E402
from app.schemas.evaluation import EvaluationRequest  # noqa: E402
from app.schemas.jobs import JobStatus, JobType  # noqa: E402
from app.services.individual_evaluation import (  # noqa: E402
    IndividualEvaluationService,
)
from app.services.jobs import job_store, process_evaluation_job  # noqa: E402
from app.services.structured_llm import StructuredLlmExecutor  # noqa: E402
from app.services.team_evaluation import TeamEvaluationService  # noqa: E402


async def evaluate_dataset(
    input_path: Path,
    output_path: Path,
    debate_id: int | None,
    max_attempts: int | None,
) -> int:
    """데이터셋의 토론을 순서대로 평가하고 검증된 결과만 저장한다."""

    payload = loads(input_path.read_text(encoding="utf-8"))
    debates = [
        EvaluationRequest.model_validate(debate)
        for debate in payload.get("debates", [])
        if debate_id is None or debate.get("debate_room_id") == debate_id
    ]
    if not debates:
        print("status=FAILED code=EMPTY_DATASET")
        return 1

    settings_values: dict[str, object] = {
        "_env_file": PROJECT_DIR / ".env",
    }
    if max_attempts is not None:
        settings_values["evaluation_max_attempts"] = max_attempts
    settings = Settings(**settings_values)
    if not settings.gms_key:
        print("status=FAILED code=GMS_NOT_CONFIGURED")
        return 1

    client = GmsEvaluationLlmClient(settings)
    executor = StructuredLlmExecutor.from_settings(settings)
    team_service = TeamEvaluationService(client, executor)
    individual_service = IndividualEvaluationService(client, executor)
    results: list[dict[str, object]] = []

    for index, request in enumerate(debates, start=1):
        print(
            f"status=RUNNING debate={request.debate_room_id} "
            f"index={index}/{len(debates)}",
            flush=True,
        )
        job_store.clear()
        accepted = job_store.create(
            job_type=JobType.EVALUATION,
            debate_id=str(request.debate_room_id),
            evaluation_request=request,
        )
        started_at = perf_counter()
        await process_evaluation_job(
            accepted.job_id,
            team_service,
            individual_service,
        )
        job = job_store.get(accepted.job_id)
        elapsed_seconds = perf_counter() - started_at
        if (
            job is None
            or job.status != JobStatus.COMPLETED
            or job.result is None
        ):
            failure_code = (
                job.failure.code
                if job is not None and job.failure is not None
                else "EVALUATION_FAILED"
            )
            print(
                f"status=FAILED debate={request.debate_room_id} "
                f"code={failure_code} "
                f"elapsed_seconds={elapsed_seconds:.2f}",
                flush=True,
            )
            return 1

        results.append(job.result)
        print(
            f"status=COMPLETED debate={request.debate_room_id} "
            f"elapsed_seconds={elapsed_seconds:.2f}",
            flush=True,
        )

    output = {
        "dataset_version": payload.get("dataset_version"),
        "model": settings.gms_evaluation_model,
        "evaluations": results,
    }
    output_path.parent.mkdir(parents=True, exist_ok=True)
    output_path.write_text(
        dumps(output, ensure_ascii=False, indent=2),
        encoding="utf-8",
    )
    print(
        f"status=ALL_COMPLETED debates={len(results)} "
        f"output={output_path}",
        flush=True,
    )
    return 0


def parse_args() -> argparse.Namespace:
    parser = argparse.ArgumentParser()
    parser.add_argument("input", type=Path)
    parser.add_argument("output", type=Path)
    parser.add_argument("--debate-id", type=int)
    parser.add_argument("--max-attempts", type=int, choices=range(1, 6))
    return parser.parse_args()


if __name__ == "__main__":
    arguments = parse_args()
    raise SystemExit(
        asyncio.run(
            evaluate_dataset(
                arguments.input,
                arguments.output,
                arguments.debate_id,
                arguments.max_attempts,
            )
        )
    )
