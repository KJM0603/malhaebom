"""Recorder가 만든 private audio artifact를 GMS Whisper로 전사한다."""

from __future__ import annotations

from pathlib import Path

from app.clients.audio_source import LocalAudioSourceClient
from app.clients.gms import (
    GmsConfigurationError,
    GmsProviderError,
    GmsResponseError,
    GmsTimeoutError,
    GmsTranscriptionClient,
)
from app.core.config import Settings
from app.errors import TranscriptionError
from app.schemas.transcription import TranscriptionRequest, TranscriptionResponse


SUPPORTED_EXTENSIONS = {
    ".flac",
    ".mp3",
    ".mp4",
    ".mpeg",
    ".mpga",
    ".m4a",
    ".ogg",
    ".wav",
    ".webm",
}

SUPPORTED_CONTENT_TYPES = {
    "audio/flac",
    "audio/m4a",
    "audio/mp3",
    "audio/mp4",
    "audio/mpeg",
    "audio/ogg",
    "audio/wav",
    "audio/webm",
    "audio/x-m4a",
    "video/mp4",
    "video/webm",
    "",
    "application/octet-stream",
}

CONTENT_TYPE_EXTENSIONS = {
    "audio/flac": ".flac",
    "audio/m4a": ".m4a",
    "audio/mp3": ".mp3",
    "audio/mp4": ".mp4",
    "audio/mpeg": ".mpeg",
    "audio/ogg": ".ogg",
    "audio/wav": ".wav",
    "audio/webm": ".webm",
    "audio/x-m4a": ".m4a",
    "video/mp4": ".mp4",
    "video/webm": ".webm",
}


def _invalid(code: str, message: str, status_code: int) -> None:
    """검증 오류를 공통 전사 오류로 만든다."""

    raise TranscriptionError(code=code, message=message, status_code=status_code)


def normalize_language(language: str) -> str:
    """GMS에 전달할 언어 코드를 ISO-639-1 두 글자로 제한한다."""

    normalized = language.strip().lower()
    if len(normalized) != 2 or not normalized.isascii() or not normalized.isalpha():
        _invalid(
            "INVALID_LANGUAGE",
            "language는 ISO-639-1 두 글자 코드여야 합니다.",
            422,
        )
    return normalized


def _normalize_filename(filename: str, content_type: str) -> str:
    """URL에 확장자가 없을 때 응답 MIME에서 안전한 확장자를 보완한다."""

    safe_filename = Path(filename).name or "downloaded-audio"
    if Path(safe_filename).suffix.lower() in SUPPORTED_EXTENSIONS:
        return safe_filename

    extension = CONTENT_TYPE_EXTENSIONS.get(content_type)
    if extension and not Path(safe_filename).suffix:
        return safe_filename + extension
    return safe_filename


def validate_audio(
    *,
    filename: str,
    content: bytes,
    content_type: str,
    max_audio_bytes: int,
) -> None:
    """파일명·MIME·빈 파일·크기를 GMS 전송 전에 검증한다."""

    extension = Path(filename).suffix.lower()
    if extension not in SUPPORTED_EXTENSIONS:
        _invalid(
            "UNSUPPORTED_AUDIO_FORMAT",
            "지원하지 않는 오디오 파일 형식입니다.",
            415,
        )

    normalized_content_type = content_type.split(";", 1)[0].lower()
    if normalized_content_type not in SUPPORTED_CONTENT_TYPES:
        _invalid(
            "UNSUPPORTED_AUDIO_FORMAT",
            "지원하지 않는 오디오 MIME type입니다.",
            415,
        )

    if not content:
        _invalid("EMPTY_AUDIO_FILE", "오디오 파일이 비어 있습니다.", 400)

    if len(content) > max_audio_bytes:
        _invalid(
            "AUDIO_TOO_LARGE",
            f"오디오 파일은 {max_audio_bytes} bytes 이하만 사용할 수 있습니다.",
            413,
        )


