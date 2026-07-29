"""MinIO -> GMS Whisper 전사 pipeline 테스트."""

from __future__ import annotations

import asyncio
import io
import logging

import httpx
import pytest
from minio.error import S3Error

from app.clients.audio_source import DownloadedAudio, MinioAudioSourceClient
from app.clients.gms import (
    GmsProviderError,
    GmsResponseError,
    GmsTimeoutError,
    GmsTranscriptionClient,
)
from app.core.config import Settings
from app.errors import TranscriptionError
from app.schemas.jobs import JobFailure, JobStatus, JobType
from app.schemas.debate_context import (
    DebateContextCreateRequest,
    TeamContextCreateRequest,
    UserContextCreateRequest,
    UtteranceContextCreateRequest,
)
from app.schemas.transcription import TranscriptionRequest, TranscriptionResponse
from app.services.jobs import job_store, process_transcription_job
from app.services.transcription import TranscriptionService, validate_audio
from app.stores.debate_context import debate_context_store


def make_payload() -> TranscriptionRequest:
    return TranscriptionRequest(
        debate_id="D-001",
        utterance_id="U001",
        speaker_id="AFF1",
        team_id="AFF",
        format="modified_karl_popper_3v3",
        stage="opening",
        role="입론자",
        sequence=1,
        audio_key="samples/sample.mp3",
        language="ko",
    )


def create_context_for_payload(payload: TranscriptionRequest) -> None:
    debate_context_store.create(
        DebateContextCreateRequest(
            debate_id=payload.debate_id,
            topic="테스트 주제",
            teams=[
                TeamContextCreateRequest(
                    team_id=payload.team_id,
                    stance=payload.team_id,
                    users=[
                        UserContextCreateRequest(
                            user_id=payload.resolved_user_id,
                            utterances=[
                                UtteranceContextCreateRequest(
                                    utterance_id=payload.utterance_id,
                                    order=payload.sequence,
                                    role=payload.role,
                                    stage=payload.stage,
                                )
                            ],
                        )
                    ],
                ),
                TeamContextCreateRequest(team_id="NEG", stance="NEG"),
            ],
        )
    )


class RecordingMinioResponse:
    """MinIO SDK response의 bounded read와 close를 흉내 내는 mock."""

    def __init__(self, content: bytes, content_type: str = "audio/mpeg") -> None:
        self._stream = io.BytesIO(content)
        self.headers = {"Content-Type": content_type}
        self.closed = False
        self.released = False

    def read(self, size: int = -1) -> bytes:
        return self._stream.read(size)

    def close(self) -> None:
        self.closed = True
        self._stream.close()

    def release_conn(self) -> None:
        self.released = True


class RecordingMinio:
    def __init__(self, response: RecordingMinioResponse) -> None:
        self.response = response
        self.calls: list[tuple[str, str]] = []

    def get_object(self, bucket: str, object_key: str) -> RecordingMinioResponse:
        self.calls.append((bucket, object_key))
        return self.response


class RecordingSource:
    """전사 서비스에 전달된 MinIO object key를 기록하는 source mock."""

    def __init__(self, audio: DownloadedAudio) -> None:
        self.audio = audio
        self.keys: list[str] = []

    async def download(self, object_key: str) -> DownloadedAudio:
        self.keys.append(object_key)
        return self.audio


class RecordingGmsClient:
    def __init__(self, text: str = "테스트 전사") -> None:
        self.text = text
        self.calls: list[dict[str, object]] = []

    async def transcribe(self, **kwargs: object) -> str:
        self.calls.append(kwargs)
        return self.text


def minio_settings(**overrides: object) -> Settings:
    values: dict[str, object] = {
        "gms_key": "test-key",
        "minio_access_key": "minio-user",
        "minio_secret_key": "minio-secret",
    }
    values.update(overrides)
    return Settings(**values)


def test_minio_source_reads_requested_object_and_releases_response() -> None:
    response = RecordingMinioResponse(b"audio-bytes")
    minio = RecordingMinio(response)
    source = MinioAudioSourceClient(minio_settings(), client=minio)  # type: ignore[arg-type]

    audio = asyncio.run(source.download("samples/sample.mp3"))

    assert minio.calls == [("stt-audio", "samples/sample.mp3")]
    assert audio.filename == "sample.mp3"
    assert audio.content == b"audio-bytes"
    assert audio.content_type == "audio/mpeg"
    assert response.closed is True
    assert response.released is True


