"""Authenticated, retryable callbacks to the debate backend."""
from __future__ import annotations

from enum import StrEnum

import httpx

from app.core.config import Settings


class BackendCallbackError(RuntimeError):
    pass


class BackendCallbackOutcome(StrEnum):
    APPLIED_OR_IDEMPOTENT = "APPLIED_OR_IDEMPOTENT"
    TERMINAL_IMMUTABLE = "TERMINAL_IMMUTABLE"
    STALE_TERMINAL = "STALE_TERMINAL"


class BackendCallbackClient:
    def __init__(self, settings: Settings, transport: httpx.AsyncBaseTransport | None = None) -> None:
        self.settings = settings
        self.transport = transport

    async def send(
        self,
        transcript_id: str,
        payload: dict[str, object],
        *,
        terminal: bool = False,
    ) -> BackendCallbackOutcome:
        base_url = self.settings.backend_base_url
        if not base_url or not self.settings.recorder_ai_to_be_token:
            raise BackendCallbackError("BACKEND_CALLBACK_NOT_CONFIGURED")
        url = f"{base_url.rstrip('/')}/internal/backend/v1/debate-transcripts/{transcript_id}/transcription"
        headers = {"X-AI-Callback-Token": self.settings.recorder_ai_to_be_token}
        try:
            async with httpx.AsyncClient(timeout=self.settings.recorder_callback_timeout_seconds, transport=self.transport) as client:
                response = await client.put(url, json=payload, headers=headers)
        except httpx.HTTPError as exc:
            raise BackendCallbackError("BACKEND_CALLBACK_UNAVAILABLE") from exc
        # Only Backend's explicit immutable-terminal code is a disposal ACK.
        # Other 409 responses can indicate a wrong recording id or conflicting
        # payload and must retain the WAV for diagnosis/retry.
        if response.status_code == 409:
            try:
                error_code = response.json().get("error", {}).get("code")
            except (ValueError, AttributeError):
                error_code = None
            if error_code == "RECORDING_TERMINAL_IMMUTABLE":
                return (
                    BackendCallbackOutcome.TERMINAL_IMMUTABLE
                    if terminal
                    else BackendCallbackOutcome.STALE_TERMINAL
                )
        if response.status_code >= 300:
            raise BackendCallbackError(f"BACKEND_CALLBACK_REJECTED:{response.status_code}")
        return BackendCallbackOutcome.APPLIED_OR_IDEMPOTENT

    async def transcribing(
        self, *, recording_id: str, transcript_id: str, attempt: int, job_id: str
    ) -> BackendCallbackOutcome:
        return await self.send(transcript_id, {"recordingId": recording_id, "attempt": attempt, "jobId": job_id, "status": "TRANSCRIBING"})

    async def completed(
        self,
        *,
        recording_id: str,
        transcript_id: str,
        attempt: int,
        job_id: str,
        text: str,
        language: str,
        model: str,
    ) -> BackendCallbackOutcome:
        return await self.send(transcript_id, {"recordingId": recording_id, "attempt": attempt, "jobId": job_id, "status": "COMPLETED", "text": text, "language": language, "model": model}, terminal=True)

    async def failed(
        self,
        *,
        recording_id: str,
        transcript_id: str,
        attempt: int,
        job_id: str,
        error_code: str,
    ) -> BackendCallbackOutcome:
        return await self.send(transcript_id, {"recordingId": recording_id, "attempt": attempt, "jobId": job_id, "status": "FAILED", "failureCode": error_code}, terminal=True)
