"""In-memory job state and background transcription execution."""

from datetime import datetime, timezone
import logging
from uuid import UUID, uuid4

from app.errors import (
    DebateContextError,
    EvaluationExecutionError,
    TranscriptionError,
)
from app.schemas.evaluation import EvaluationRequest
from app.schemas.evaluation_job import EvaluationJobResult
from app.schemas.jobs import JobAccepted, JobFailure, JobRecord, JobStatus, JobType
from app.schemas.transcription import TranscriptionRequest
from app.services.individual_evaluation import IndividualEvaluationService
from app.services.individual_result import (
    IndividualResultError,
    assemble_individual_result,
)
from app.services.team_evaluation import TeamEvaluationService
from app.services.transcription import TranscriptionService
from app.stores.debate_context import debate_context_store


logger = logging.getLogger(__name__)


class JobStore:
    """작업 상태와 retry용 전사 요청을 프로세스 메모리에 보관한다."""

    def __init__(self) -> None:
        self._jobs: dict[UUID, JobRecord] = {}
        self._transcription_requests: dict[UUID, TranscriptionRequest] = {}
        self._evaluation_requests: dict[UUID, EvaluationRequest] = {}

    def create(
        self,
        *,
        job_type: JobType,
        debate_id: str,
        utterance_id: str | None = None,
        transcription_request: TranscriptionRequest | None = None,
        evaluation_request: EvaluationRequest | None = None,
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
        if evaluation_request is not None:
            self._evaluation_requests[job.job_id] = evaluation_request
        return JobAccepted.model_validate(job.model_dump(by_alias=True))

    def get(self, job_id: UUID) -> JobRecord | None:
        """작업 상태를 반환한다."""

        return self._jobs.get(job_id)

    def get_transcription_request(self, job_id: UUID) -> TranscriptionRequest | None:
        """retry와 background 실행에 필요한 요청을 내부에서만 반환한다."""

        return self._transcription_requests.get(job_id)

    def get_evaluation_request(self, job_id: UUID) -> EvaluationRequest | None:
        """background 평가와 retry에 필요한 요청을 내부에서만 반환한다."""

        return self._evaluation_requests.get(job_id)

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
        self._evaluation_requests.clear()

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
    """background task에서 private audio artifact와 GMS 전사를 처리한다."""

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


async def execute_evaluation(
    payload: EvaluationRequest,
    team_service: TeamEvaluationService,
    individual_service: IndividualEvaluationService,
) -> EvaluationJobResult:
    """팀·개인·발언별 평가를 실행하고 검증된 결과만 반환한다."""

    team_result = await team_service.evaluate(payload)
    individual_result = await individual_service.evaluate_all(payload)
    individual_bundle = assemble_individual_result(
        payload,
        individual_result,
    )
    return EvaluationJobResult(
        debate_room_id=payload.debate_room_id,
        team_reports=team_result.team_reports,
        individual_reports=individual_bundle.individual_reports,
        transcript_feedbacks=individual_bundle.transcript_feedbacks,
    )


async def process_evaluation_job(
    job_id: UUID,
    team_service: TeamEvaluationService,
    individual_service: IndividualEvaluationService,
) -> None:
    """팀·개인·발언별 결과가 모두 검증된 경우에만 job을 완료한다."""

    payload = job_store.get_evaluation_request(job_id)
    if payload is None:
        job_store.fail(
            job_id,
            JobFailure(
                code="EVALUATION_REQUEST_NOT_FOUND",
                message="평가 요청을 찾을 수 없습니다.",
            ),
        )
        return

    if job_store.start(job_id) is None:
        return

    try:
        result = await execute_evaluation(
            payload,
            team_service,
            individual_service,
        )
    except EvaluationExecutionError as exc:
        logger.warning(
            "evaluation job failed job_id=%s code=%s",
            job_id,
            exc.code,
        )
        job_store.fail(
            job_id,
            JobFailure(code=exc.code, message=exc.message),
        )
    except IndividualResultError:
        logger.warning(
            "evaluation result assembly failed job_id=%s",
            job_id,
        )
        job_store.fail(
            job_id,
            JobFailure(
                code="EVALUATION_VALIDATION_FAILED",
                message="평가 결과 검증에 실패했습니다.",
            ),
        )
    except Exception as exc:  # noqa: BLE001 - background task must finish safely.
        logger.error(
            "evaluation job failed unexpectedly job_id=%s error_type=%s",
            job_id,
            type(exc).__name__,
        )
        job_store.fail(
            job_id,
            JobFailure(
                code="EVALUATION_FAILED",
                message="평가 처리 중 오류가 발생했습니다.",
            ),
        )
    else:
        job_store.complete(job_id, result.model_dump(mode="json"))
