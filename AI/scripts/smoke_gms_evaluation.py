"""비식별 합성 토론으로 실제 GMS 평가 연결을 확인하는 수동 smoke test."""

from __future__ import annotations

import argparse
import asyncio
from datetime import datetime, timedelta
from json import dumps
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


def make_synthetic_request() -> EvaluationRequest:
    """실제 학생 정보가 없는 2인 합성 토론을 만든다."""

    started_at = datetime(2026, 7, 31, 10, 0, 0)

    def transcript(
        transcript_id: int,
        *,
        role: str,
        stage_order: int,
        content: str,
    ) -> dict[str, object]:
        spoken_at = started_at + timedelta(minutes=stage_order)
        return {
            "transcript_id": transcript_id,
            "role": role,
            "stage_order": stage_order,
            "content": content,
            "spoken_at": spoken_at,
            "ended_at": spoken_at + timedelta(seconds=30),
        }

    return EvaluationRequest.model_validate(
        {
            "debate_room_id": 223,
            "topic": "학교에서 일회용품 사용을 제한해야 하는가",
            "format": "modified_karl_popper_3v3",
            "teams": [
                {
                    "side": "AFF",
                    "team_name": "찬성팀",
                    "users": [
                        {
                            "user_id": 101,
                            "transcripts": [
                                transcript(
                                    1001,
                                    role="찬성 입론",
                                    stage_order=1,
                                    content=(
                                        "학교에서 일회용품을 제한하면 매일 생기는 "
                                        "쓰레기를 줄일 수 있습니다. 다회용 컵을 "
                                        "사용한 학교 사례처럼 습관도 바꿀 수 있습니다."
                                    ),
                                ),
                                transcript(
                                    1002,
                                    role="찬성 반론",
                                    stage_order=3,
                                    content=(
                                        "반대측은 불편과 비용을 걱정했지만 학교가 "
                                        "세척 공간을 마련하고 적응 기간을 두면 부담을 "
                                        "줄이면서 제한을 시행할 수 있습니다."
                                    ),
                                ),
                            ],
                        }
                    ],
                },
                {
                    "side": "NEG",
                    "team_name": "반대팀",
                    "users": [
                        {
                            "user_id": 201,
                            "transcripts": [
                                transcript(
                                    2001,
                                    role="반대 입론",
                                    stage_order=2,
                                    content=(
                                        "일괄 제한은 준비물을 잊은 학생과 세척 시설이 "
                                        "부족한 학교에 부담을 줍니다. 먼저 분리배출 "
                                        "교육과 다회용품 지원을 확대해야 합니다."
                                    ),
                                ),
                                transcript(
                                    2002,
                                    role="반대 반론",
                                    stage_order=4,
                                    content=(
                                        "찬성측의 적응 기간 제안은 도움이 되지만 세척 "
                                        "인력과 물 사용 문제는 남습니다. 학교별 준비 "
                                        "수준을 확인한 뒤 단계적으로 선택해야 합니다."
                                    ),
                                ),
                            ],
                        }
                    ],
                },
            ],
        }
    )


async def run_smoke(*, validate_only: bool = False) -> int:
    """실제 provider 호출부터 job 결과 조립까지 한 번 실행한다."""

    request = make_synthetic_request()
    if validate_only:
        print(
            "status=READY mode=validate-only "
            f"debate_room_id={request.debate_room_id}"
        )
        return 0

    settings = Settings(_env_file=PROJECT_DIR / ".env")
    if not settings.gms_key:
        print("status=FAILED code=GMS_NOT_CONFIGURED")
        return 1

    client = GmsEvaluationLlmClient(settings)
    executor = StructuredLlmExecutor.from_settings(settings)
    team_service = TeamEvaluationService(client, executor)
    individual_service = IndividualEvaluationService(client, executor)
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
    elapsed_seconds = perf_counter() - started_at
    job = job_store.get(accepted.job_id)

    if job is None or job.status != JobStatus.COMPLETED or job.result is None:
        failure_code = (
            job.failure.code
            if job is not None and job.failure is not None
            else "EVALUATION_FAILED"
        )
        print(
            f"status=FAILED code={failure_code} "
            f"elapsed_seconds={elapsed_seconds:.2f}"
        )
        return 1

    print(
        f"status=COMPLETED model={settings.gms_evaluation_model} "
        f"elapsed_seconds={elapsed_seconds:.2f}"
    )
    print(dumps(job.result, ensure_ascii=False, indent=2))
    return 0


def parse_args() -> argparse.Namespace:
    """외부 호출 여부를 명시적으로 선택하게 한다."""

    parser = argparse.ArgumentParser()
    parser.add_argument(
        "--validate-only",
        action="store_true",
        help="합성 입력만 검증하고 GMS를 호출하지 않습니다.",
    )
    return parser.parse_args()


if __name__ == "__main__":
    arguments = parse_args()
    raise SystemExit(
        asyncio.run(run_smoke(validate_only=arguments.validate_only))
    )
