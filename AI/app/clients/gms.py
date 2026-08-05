"""SSAFY GMS OpenAI 호환 전사 endpoint를 호출하는 HTTP client."""

from __future__ import annotations

import logging
from pathlib import Path
from time import perf_counter
from typing import Any

import httpx
from prometheus_client import Histogram

from app.core.config import Settings


logger = logging.getLogger(__name__)

GMS_TRANSCRIPTION_SECONDS = Histogram(
    "gms_transcription_seconds",
    "GMS Whisper 전사 요청이 끝날 때까지 걸린 시간",
    labelnames=("outcome",),
    buckets=(0.5, 1.0, 2.0, 5.0, 10.0, 20.0, 30.0, 60.0, 120.0),
)


class GmsError(Exception):
    """GMS 호출 중 발생하는 오류의 기본 클래스."""


class GmsConfigurationError(GmsError):
    """GMS key 등 provider 설정이 없을 때 발생한다."""


class GmsTimeoutError(GmsError):
    """GMS 요청 시간이 초과될 때 발생한다."""


class GmsProviderError(GmsError):
    """GMS HTTP 오류 또는 네트워크 전송 오류를 나타낸다."""

    def __init__(self, status_code: int | None = None) -> None:
        self.status_code = status_code
        super().__init__("GMS provider request failed")


class GmsResponseError(GmsError):
    """GMS가 예상한 `{\"text\": \"...\"}` 형식으로 응답하지 않을 때 발생한다."""


class GmsTranscriptionClient:
    """완료된 오디오를 로컬에 저장하지 않고 GMS로 전달한다."""

    def __init__(
        self,
        settings: Settings,
        transport: httpx.AsyncBaseTransport | None = None,
    ) -> None:
        self.settings = settings
        self._transport = transport

    async def transcribe(
        self,
        *,
        filename: str,
        content: bytes,
        content_type: str,
        language: str,
    ) -> str:
        """GMS를 호출하고 provider 응답의 text 필드만 반환한다."""

        started = perf_counter()
        outcome = "error"
        try:
            text = await self._transcribe(
                filename=filename,
                content=content,
                content_type=content_type,
                language=language,
            )
            outcome = "success"
            return text
        except GmsTimeoutError:
            outcome = "timeout"
            raise
        finally:
            GMS_TRANSCRIPTION_SECONDS.labels(outcome=outcome).observe(
                perf_counter() - started
            )

    async def _transcribe(
        self,
        *,
        filename: str,
        content: bytes,
        content_type: str,
        language: str,
    ) -> str:
        if not self.settings.gms_key:
            raise GmsConfigurationError("GMS key is not configured")

        # GMS 문서의 Bearer 인증 형식에 맞춘다. key 값은 로그나 오류 메시지에 포함하지 않는다.
        headers = {"Authorization": f"Bearer {self.settings.gms_key}"}

        # multipart form data로 모델·언어·응답 형식과 실제 파일 바이트를 함께 전송한다.
        data = {
            "model": self.settings.gms_model,
            "language": language,
            "response_format": "json",
        }
        file_extension = Path(filename).suffix.lower() or "<unknown>"
        log_context = (
            self.settings.gms_model,
            language,
            file_extension,
            len(content),
            content_type.split(";", 1)[0],
        )
        # 원인 분석에 필요한 메타데이터만 기록한다. Key, 파일명, 오디오 원문은 기록하지 않는다.
        logger.info(
            "GMS transcription request started "
            "model=%s language=%s file_extension=%s file_size_bytes=%d content_type=%s",
            *log_context,
        )
        files = {
            "file": (filename, content, content_type.split(";", 1)[0]),
        }

        try:
            # AsyncClient를 사용해 GMS 응답을 기다리는 동안 FastAPI event loop를 막지 않는다.
            async with httpx.AsyncClient(
                timeout=self.settings.gms_timeout_seconds,
                transport=self._transport,
            ) as client:
                response = await client.post(
                    self.settings.gms_transcription_url,
                    headers=headers,
                    data=data,
                    files=files,
                )
        except httpx.TimeoutException as exc:
            logger.warning(
                "GMS transcription timed out "
                "model=%s language=%s file_extension=%s file_size_bytes=%d "
                "timeout_seconds=%s",
                self.settings.gms_model,
                language,
                file_extension,
                len(content),
                self.settings.gms_timeout_seconds,
            )
            raise GmsTimeoutError() from exc
        except httpx.HTTPError as exc:
            logger.warning(
                "GMS transcription transport error "
                "error_type=%s model=%s language=%s file_extension=%s "
                "file_size_bytes=%d",
                type(exc).__name__,
                self.settings.gms_model,
                language,
                file_extension,
                len(content),
            )
            raise GmsProviderError() from exc

        # provider의 원문 오류 body에는 내부 정보가 포함될 수 있으므로 저장·전달하지 않는다.
        if response.status_code >= 400:
            logger.warning(
                "GMS transcription provider error "
                "status_code=%d model=%s language=%s file_extension=%s "
                "file_size_bytes=%d content_type=%s",
                response.status_code,
                *log_context,
            )
            raise GmsProviderError(status_code=response.status_code)

        try:
            payload: Any = response.json()
        except ValueError as exc:
            logger.warning(
                "GMS transcription invalid JSON response "
                "status_code=%d content_type=%s",
                response.status_code,
                response.headers.get("content-type", ""),
            )
            raise GmsResponseError() from exc

        # v1 내부 계약은 전체 provider 응답이 아니라 전사 text만 사용한다.
        if not isinstance(payload, dict) or not isinstance(payload.get("text"), str):
            logger.warning(
                "GMS transcription response missing text "
                "status_code=%d content_type=%s",
                response.status_code,
                response.headers.get("content-type", ""),
            )
            raise GmsResponseError()
        logger.info(
            "GMS transcription succeeded status_code=%d model=%s "
            "language=%s file_extension=%s file_size_bytes=%d",
            response.status_code,
            self.settings.gms_model,
            language,
            file_extension,
            len(content),
        )
        return payload["text"]
