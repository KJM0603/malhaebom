"""Idempotent recorder artifact -> GMS job execution and callbacks."""
from __future__ import annotations

import asyncio
import time
from pathlib import Path
from uuid import uuid4

from app.clients.backend import (
    BackendCallbackClient,
    BackendCallbackError,
    BackendCallbackOutcome,
)
from app.core.config import Settings
from app.errors import DebateContextError, TranscriptionError
from app.schemas.recorder import TranscriptResult
from app.services.transcription import TranscriptionService


class RecordingJobCoordinator:
    def __init__(
        self,
        settings: Settings,
        service: TranscriptionService | None = None,
        callback_client: BackendCallbackClient | None = None,
        context_store: object | None = None,
    ) -> None:
        self.settings = settings
        self.service = service or TranscriptionService(settings)
        self.callback = callback_client or BackendCallbackClient(settings)
        self.context_store = context_store
        self.jobs: dict[str, asyncio.Task[TranscriptResult]] = {}
        self._job_inputs: dict[str, tuple[str, ...]] = {}
        self._completed_at: dict[str, float] = {}
        self.semaphore = asyncio.Semaphore(settings.recorder_max_concurrent_stt)
        self._cleanup_tasks: set[asyncio.Task[None]] = set()

    async def submit(
        self,
        *,
        recording_id: str,
        transcript_id: str,
        audio_path: str,
        debate_id: str | None = None,
        language: str = "ko",
        attempt: int = 1,
    ) -> TranscriptResult:
        self._prune_jobs()
        job_input = (
            "transcribe",
            debate_id or "",
            transcript_id,
            str(Path(audio_path).resolve()),
            "",
        )
        existing = self.jobs.get(recording_id)
        if existing is not None:
            if self._job_inputs.get(recording_id) != job_input:
                raise ValueError("RECORDING_JOB_CONFLICT")
            return await existing
        job_id = str(uuid4())

        async def run() -> TranscriptResult:
            # TRANSCRIBING means a worker slot has actually started this job,
            # not merely that the process-local queue accepted it. Backend
            # refreshes the result deadline when this callback is acknowledged.
            async with self.semaphore:
                announced = await self._announce_transcribing(
                    recording_id=recording_id,
                    transcript_id=transcript_id,
                    attempt=attempt,
                    job_id=job_id,
                )
                if announced == BackendCallbackOutcome.STALE_TERMINAL:
                    self._mark_projection_error(
                        debate_id,
                        transcript_id,
                        "STALE_RECORDING_ATTEMPT",
                    )
                    self._schedule_cleanup(audio_path=audio_path)
                    return TranscriptResult(
                        recording_id=recording_id,
                        transcript_id=transcript_id,
                        status="FAILED",
                        error_code="STALE_RECORDING_ATTEMPT",
                    )
                if announced is None:
                    response = TranscriptResult(
                        recording_id=recording_id,
                        transcript_id=transcript_id,
                        status="FAILED",
                        error_code="BACKEND_CALLBACK_UNAVAILABLE",
                    )
                    delivered = await self._terminal_callback(
                        response,
                        debate_id,
                        attempt,
                        job_id,
                        language,
                        self.settings.gms_model,
                        audio_path,
                    )
                    if delivered:
                        Path(audio_path).unlink(missing_ok=True)
                    return response
                if not self._mark_processing(
                    debate_id, transcript_id, recording_id
                ):
                    response = TranscriptResult(
                        recording_id=recording_id,
                        transcript_id=transcript_id,
                        status="FAILED",
                        error_code="CONTEXT_PROJECTION_MISSING",
                    )
                    delivered = await self._terminal_callback(
                        response,
                        debate_id,
                        attempt,
                        job_id,
                        language,
                        self.settings.gms_model,
                        audio_path,
                    )
                    if delivered:
                        Path(audio_path).unlink(missing_ok=True)
                    return response
                try:
                    result = await self.service.transcribe_file(audio_path, language)
                    response = TranscriptResult(recording_id=recording_id, transcript_id=transcript_id, status="COMPLETED", text=result.text)
                    delivered = await self._terminal_callback(response, debate_id, attempt, job_id, result.language, result.model, audio_path)
                    if delivered:
                        Path(audio_path).unlink(missing_ok=True)
                    return response
                except TranscriptionError as exc:
                    response = TranscriptResult(recording_id=recording_id, transcript_id=transcript_id, status="FAILED", error_code=exc.code)
                    delivered = await self._terminal_callback(response, debate_id, attempt, job_id, language, self.settings.gms_model, audio_path)
                    if delivered:
                        Path(audio_path).unlink(missing_ok=True)
                    return response
                except Exception:
                    response = TranscriptResult(recording_id=recording_id, transcript_id=transcript_id, status="FAILED", error_code="TRANSCRIPTION_FAILED")
                    delivered = await self._terminal_callback(response, debate_id, attempt, job_id, language, self.settings.gms_model, audio_path)
                    if delivered:
                        Path(audio_path).unlink(missing_ok=True)
                    return response

        task = asyncio.create_task(run())
        self.jobs[recording_id] = task
        self._job_inputs[recording_id] = job_input
        task.add_done_callback(
            lambda completed, key=recording_id: self._mark_completed(
                key, completed
            )
        )
        return await task

    async def fail(
        self,
        *,
        recording_id: str,
        transcript_id: str,
        audio_path: str,
        error_code: str,
        debate_id: str | None = None,
        attempt: int = 1,
    ) -> TranscriptResult:
        self._prune_jobs()
        job_input = (
            "failed",
            debate_id or "",
            transcript_id,
            str(Path(audio_path).resolve()),
            error_code,
        )
        existing = self.jobs.get(recording_id)
        if existing is not None:
            if self._job_inputs.get(recording_id) != job_input:
                raise ValueError("RECORDING_JOB_CONFLICT")
            return await existing
        job_id = str(uuid4())

        async def run() -> TranscriptResult:
            response = TranscriptResult(
                recording_id=recording_id,
                transcript_id=transcript_id,
                status="FAILED",
                error_code=error_code,
            )
            delivered = await self._terminal_callback(
                response,
                debate_id,
                attempt,
                job_id,
                "ko",
                self.settings.gms_model,
                audio_path,
            )
            if delivered:
                Path(audio_path).unlink(missing_ok=True)
            return response

        task = asyncio.create_task(run())
        self.jobs[recording_id] = task
        self._job_inputs[recording_id] = job_input
        task.add_done_callback(
            lambda completed, key=recording_id: self._mark_completed(
                key, completed
            )
        )
        return await task

    def _mark_completed(
        self, recording_id: str, task: asyncio.Task[TranscriptResult]
    ) -> None:
        if self.jobs.get(recording_id) is task:
            self._completed_at[recording_id] = time.monotonic()

    def _prune_jobs(self) -> None:
        cutoff = time.monotonic() - self.settings.recorder_idempotency_ttl_seconds
        for recording_id, completed_at in list(self._completed_at.items()):
            if completed_at > cutoff:
                continue
            self._completed_at.pop(recording_id, None)
            self._job_inputs.pop(recording_id, None)
            task = self.jobs.get(recording_id)
            if task is not None and task.done():
                self.jobs.pop(recording_id, None)

    async def _announce_transcribing(
        self,
        *,
        recording_id: str,
        transcript_id: str,
        attempt: int,
        job_id: str,
    ) -> BackendCallbackOutcome | None:
        """Retry the monotonic pre-GMS acknowledgement without calling GMS."""
        max_attempts = self.settings.recorder_callback_max_attempts
        for retry in range(max_attempts):
            try:
                outcome = await self.callback.transcribing(
                    recording_id=recording_id,
                    transcript_id=transcript_id,
                    attempt=attempt,
                    job_id=job_id,
                )
                return outcome or BackendCallbackOutcome.APPLIED_OR_IDEMPOTENT
            except BackendCallbackError:
                if retry == max_attempts - 1:
                    return None
                await asyncio.sleep(
                    self.settings.recorder_callback_retry_base_delay_seconds
                    * (2**retry)
                )
        return None

    async def _terminal_callback(
        self,
        result: TranscriptResult,
        debate_id: str | None,
        attempt: int,
        job_id: str,
        language: str,
        model: str,
        audio_path: str = "",
    ) -> BackendCallbackOutcome | None:
        sender = self.callback.completed if result.status == "COMPLETED" else self.callback.failed
        max_attempts = self.settings.recorder_callback_max_attempts
        for retry in range(max_attempts):
            try:
                if result.status == "COMPLETED":
                    outcome = await sender(recording_id=result.recording_id, transcript_id=result.transcript_id, attempt=attempt, job_id=job_id, text=result.text or "", language=language, model=model)
                else:
                    outcome = await sender(recording_id=result.recording_id, transcript_id=result.transcript_id, attempt=attempt, job_id=job_id, error_code=result.error_code or "TRANSCRIPTION_FAILED")
                normalized = outcome or BackendCallbackOutcome.APPLIED_OR_IDEMPOTENT
                if normalized == BackendCallbackOutcome.APPLIED_OR_IDEMPOTENT:
                    if not self._project_terminal(
                        debate_id,
                        result,
                        language=language,
                        model=model,
                    ):
                        self._schedule_cleanup(audio_path=audio_path)
                        return None
                else:
                    self._mark_projection_error(
                        debate_id,
                        result.transcript_id,
                        "BACKEND_TERMINAL_IMMUTABLE",
                    )
                return normalized
            except BackendCallbackError:
                if retry == max_attempts - 1:
                    self._schedule_cleanup(audio_path=audio_path)
                    return None
                await asyncio.sleep(
                    self.settings.recorder_callback_retry_base_delay_seconds
                    * (2**retry)
                )

    def _mark_processing(
        self, debate_id: str | None, transcript_id: str, recording_id: str
    ) -> bool:
        if debate_id is None or self.context_store is None:
            return True
        try:
            self.context_store.mark_processing_by_transcript(
                debate_id, transcript_id, recording_id
            )
            return True
        except DebateContextError as exc:
            self._mark_projection_error(
                debate_id, transcript_id, exc.code
            )
            return False

    def _project_terminal(
        self,
        debate_id: str | None,
        result: TranscriptResult,
        *,
        language: str,
        model: str,
    ) -> bool:
        if debate_id is None or self.context_store is None:
            return True
        try:
            if result.status == "COMPLETED":
                self.context_store.record_completed_by_transcript(
                    debate_id,
                    result.transcript_id,
                    result.recording_id,
                    text=result.text or "",
                    language=language,
                    model=model,
                )
            else:
                self.context_store.record_failed_by_transcript(
                    debate_id,
                    result.transcript_id,
                    result.recording_id,
                    failure_code=result.error_code or "TRANSCRIPTION_FAILED",
                )
            return True
        except DebateContextError as exc:
            self._mark_projection_error(
                debate_id, result.transcript_id, exc.code
            )
            return False

    def _mark_projection_error(
        self, debate_id: str | None, transcript_id: str, error_code: str
    ) -> None:
        if debate_id is None or self.context_store is None:
            return
        self.context_store.mark_projection_error(
            debate_id, transcript_id, error_code
        )

    def forget(self, recording_id: str) -> None:
        self.jobs.pop(recording_id, None)
        self._job_inputs.pop(recording_id, None)
        self._completed_at.pop(recording_id, None)

    def _schedule_cleanup(self, *, audio_path: str) -> None:
        """Bound retained artifacts after callback retries are exhausted.

        The path is deliberately passed by the recorder layer in production;
        callers that cannot provide it leave the artifact untouched.
        """
        if not audio_path or audio_path == "":
            return

        async def cleanup() -> None:
            await asyncio.sleep(self.settings.recorder_failed_artifact_ttl_seconds)
            Path(audio_path).unlink(missing_ok=True)

        task = asyncio.create_task(cleanup())
        self._cleanup_tasks.add(task)
        task.add_done_callback(self._cleanup_tasks.discard)

    async def close(self) -> None:
        tasks = list(self.jobs.values())
        if tasks:
            await asyncio.gather(*tasks, return_exceptions=True)
        cleanup_tasks = list(self._cleanup_tasks)
        for task in cleanup_tasks:
            task.cancel()
        if cleanup_tasks:
            await asyncio.gather(*cleanup_tasks, return_exceptions=True)
        self.jobs.clear()
        self._job_inputs.clear()
        self._completed_at.clear()
        self._cleanup_tasks.clear()
