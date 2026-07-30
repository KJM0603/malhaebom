"""In-memory job state and background transcription execution."""

from datetime import datetime, timezone
import logging
from uuid import UUID, uuid4

from app.errors import DebateContextError, TranscriptionError
from app.schemas.jobs import JobAccepted, JobFailure, JobRecord, JobStatus, JobType
from app.schemas.transcription import TranscriptionRequest
from app.services.transcription import TranscriptionService
from app.stores.debate_context import debate_context_store


logger = logging.getLogger(__name__)


class JobStore:
    """작업 상태와 retry용 전사 요청을 프로세스 메모리에 보관한다."""

    def __init__(self) -> None:
        self._jobs: dict[UUID, JobRecord] = {}
        self._transcription_requests: dict[UUID, TranscriptionRequest] = {}

    def create(
        self,
        *,
        job_type: JobType,
        debate_id: str,
        utterance_id: str | None = None,
        transcription_request: TranscriptionRequest | None = None,
    ) -> JobAccepted:
        """PENDING 상태의 작업을 생성한다."""

        job = JobRecord(
            jobId=uuid4(),
            jobType=job_type,
            status=JobStatus.PENDING,
            debate_id=debate_id,
            utterance_id=utterance_id,
            createdAt=datetime.now(timezone.utc),
        )
        self._jobs[job.job_id] = job
        if transcription_request is not None:
            self._transcription_requests[job.job_id] = transcription_request
        return JobAccepted.model_validate(job.model_dump(by_alias=True))

    def get(self, job_id: UUID) -> JobRecord | None:
        """작업 상태를 반환한다."""

        return self._jobs.get(job_id)

    def get_transcription_request(self, job_id: UUID) -> TranscriptionRequest | None:
        """retry와 background 실행에 필요한 요청을 내부에서만 반환한다."""

        return self._transcription_requests.get(job_id)

    def start(self, job_id: UUID) -> JobRecord | None:
        """작업을 PROCESSING 상태로 변경한다."""

        job = self._jobs.get(job_id)
        if job is None:
            return None
        job.status = JobStatus.PROCESSING
        job.progress = 10
        job.failure = None
        job.started_at = datetime.now(timezone.utc)
        job.completed_at = None
        return job

    def complete(self, job_id: UUID, result: dict[str, object]) -> JobRecord | None:
        """전사 결과를 저장하고 작업을 완료한다."""

        job = self._jobs.get(job_id)
        if job is None:
            return None
        job.status = JobStatus.COMPLETED
        job.progress = 100
        job.result = result
        job.failure = None
        job.completed_at = datetime.now(timezone.utc)
        return job

    def fail(self, job_id: UUID, failure: JobFailure) -> JobRecord | None:
        """안전한 오류 정보만 저장하고 작업을 실패 처리한다."""

        job = self._jobs.get(job_id)
        if job is None:
            return None
        job.status = JobStatus.FAILED
        job.failure = failure
        job.result = None
        job.completed_at = datetime.now(timezone.utc)
        return job

    def clear(self) -> None:
        """테스트 간 singleton 상태를 초기화한다."""

        self._jobs.clear()
        self._transcription_requests.clear()

    def retry(self, job_id: UUID) -> JobAccepted | None:
        """실패한 작업을 다시 PENDING 상태로 되돌린다."""

        job = self._jobs.get(job_id)
        if job is None or job.status != JobStatus.FAILED:
            return None
        job.status = JobStatus.PENDING
        job.progress = 0
        job.failure = None
        job.started_at = None
        job.completed_at = None
        job.result = None
        job.retry_count += 1
        return JobAccepted.model_validate(job.model_dump(by_alias=True))


job_store = JobStore()


async def process_transcription_job(
    job_id: UUID,
    transcription_service: TranscriptionService,
) -> None:
    """background task에서 MinIO 조회와 GMS 전사를 실행한다."""

    payload = job_store.get_transcription_request(job_id)
    if payload is None:
        job_store.fail(
            job_id,
            JobFailure(
                code="TRANSCRIPTION_REQUEST_NOT_FOUND",
                message="전사 요청을 찾을 수 없습니다.",
            ),
        )
        return

    if job_store.start(job_id) is None:
        return

    try:
        # background 실행 시점에도 등록된 발언이 존재하는지 확인한다.
        debate_context_store.mark_transcription_processing(payload)
        result = await transcription_service.transcribe(payload)
        debate_context_store.record_transcription(payload, result)
    except DebateContextError as exc:
        logger.warning(
            "transcription context update failed job_id=%s code=%s",
            job_id,
            exc.code,
        )
        try:
            debate_context_store.mark_transcription_failed(payload)
        except DebateContextError:
            pass
        job_store.fail(
            job_id,
            JobFailure(code=exc.code, message=exc.message),
        )
    except TranscriptionError as exc:
        try:
            debate_context_store.mark_transcription_failed(payload)
        except DebateContextError:
            pass
        logger.warning(
            "transcription job failed job_id=%s code=%s status_code=%d",
            job_id,
            exc.code,
            exc.status_code,
        )
        job_store.fail(
            job_id,
            JobFailure(code=exc.code, message=exc.message),
        )
    except Exception as exc:  # noqa: BLE001 - background task must finish safely.
        try:
            debate_context_store.mark_transcription_failed(payload)
        except DebateContextError:
            pass
        logger.error(
            "transcription job failed unexpectedly job_id=%s error_type=%s",
            job_id,
            type(exc).__name__,
        )
        job_store.fail(
            job_id,
            JobFailure(
                code="TRANSCRIPTION_FAILED",
                message="전사 처리 중 오류가 발생했습니다.",
            ),
        )
    else:
        # GMS 성공 결과는 job과 사전 생성된 토론 세션 map에 함께 반영된다.
        job_store.complete(job_id, result.model_dump())
