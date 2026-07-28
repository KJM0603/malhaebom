"""GMS Whisper 내부 서비스와 background job 처리를 검증한다."""

from __future__ import annotations

import asyncio
import logging

import httpx
import pytest

from app.clients.audio_source import AudioSourceClient, DownloadedAudio
from app.clients.gms import (
    GmsProviderError,
    GmsResponseError,
    GmsTimeoutError,
    GmsTranscriptionClient,
)
from app.core.config import Settings
from app.errors import TranscriptionError
from app.schemas.jobs import JobFailure, JobStatus, JobType
from app.schemas.transcription import TranscriptionRequest, TranscriptionResponse
from app.services.jobs import job_store, process_transcription_job
from app.services.transcription import TranscriptionService, validate_audio


def make_payload() -> TranscriptionRequest:
    """외부 데이터 없이 사용할 합성 전사 요청을 만든다."""

    return TranscriptionRequest(
        debate_id="D-001",
        utterance_id="U001",
        speaker_id="AFF1",
        team_id="AFF",
        format="modified_karl_popper_3v3",
        stage="opening",
        role="입론자",
        sequence=1,
        audio_url="https://example.com/audio/sample.mp3",
        language="ko",
    )


class RecordingSource:
    """전사 서비스에 전달된 URL을 기록하는 오디오 source mock."""

    def __init__(self, audio: DownloadedAudio) -> None:
        self.audio = audio
        self.urls: list[str] = []

    async def download(self, source_url: str) -> DownloadedAudio:
        self.urls.append(source_url)
        return self.audio


class RecordingGmsClient:
    """GMS 호출 인자를 기록하는 provider mock."""

    def __init__(self, text: str = "테스트 전사") -> None:
        self.text = text
        self.calls: list[dict[str, object]] = []

    async def transcribe(self, **kwargs: object) -> str:
        self.calls.append(kwargs)
        return self.text


def test_audio_source_downloads_stream_without_exposing_url() -> None:
    def handler(request: httpx.Request) -> httpx.Response:
        return httpx.Response(
            200,
            headers={"content-type": "audio/mpeg"},
            content=b"audio-bytes",
            request=request,
        )

    source = AudioSourceClient(
        Settings(gms_key="test-key"),
        transport=httpx.MockTransport(handler),
    )

    audio = asyncio.run(source.download("https://example.com/sample.mp3?signature=secret"))

    assert audio.filename == "sample.mp3"
    assert audio.content == b"audio-bytes"
    assert audio.content_type == "audio/mpeg"


def test_audio_source_rejects_content_larger_than_limit() -> None:
    def handler(request: httpx.Request) -> httpx.Response:
        return httpx.Response(200, content=b"1234", request=request)

    source = AudioSourceClient(
        Settings(gms_key="test-key", max_audio_bytes=3),
        transport=httpx.MockTransport(handler),
    )

    with pytest.raises(TranscriptionError) as error:
        asyncio.run(source.download("https://example.com/sample.mp3"))

    assert error.value.code == "AUDIO_TOO_LARGE"
    assert error.value.status_code == 413


def test_transcription_service_passes_downloaded_audio_to_gms() -> None:
    settings = Settings(gms_key="test-key")
    source = RecordingSource(
        DownloadedAudio("sample.mp3", b"audio-bytes", "audio/mpeg")
    )
    gms = RecordingGmsClient()
    service = TranscriptionService(settings, source_client=source, gms_client=gms)

    result = asyncio.run(service.transcribe(make_payload()))

    assert result == TranscriptionResponse(
        text="테스트 전사",
        language="ko",
        model="whisper-1",
    )
    assert source.urls == ["https://example.com/audio/sample.mp3"]
    assert gms.calls == [
        {
            "filename": "sample.mp3",
            "content": b"audio-bytes",
            "content_type": "audio/mpeg",
            "language": "ko",
        }
    ]


def test_missing_gms_key_does_not_download_or_call_provider() -> None:
    source = RecordingSource(
        DownloadedAudio("sample.mp3", b"audio-bytes", "audio/mpeg")
    )
    gms = RecordingGmsClient()
    service = TranscriptionService(
        Settings(gms_key=None),
        source_client=source,
        gms_client=gms,
    )

    with pytest.raises(TranscriptionError) as error:
        asyncio.run(service.transcribe(make_payload()))

    assert error.value.code == "GMS_NOT_CONFIGURED"
    assert source.urls == []
    assert gms.calls == []


@pytest.mark.parametrize(
    ("filename", "content_type", "content", "expected_code"),
    [
        ("sample.txt", "text/plain", b"audio", "UNSUPPORTED_AUDIO_FORMAT"),
        ("sample.mp3", "audio/mpeg", b"", "EMPTY_AUDIO_FILE"),
        ("sample.mp3", "audio/mpeg", b"1234", "AUDIO_TOO_LARGE"),
    ],
)
def test_audio_validation_rejects_invalid_input(
    filename: str,
    content_type: str,
    content: bytes,
    expected_code: str,
) -> None:
    with pytest.raises(TranscriptionError) as error:
        validate_audio(
            filename=filename,
            content=content,
            content_type=content_type,
            max_audio_bytes=3,
        )

    assert error.value.code == expected_code