class TranscriptionService:
    """다운로드한 오디오를 현재 GMS Whisper client로 전사한다."""

    def __init__(
        self,
        settings: Settings,
        source_client: LocalAudioSourceClient | None = None,
        gms_client: GmsTranscriptionClient | None = None,
    ) -> None:
        self.settings = settings
        self.source_client = source_client or LocalAudioSourceClient(settings)
        self.gms_client = gms_client or GmsTranscriptionClient(settings)

    async def transcribe(self, payload: TranscriptionRequest) -> TranscriptionResponse:
        """Private recorder artifact를 읽고 Whisper text를 반환한다."""

        normalized_language = normalize_language(payload.language)
        if not self.settings.gms_key:
            raise TranscriptionError(
                code="GMS_NOT_CONFIGURED",
                message="GMS_KEY 환경변수가 설정되지 않았습니다.",
                status_code=503,
            )

        downloaded = await self.source_client.download(payload.audio_path)
        filename = _normalize_filename(downloaded.filename, downloaded.content_type)
        validate_audio(
            filename=filename,
            content=downloaded.content,
            content_type=downloaded.content_type,
            max_audio_bytes=self.settings.max_audio_bytes,
        )

        try:
            text = await self.gms_client.transcribe(
                filename=filename,
                content=downloaded.content,
                content_type=downloaded.content_type,
                language=normalized_language,
            )
        except GmsConfigurationError as exc:
            raise TranscriptionError(
                code="GMS_NOT_CONFIGURED",
                message="GMS 연동 설정이 올바르지 않습니다.",
                status_code=503,
            ) from exc
        except GmsTimeoutError as exc:
            raise TranscriptionError(
                code="GMS_TIMEOUT",
                message="GMS 전사 요청 시간이 초과되었습니다.",
                status_code=504,
            ) from exc
        except GmsProviderError as exc:
            raise TranscriptionError(
                code="GMS_PROVIDER_ERROR",
                message="GMS 전사 요청이 실패했습니다.",
                status_code=502,
            ) from exc
        except GmsResponseError as exc:
            raise TranscriptionError(
                code="GMS_INVALID_RESPONSE",
                message="GMS 응답 형식이 올바르지 않습니다.",
                status_code=502,
            ) from exc

        return TranscriptionResponse(
            text=text,
            language=normalized_language,
            model=self.settings.gms_model,
        )

    async def transcribe_file(self, path: str, language: str = "ko") -> TranscriptionResponse:
        """Transcribe one recorder-produced WAV without exposing a storage key."""
        normalized_language = normalize_language(language)
        if not self.settings.gms_key:
            raise TranscriptionError(code="GMS_NOT_CONFIGURED", message="GMS_KEY is not configured.", status_code=503)
        downloaded = await self.source_client.download(path)
        filename = _normalize_filename(downloaded.filename, downloaded.content_type)
        validate_audio(filename=filename, content=downloaded.content, content_type=downloaded.content_type, max_audio_bytes=self.settings.max_audio_bytes)
        try:
            text = await self.gms_client.transcribe(filename=filename, content=downloaded.content, content_type=downloaded.content_type, language=normalized_language)
        except GmsConfigurationError as exc:
            raise TranscriptionError(code="GMS_NOT_CONFIGURED", message="GMS configuration is invalid.", status_code=503) from exc
        except GmsTimeoutError as exc:
            raise TranscriptionError(code="GMS_TIMEOUT", message="GMS transcription timed out.", status_code=504) from exc
        except GmsProviderError as exc:
            raise TranscriptionError(code="GMS_PROVIDER_ERROR", message="GMS transcription failed.", status_code=502) from exc
        except GmsResponseError as exc:
            raise TranscriptionError(code="GMS_INVALID_RESPONSE", message="GMS returned an invalid response.", status_code=502) from exc
        return TranscriptionResponse(text=text, language=normalized_language, model=self.settings.gms_model)
