"""Backend-to-AI contract endpoints."""

from uuid import UUID

from fastapi import APIRouter, HTTPException, Request, status

from app.schemas.common import SuccessResponse
from app.schemas.evaluation import EvaluationRequest
from app.schemas.jobs import JobType
from app.schemas.transcription import TranscriptionRequest
from app.services.jobs import job_store

router = APIRouter()


def success(request: Request, data: object) -> SuccessResponse:
    """Wrap data in the common success envelope."""

    return SuccessResponse(
        data=data,
        requestId=request.state.request_id,
    )


@router.post(
    "/transcriptions",
    status_code=status.HTTP_202_ACCEPTED,
    response_model=SuccessResponse,
    tags=["transcriptions"],
)
async def request_transcription(
    payload: TranscriptionRequest,
    request: Request,
) -> SuccessResponse:
    """Validate a transcription request and register a pending sample job."""

    job = job_store.create(
        job_type=JobType.TRANSCRIPTION,
        debate_id=payload.debate_id,
        utterance_id=payload.utterance_id,
    )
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
) -> SuccessResponse:
    """Validate an evaluation request and register a pending sample job."""

    job = job_store.create(
        job_type=JobType.EVALUATION,
        debate_id=payload.debate.debate_id,
    )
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
async def retry_job(job_id: UUID, request: Request) -> SuccessResponse:
    """Return an existing sample job to the pending state."""

    job = job_store.retry(job_id)
    if job is None:
        raise HTTPException(status_code=404, detail="AI 작업을 찾을 수 없습니다.")
    return success(request, job)