def test_gms_client_sends_expected_multipart_request() -> None:
    captured: dict[str, object] = {}

    def handler(request: httpx.Request) -> httpx.Response:
        captured["url"] = str(request.url)
        captured["authorization"] = request.headers.get("Authorization")
        captured["body"] = request.read()
        return httpx.Response(200, json={"text": "GMS 결과"}, request=request)

    settings = Settings(gms_key="test-key")
    provider = GmsTranscriptionClient(
        settings,
        transport=httpx.MockTransport(handler),
    )
    text = asyncio.run(
        provider.transcribe(
            filename="sample.mp3",
            content=b"audio",
            content_type="audio/mpeg",
            language="ko",
        )
    )

    body = captured["body"]
    assert text == "GMS 결과"
    assert captured["url"] == settings.gms_transcription_url
    assert captured["authorization"] == "Bearer test-key"
    assert isinstance(body, bytes)
    assert b'name="model"' in body
    assert b"whisper-1" in body
    assert b'name="language"' in body
    assert b"ko" in body
    assert b'name="response_format"' in body
    assert b'name="file"' in body


@pytest.mark.parametrize(
    "provider_error",
    [GmsProviderError(status_code=401), GmsProviderError(status_code=500)],
)
def test_gms_provider_errors_are_converted_to_safe_transcription_errors(
    provider_error: Exception,
) -> None:
    class FailingGmsClient:
        async def transcribe(self, **_kwargs: object) -> str:
            raise provider_error

    service = TranscriptionService(
        Settings(gms_key="test-key"),
        source_client=RecordingSource(
            DownloadedAudio("sample.mp3", b"audio", "audio/mpeg")
        ),
        gms_client=FailingGmsClient(),
    )

    with pytest.raises(TranscriptionError) as error:
        asyncio.run(service.transcribe(make_payload()))

    assert error.value.code == "GMS_PROVIDER_ERROR"
    assert error.value.status_code == 502
    assert "test-key" not in str(error.value)


@pytest.mark.parametrize(
    ("provider_error", "expected_code", "expected_status"),
    [
        (GmsTimeoutError(), "GMS_TIMEOUT", 504),
        (GmsResponseError(), "GMS_INVALID_RESPONSE", 502),
    ],
)
def test_gms_timeout_and_response_errors_are_mapped(
    provider_error: Exception,
    expected_code: str,
    expected_status: int,
) -> None:
    class FailingGmsClient:
        async def transcribe(self, **_kwargs: object) -> str:
            raise provider_error

    service = TranscriptionService(
        Settings(gms_key="test-key"),
        source_client=RecordingSource(
            DownloadedAudio("sample.mp3", b"audio", "audio/mpeg")
        ),
        gms_client=FailingGmsClient(),
    )

    with pytest.raises(TranscriptionError) as error:
        asyncio.run(service.transcribe(make_payload()))

    assert error.value.code == expected_code
    assert error.value.status_code == expected_status


def test_gms_client_logs_status_without_secret_or_audio(
    caplog: pytest.LogCaptureFixture,
) -> None:
    def handler(request: httpx.Request) -> httpx.Response:
        return httpx.Response(401, json={"error": "unauthorized"}, request=request)

    provider = GmsTranscriptionClient(
        Settings(gms_key="test-key"),
        transport=httpx.MockTransport(handler),
    )
    audio_content = b"private-audio-content"

    with caplog.at_level(logging.WARNING, logger="app.clients.gms"):
        with pytest.raises(GmsProviderError):
            asyncio.run(
                provider.transcribe(
                    filename="sample.m4a",
                    content=audio_content,
                    content_type="audio/x-m4a",
                    language="ko",
                )
            )

    assert "status_code=401" in caplog.text
    assert "test-key" not in caplog.text
    assert "private-audio-content" not in caplog.text


def test_background_job_completes_with_transcription_result() -> None:
    job_store.clear()
    payload = make_payload()
    job = job_store.create(
        job_type=JobType.TRANSCRIPTION,
        debate_id=payload.debate_id,
        utterance_id=payload.utterance_id,
        transcription_request=payload,
    )

    class SuccessfulService:
        async def transcribe(self, _payload: TranscriptionRequest) -> TranscriptionResponse:
            return TranscriptionResponse(
                text="완료된 전사",
                language="ko",
                model="whisper-1",
            )

    asyncio.run(process_transcription_job(job.job_id, SuccessfulService()))

    record = job_store.get(job.job_id)
    assert record is not None
    assert record.status == JobStatus.COMPLETED
    assert record.progress == 100
    assert record.result == {
        "text": "완료된 전사",
        "language": "ko",
        "model": "whisper-1",
    }


def test_background_job_failure_is_safe_and_retryable() -> None:
    job_store.clear()
    payload = make_payload()
    job = job_store.create(
        job_type=JobType.TRANSCRIPTION,
        debate_id=payload.debate_id,
        utterance_id=payload.utterance_id,
        transcription_request=payload,
    )

    class FailingService:
        async def transcribe(self, _payload: TranscriptionRequest) -> TranscriptionResponse:
            raise TranscriptionError(
                code="GMS_TIMEOUT",
                message="GMS 전사 요청 시간이 초과되었습니다.",
                status_code=504,
            )

    service = FailingService()
    asyncio.run(process_transcription_job(job.job_id, service))

    failed = job_store.get(job.job_id)
    assert failed is not None
    assert failed.status == JobStatus.FAILED
    assert failed.failure is not None
    assert failed.failure.code == "GMS_TIMEOUT"
    assert failed.result is None

    retried = job_store.retry(job.job_id)
    assert retried is not None
    assert retried.status == JobStatus.PENDING
    assert retried.retry_count == 1
