"""GMS 전사 계약과 provider 경계를 검증하는 테스트."""

from __future__ import annotations

import asyncio
import logging

import httpx
import pytest
from fastapi.testclient import TestClient

from app.api.transcriptions import get_gms_client, get_settings
from app.clients.gms import (
    GmsProviderError,
    GmsResponseError,
    GmsTimeoutError,
    GmsTranscriptionClient,
)
from app.config import Settings
from main import app


class RecordingClient:
    """정규화된 요청을 기록하는 가짜 provider client."""

    def __init__(self, text: str = "테스트 전사") -> None:
        self.text = text
        self.calls: list[dict[str, object]] = []

    async def transcribe(self, **kwargs: object) -> str:
        self.calls.append(kwargs)
        return self.text


@pytest.fixture(autouse=True)
def clear_dependency_overrides():
    app.dependency_overrides.clear()
    yield
    app.dependency_overrides.clear()


def make_client(
    settings: Settings,
    provider: object,
) -> TestClient:
    app.dependency_overrides[get_settings] = lambda: settings
    app.dependency_overrides[get_gms_client] = lambda: provider
    return TestClient(app)


def test_health_does_not_require_gms_key() -> None:
    with TestClient(app) as client:
        response = client.get("/health")

    assert response.status_code == 200
    assert response.json() == {"status": "ok"}


def test_transcription_upload_returns_text_and_normalizes_provider_request() -> None:
    settings = Settings(gms_key="test-key")
    provider = RecordingClient()

    with make_client(settings, provider) as client:
        response = client.post(
            "/internal/ai/v1/transcriptions/file",
            files={"file": ("sample.mp3", b"audio-bytes", "audio/mpeg")},
            data={"language": "ko"},
        )

    assert response.status_code == 200
    assert response.json() == {
        "text": "테스트 전사",
        "language": "ko",
        "model": "whisper-1",
    }
    assert provider.calls == [
        {
            "filename": "sample.mp3",
            "content": b"audio-bytes",
            "content_type": "audio/mpeg",
            "language": "ko",
        }
    ]


def test_missing_gms_key_returns_503_without_calling_provider() -> None:
    settings = Settings(gms_key=None)
    provider = RecordingClient()

    with make_client(settings, provider) as client:
        response = client.post(
            "/internal/ai/v1/transcriptions/file",
            files={"file": ("sample.mp3", b"audio-bytes", "audio/mpeg")},
        )

    assert response.status_code == 503
    assert response.json()["error"]["code"] == "GMS_NOT_CONFIGURED"
    assert provider.calls == []


@pytest.mark.parametrize(
    ("filename", "content_type", "content", "expected_status", "expected_code"),
    [
        ("sample.txt", "text/plain", b"audio", 415, "UNSUPPORTED_AUDIO_FORMAT"),
        ("sample.mp3", "audio/mpeg", b"", 400, "EMPTY_AUDIO_FILE"),
        ("sample.mp3", "audio/mpeg", b"1234", 413, "AUDIO_TOO_LARGE"),
    ],
)
def test_invalid_upload_is_rejected_before_provider_call(
    filename: str,
    content_type: str,
    content: bytes,
    expected_status: int,
    expected_code: str,
) -> None:
    settings = Settings(gms_key="test-key", max_audio_bytes=3)
    provider = RecordingClient()

    with make_client(settings, provider) as client:
        response = client.post(
            "/internal/ai/v1/transcriptions/file",
            files={"file": (filename, content, content_type)},
        )

    assert response.status_code == expected_status
    assert response.json()["error"]["code"] == expected_code
    assert provider.calls == []


@pytest.mark.parametrize(
    ("provider_error", "expected_status", "expected_code"),
    [
        (GmsProviderError(status_code=401), 502, "GMS_PROVIDER_ERROR"),
        (GmsProviderError(status_code=500), 502, "GMS_PROVIDER_ERROR"),
        (GmsTimeoutError(), 504, "GMS_TIMEOUT"),
        (GmsResponseError(), 502, "GMS_INVALID_RESPONSE"),
    ],
)
def test_provider_errors_are_safely_mapped(
    provider_error: Exception,
    expected_status: int,
    expected_code: str,
) -> None:
    class FailingClient:
        async def transcribe(self, **_kwargs: object) -> str:
            raise provider_error

    settings = Settings(gms_key="test-key")
    with make_client(settings, FailingClient()) as client:
        response = client.post(
            "/internal/ai/v1/transcriptions/file",
            files={"file": ("sample.mp3", b"audio", "audio/mpeg")},
        )

    assert response.status_code == expected_status
    assert response.json()["error"]["code"] == expected_code
    assert "test-key" not in response.text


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


def test_gms_client_logs_status_without_secret_or_audio(caplog: pytest.LogCaptureFixture) -> None:
    def handler(request: httpx.Request) -> httpx.Response:
        return httpx.Response(401, json={"error": "unauthorized"}, request=request)

    settings = Settings(gms_key="test-key")
    provider = GmsTranscriptionClient(
        settings,
        transport=httpx.MockTransport(handler),
    )
    audio_content = b"private-audio-content"

    with caplog.at_level(logging.WARNING, logger="app.clients.gms"):
        with pytest.raises(GmsProviderError) as error:
            asyncio.run(
                provider.transcribe(
                    filename="sample.m4a",
                    content=audio_content,
                    content_type="audio/x-m4a",
                    language="ko",
                )
            )

    assert error.value.status_code == 401
    assert "status_code=401" in caplog.text
    assert "test-key" not in caplog.text
    assert "private-audio-content" not in caplog.text
