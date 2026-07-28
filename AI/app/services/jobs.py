"""In-memory contract stub for AI-001 sample verification."""

from datetime import datetime, timezone
from uuid import UUID, uuid4

from app.schemas.jobs import JobAccepted, JobRecord, JobStatus, JobType


class JobStore:
    """Store sample jobs until persistent execution is implemented in AI-014."""

    def __init__(self) -> None:
        self._jobs: dict[UUID, JobRecord] = {}

    def create(
        self,
        *,
        job_type: JobType,
        debate_id: str,
        utterance_id: str | None = None,
    ) -> JobAccepted:
        """Create a pending job."""

        job = JobRecord(
            jobId=uuid4(),
            jobType=job_type,
            status=JobStatus.PENDING,
            debate_id=debate_id,
            utterance_id=utterance_id,
            createdAt=datetime.now(timezone.utc),
        )
        self._jobs[job.job_id] = job
        return JobAccepted.model_validate(job.model_dump(by_alias=True))

    def get(self, job_id: UUID) -> JobRecord | None:
        """Return a job when it exists."""

        return self._jobs.get(job_id)

    def retry(self, job_id: UUID) -> JobAccepted | None:
        """Return a failed job to the pending state."""

        job = self._jobs.get(job_id)
        if job is None:
            return None
        job.status = JobStatus.PENDING
        job.progress = 0
        job.failure = None
        job.started_at = None
        job.completed_at = None
        job.retry_count += 1
        return JobAccepted.model_validate(job.model_dump(by_alias=True))


job_store = JobStore()
