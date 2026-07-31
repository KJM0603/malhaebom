"""Backend-to-AI contract endpoints."""

from collections.abc import Awaitable, Callable
from uuid import UUID

from fastapi import APIRouter, BackgroundTasks, Depends, HTTPException, Request, status

from app.clients.gms_evaluation import GmsEvaluationLlmClient
from app.core.config import Settings, get_settings
from app.schemas.common import SuccessResponse
from app.schemas.evaluation import EvaluationRequest
from app.schemas.jobs import JobType
from app.schemas.transcription import TranscriptionRequest
from app.services.individual_evaluation import IndividualEvaluationService
from app.services.jobs import (
    job_store,
    process_evaluation_job,
    process_transcription_job,
)
from app.services.structured_llm import StructuredLlmExecutor
from app.services.team_evaluation import TeamEvaluationService
from app.services.transcription import TranscriptionService
from app.stores.debate_context import debate_context_store

router = APIRouter()
TranscriptionJobRunner = Callable[[UUID], Awaitable[None]]
EvaluationJobRunner = Callable[[UUID], Awaitable[None]]


def success(request: Request, data: object) -> SuccessResponse:
    """Wrap data in the common success envelope."""

    return SuccessResponse(
        data=data,
        requestId=request.state.request_id,
    )


def get_transcription_job_runner(
    settings: Settings = Depends(get_settings),
) -> TranscriptionJobRunner:
    """GMS client를 포함한 background 전사 runner를 요청 단위로 생성한다."""

    transcription_service = TranscriptionService(settings)

    async def runner(job_id: UUID) -> None:
        await process_transcription_job(job_id, transcription_service)

    return runner


def get_evaluation_job_runner(
    settings: Settings = Depends(get_settings),
) -> EvaluationJobRunner:
    """GMS client와 공통 검증기를 공유하는 평가 runner를 생성한다."""

    client = GmsEvaluationLlmClient(settings)
    executor = StructuredLlmExecutor.from_settings(settings)
    team_service = TeamEvaluationService(client, executor)
    individual_service = IndividualEvaluationService(client, executor)

    async def runner(job_id: UUID) -> None:
        await process_evaluation_job(
            job_id,
            team_service,
            individual_service,
        )

    return runner


@router.post(
    "/transcriptions",
    status_code=status.HTTP_202_ACCEPTED,
    response_model=SuccessResponse,
    tags=["transcriptions"],
)
async def request_transcription(
    payload: TranscriptionRequest,
    request: Request,
    background_tasks: BackgroundTasks,
    runner: TranscriptionJobRunner = Depends(get_transcription_job_runner),
) -> SuccessResponse:
    """요청을 접수하고 GMS 전사를 background task로 시작한다."""

    # 토론 생성 시 미리 등록된 발언만 전사할 수 있도록 접수 단계에서 확인한다.
    debate_context_store.validate_transcription_target(payload)

    job = job_store.create(
        job_type=JobType.TRANSCRIPTION,
        debate_id=payload.debate_id,
        utterance_id=payload.utterance_id,
        transcription_request=payload,
    )
    background_tasks.add_task(runner, job.job_id)
    return success(request, job)


@router.post(
    "/evaluations",
    status_code=status.HTTP_202_ACCEPTED,
    response_model=SuccessResponse,
    tags=["evaluations"],
)
async def request_evaluation(
    payload: EvaluationRequest,
    request: Request,
    background_tasks: BackgroundTasks,
    runner: EvaluationJobRunner = Depends(get_evaluation_job_runner),
) -> SuccessResponse:
    """평가 요청을 접수하고 팀·개인 평가 background task를 시작한다."""

    job = job_store.create(
        job_type=JobType.EVALUATION,
        debate_id=str(payload.debate_room_id),
        evaluation_request=payload,
    )
    background_tasks.add_task(runner, job.job_id)
    return success(request, job)


@router.get(
    "/jobs/{job_id}",
    response_model=SuccessResponse,
    tags=["jobs"],
)
async def get_job(job_id: UUID, request: Request) -> SuccessResponse:
    """Return the current sample job state."""

    job = job_store.get(job_id)
    if job is None:
        raise HTTPException(status_code=404, detail="AI 작업을 찾을 수 없습니다.")
    return success(request, job)


@router.post(
    "/jobs/{job_id}/retry",
    status_code=status.HTTP_202_ACCEPTED,
    response_model=SuccessResponse,
    tags=["jobs"],
)
async def retry_job(
    job_id: UUID,
    request: Request,
    background_tasks: BackgroundTasks,
    transcription_runner: TranscriptionJobRunner = Depends(
        get_transcription_job_runner
    ),
    evaluation_runner: EvaluationJobRunner = Depends(
        get_evaluation_job_runner
    ),
) -> SuccessResponse:
    """실패한 전사·평가 작업을 다시 접수해 background task로 실행한다."""

    existing_job = job_store.get(job_id)
    if existing_job is None:
        raise HTTPException(status_code=404, detail="AI 작업을 찾을 수 없습니다.")

    if existing_job.job_type == JobType.TRANSCRIPTION:
        payload = job_store.get_transcription_request(job_id)
        if payload is None:
            raise HTTPException(status_code=404, detail="전사 요청을 찾을 수 없습니다.")
        debate_context_store.validate_transcription_target(payload)
    elif job_store.get_evaluation_request(job_id) is None:
        raise HTTPException(status_code=404, detail="평가 요청을 찾을 수 없습니다.")

    job = job_store.retry(job_id)
    if job is None:
        raise HTTPException(status_code=404, detail="AI 작업을 찾을 수 없습니다.")
    if job.job_type == JobType.TRANSCRIPTION:
        payload = job_store.get_transcription_request(job_id)
        if payload is not None:
            debate_context_store.reset_transcription(payload)
        background_tasks.add_task(transcription_runner, job.job_id)
    else:
        background_tasks.add_task(evaluation_runner, job.job_id)
    return success(request, job)