def test_minio_source_rejects_path_traversal() -> None:
    source = MinioAudioSourceClient(minio_settings(), client=RecordingMinio(RecordingMinioResponse(b"audio")))  # type: ignore[arg-type]

    with pytest.raises(TranscriptionError) as error:
        asyncio.run(source.download("samples/../secret.wav"))

    assert error.value.code == "INVALID_AUDIO_KEY"
    assert error.value.status_code == 422


def test_minio_source_rejects_content_larger_than_limit() -> None:
    source = MinioAudioSourceClient(
        minio_settings(max_audio_bytes=3),
        client=RecordingMinio(RecordingMinioResponse(b"1234")),  # type: ignore[arg-type]
    )

    with pytest.raises(TranscriptionError) as error:
        asyncio.run(source.download("samples/sample.mp3"))

    assert error.value.code == "AUDIO_TOO_LARGE"
    assert error.value.status_code == 413


def test_minio_source_maps_missing_object_to_safe_error() -> None:
    class MissingObject:
        def get_object(self, _bucket: str, _object_key: str) -> None:
            raise S3Error(None, "NoSuchKey", "missing", "object", "request", "host")

    source = MinioAudioSourceClient(minio_settings(), client=MissingObject())  # type: ignore[arg-type]

    with pytest.raises(TranscriptionError) as error:
        asyncio.run(source.download("samples/missing.wav"))

    assert error.value.code == "AUDIO_OBJECT_NOT_FOUND"
    assert error.value.status_code == 404


def test_minio_source_maps_timeout_to_safe_error() -> None:
    class TimeoutObject:
        def get_object(self, _bucket: str, _object_key: str) -> None:
            raise TimeoutError

    source = MinioAudioSourceClient(minio_settings(), client=TimeoutObject())  # type: ignore[arg-type]

    with pytest.raises(TranscriptionError) as error:
        asyncio.run(source.download("samples/sample.wav"))

    assert error.value.code == "AUDIO_STORAGE_TIMEOUT"
    assert error.value.status_code == 504


def test_transcription_service_passes_audio_key_audio_to_gms() -> None:
    settings = minio_settings()
    source = RecordingSource(
        DownloadedAudio("sample.mp3", b"audio-bytes", "audio/mpeg")
    )
    gms = RecordingGmsClient()
    service = TranscriptionService(settings, source_client=source, gms_client=gms)  # type: ignore[arg-type]

    result = asyncio.run(service.transcribe(make_payload()))

    assert result == TranscriptionResponse(
        text="테스트 전사",
        language="ko",
        model="whisper-1",
    )
    assert source.keys == ["samples/sample.mp3"]
    assert gms.calls == [
        {
            "filename": "sample.mp3",
            "content": b"audio-bytes",
            "content_type": "audio/mpeg",
            "language": "ko",
        }
    ]


def test_missing_gms_key_does_not_read_minio_or_call_provider() -> None:
    source = RecordingSource(
        DownloadedAudio("sample.mp3", b"audio-bytes", "audio/mpeg")
    )
    gms = RecordingGmsClient()
    service = TranscriptionService(
        Settings(gms_key=None),
        source_client=source,  # type: ignore[arg-type]
        gms_client=gms,  # type: ignore[arg-type]
    )

    with pytest.raises(TranscriptionError) as error:
        asyncio.run(service.transcribe(make_payload()))

    assert error.value.code == "GMS_NOT_CONFIGURED"
    assert source.keys == []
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

    settings = minio_settings()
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
        minio_settings(),
        source_client=RecordingSource(
            DownloadedAudio("sample.mp3", b"audio", "audio/mpeg")
        ),  # type: ignore[arg-type]
        gms_client=FailingGmsClient(),  # type: ignore[arg-type]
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
        minio_settings(),
        source_client=RecordingSource(
            DownloadedAudio("sample.mp3", b"audio", "audio/mpeg")
        ),  # type: ignore[arg-type]
        gms_client=FailingGmsClient(),  # type: ignore[arg-type]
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
        minio_settings(),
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
    debate_context_store.clear()
    payload = make_payload()
    create_context_for_payload(payload)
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
    context = debate_context_store.get("D-001")
    assert context is not None
    assert (
        context.teams["AFF"].users["AFF1"].utterances["U001"].content
        == "완료된 전사"
    )


def test_background_job_failure_is_safe_and_retryable() -> None:
    job_store.clear()
    debate_context_store.clear()
    payload = make_payload()
    create_context_for_payload(payload)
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

    asyncio.run(process_transcription_job(job.job_id, FailingService()))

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
