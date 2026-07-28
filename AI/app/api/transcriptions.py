"""SSAFY GMS Whisper를 사용하는 파일 전사 endpoint."""

from __future__ import annotations

from pathlib import Path
from typing import Annotated

from fastapi import APIRouter, Depends, File, Form, UploadFile

from app.clients.gms import (
    GmsConfigurationError,
    GmsProviderError,
    GmsResponseError,
    GmsTimeoutError,
    GmsTranscriptionClient,
)
from app.config import Settings
from app.errors import TranscriptionError
from app.schemas.transcriptions import TranscriptionResponse

# main.py의 `/internal/ai/v1` prefix와 결합되어 최종 경로는
# `/internal/ai/v1/transcriptions/file`이 된다.
router = APIRouter(prefix="/transcriptions", tags=["transcriptions"])

# GMS Whisper 문서에서 지원하는 확장자만 허용한다.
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

# 브라우저나 multipart client가 보낼 수 있는 대표 MIME type 목록이다.
SUPPORTED_CONTENT_TYPES = {
    "audio/flac",
    "audio/m4a",
    "audio/mp3",
    "audio/mp4",
    "audio/mpeg",
    "audio/ogg",
    "audio/wav",
    "audio/webm",
    "video/mp4",
    "video/webm",
}


def get_settings() -> Settings:
    """현재 프로세스 환경변수로 요청 설정을 만든다."""

    return Settings.from_env()


def get_gms_client(settings: Settings = Depends(get_settings)) -> GmsTranscriptionClient:
    """한 요청에서 사용할 GMS client를 생성한다."""

    return GmsTranscriptionClient(settings)


def _raise_invalid(code: str, message: str, status_code: int) -> None:
    """검증 실패를 API가 노출할 수 있는 오류로 변환한다."""

    raise TranscriptionError(code=code, message=message, status_code=status_code)


def _validate_language(language: str) -> str:
    """GMS에 전달할 언어 코드를 ISO-639-1 두 글자로 제한한다."""

    normalized = language.strip().lower()
    if len(normalized) != 2 or not normalized.isascii() or not normalized.isalpha():
        _raise_invalid(
            "INVALID_LANGUAGE",
            "language는 ISO-639-1 두 글자 코드여야 합니다.",
            422,
        )
    return normalized


def _validate_file(upload: UploadFile, content: bytes, max_audio_bytes: int) -> None:
    """파일명, MIME type, 빈 파일, 최대 크기를 순서대로 검증한다."""

    filename = Path(upload.filename or "").name
    extension = Path(filename).suffix.lower()
    if extension not in SUPPORTED_EXTENSIONS:
        _raise_invalid(
            "UNSUPPORTED_AUDIO_FORMAT",
            "지원하지 않는 오디오 파일 형식입니다.",
            415,
        )

    content_type = (upload.content_type or "").split(";", 1)[0].lower()
    if content_type not in SUPPORTED_CONTENT_TYPES and content_type not in {
        "",
        "application/octet-stream",
    }:
        _raise_invalid(
            "UNSUPPORTED_AUDIO_FORMAT",
            "지원하지 않는 오디오 MIME type입니다.",
            415,
        )

    if not content:
        _raise_invalid("EMPTY_AUDIO_FILE", "오디오 파일이 비어 있습니다.", 400)

    if len(content) > max_audio_bytes:
        _raise_invalid(
            "AUDIO_TOO_LARGE",
            f"오디오 파일은 {max_audio_bytes} bytes 이하만 업로드할 수 있습니다.",
            413,
        )


@router.post("/file", response_model=TranscriptionResponse)
async def transcribe_file(
    file: Annotated[UploadFile, File(description="전사할 오디오 파일")],
    language: Annotated[str, Form()] = "ko",
    settings: Settings = Depends(get_settings),
    gms_client: GmsTranscriptionClient = Depends(get_gms_client),
) -> TranscriptionResponse:
    """완료된 녹음파일 하나를 GMS Whisper로 전사한다."""

    # key가 없으면 파일을 읽거나 외부 API를 호출하지 않고 즉시 설정 오류를 반환한다.
    if not settings.gms_key:
        raise TranscriptionError(
            code="GMS_NOT_CONFIGURED",
            message="GMS_KEY 환경변수가 설정되지 않았습니다.",
            status_code=503,
        )

    normalized_language = _validate_language(language)
    filename = Path(file.filename or "").name
    try:
        # 제한값보다 1바이트 더 읽어 초과 파일을 정확히 감지한다.
        # 별도 파일로 저장하지 않고 요청 메모리에서만 provider로 전달한다.
        content = await file.read(settings.max_audio_bytes + 1)
        _validate_file(file, content, settings.max_audio_bytes)
        text = await gms_client.transcribe(
            filename=filename,
            content=content,
            content_type=file.content_type or "application/octet-stream",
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
    finally:
        # 정상 처리와 오류 처리 모두에서 UploadFile의 임시 자원을 정리한다.
        await file.close()

    return TranscriptionResponse(
        text=text,
        language=normalized_language,
        model=settings.gms_model,
    )
