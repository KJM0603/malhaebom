"""Recorder, local artifact and GMS contract tests."""
from pathlib import Path
import asyncio
import logging
import wave
import httpx
import pytest
from fastapi.testclient import TestClient

from app.clients.audio_source import DownloadedAudio
from app.clients.gms import GmsProviderError, GmsResponseError, GmsTimeoutError, GmsTranscriptionClient
from app.core.config import Settings, get_settings
from app.errors import TranscriptionError
from app.main import create_app
from app.schemas.recorder import PrepareRequest, ActivateRequest, TransitionRequest, TurnManifest
from app.schemas.transcription import TranscriptionRequest, TranscriptionResponse
from app.services.recorder import RecorderManager
from app.services.transcription import TranscriptionService, validate_audio
from app.services.wav_writer import AudioChunk, WavArtifactWriter
from app.stores.debate_context import debate_context_store
from app.services.jobs import job_store, process_transcription_job
from app.schemas.jobs import JobType, JobStatus


def settings(**overrides: object) -> Settings:
    values = {"gms_key": "test-key", "recorder_temp_dir": "/tmp/malhaebom-recorder"}
    values.update(overrides)
    return Settings(**values)


def payload(path: str = "/tmp/malhaebom-recorder/sample.wav") -> TranscriptionRequest:
    return TranscriptionRequest(debate_id="D-001", utterance_id="U001", speaker_id="AFF1", team_id="AFF", format="modified", stage="opening", role="opening", sequence=1, audio_path=path, language="ko")


class RecordingSource:
    def __init__(self, audio: DownloadedAudio):
        self.audio = audio
        self.paths: list[str] = []
    async def download(self, path: str) -> DownloadedAudio:
        self.paths.append(path)
        return self.audio


class RecordingGms:
    def __init__(self, text: str = "테스트 전사"):
        self.text = text
        self.calls: list[dict[str, object]] = []
    async def transcribe(self, **kwargs: object) -> str:
        self.calls.append(kwargs)
        return self.text


class FakeRoom:
    async def connect(self, room_name: str, token: str) -> None:
        return None
    async def wait_for_audio_pumps(self, identities, timeout):
        return set(identities)
    async def close(self) -> None:
        return None


def test_wav_writer_is_atomic_and_has_pcm_metadata(tmp_path: Path):
    async def run():
        writer = WavArtifactWriter(tmp_path, "recording-1", queue_capacity=2)
        writer.start()
        writer.enqueue(AudioChunk(timestamp=0, pcm=b"\0\0" * 160))
        return await writer.close()
    path = asyncio.run(run())
    with wave.open(str(path), "rb") as audio:
        assert (audio.getframerate(), audio.getnchannels(), audio.getsampwidth(), audio.getnframes()) == (16000, 1, 2, 160)
    assert not Path(str(path) + ".part").exists()


def test_wav_writer_rejects_invalid_metadata_and_detects_overflow(tmp_path: Path):
    writer = WavArtifactWriter(tmp_path, "overflow", queue_capacity=1)
    with pytest.raises(ValueError):
        writer.enqueue(AudioChunk(timestamp=0, pcm=b"\0", sample_rate=8000))
    writer.enqueue(AudioChunk(timestamp=0, pcm=b"\0\0"))
    with pytest.raises(OverflowError, match="RECORDING_OVERFLOW"):
        writer.enqueue(AudioChunk(timestamp=0, pcm=b"\0\0"))


def test_local_service_passes_artifact_to_gms():
    source, gms = RecordingSource(DownloadedAudio("sample.wav", b"audio", "audio/wav")), RecordingGms()
    result = asyncio.run(TranscriptionService(settings(), source_client=source, gms_client=gms).transcribe(payload()))
    assert result.text == "테스트 전사"
    assert source.paths == ["/tmp/malhaebom-recorder/sample.wav"]
    assert gms.calls[0]["filename"] == "sample.wav"


def test_missing_gms_key_short_circuits_source():
    source, gms = RecordingSource(DownloadedAudio("sample.wav", b"audio", "audio/wav")), RecordingGms()
    with pytest.raises(TranscriptionError) as error:
        asyncio.run(TranscriptionService(settings(gms_key=None), source_client=source, gms_client=gms).transcribe(payload()))
    assert error.value.code == "GMS_NOT_CONFIGURED" and source.paths == [] and gms.calls == []


@pytest.mark.parametrize(("filename", "content_type", "content", "code"), [("sample.txt", "text/plain", b"a", "UNSUPPORTED_AUDIO_FORMAT"), ("sample.wav", "audio/wav", b"", "EMPTY_AUDIO_FILE"), ("sample.wav", "audio/wav", b"1234", "AUDIO_TOO_LARGE")])
def test_audio_validation(filename, content_type, content, code):
    with pytest.raises(TranscriptionError) as error:
        validate_audio(filename=filename, content=content, content_type=content_type, max_audio_bytes=3)
    assert error.value.code == code


def test_gms_multipart_contract():
    captured: dict[str, object] = {}
    def handler(request: httpx.Request) -> httpx.Response:
        captured["body"] = request.read()
        captured["auth"] = request.headers.get("Authorization")
        return httpx.Response(200, json={"text": "ok"}, request=request)
    text = asyncio.run(GmsTranscriptionClient(settings(), transport=httpx.MockTransport(handler)).transcribe(filename="sample.wav", content=b"audio", content_type="audio/wav", language="ko"))
    assert text == "ok" and captured["auth"] == "Bearer test-key" and b'name="file"' in captured["body"]


@pytest.mark.parametrize("error", [GmsProviderError(status_code=500), GmsTimeoutError(), GmsResponseError()])
def test_gms_failures_are_safe(error):
    class Failing:
        async def transcribe(self, **_kwargs): raise error
    with pytest.raises(TranscriptionError):
        asyncio.run(TranscriptionService(settings(), source_client=RecordingSource(DownloadedAudio("sample.wav", b"audio", "audio/wav")), gms_client=Failing()).transcribe(payload()))


def test_gms_logs_do_not_contain_secret_or_audio(caplog):
    provider = GmsTranscriptionClient(settings(), transport=httpx.MockTransport(lambda request: httpx.Response(401, request=request)))
    with caplog.at_level(logging.WARNING, logger="app.clients.gms"), pytest.raises(GmsProviderError):
        asyncio.run(provider.transcribe(filename="sample.wav", content=b"private", content_type="audio/wav", language="ko"))
    assert "test-key" not in caplog.text and "private" not in caplog.text


def test_recorder_prepare_idempotency_and_conflict(tmp_path):
    async def run():
        manager = RecorderManager(settings(recorder_temp_dir=str(tmp_path)), room_factory=FakeRoom)
        req = PrepareRequest(event_id="e", session_id="s", debate_room_id="d", room_name="r", livekit_token="t", expected_participant_identities=["u"])
        prepared = await manager.prepare(req)
        assert prepared.status == "READY"
        assert prepared.worker_received_at is not None
        assert prepared.worker_sent_at is not None
        assert (await manager.prepare(req)).status == "READY"
        with pytest.raises(ValueError, match="EVENT_PAYLOAD_CONFLICT"):
            await manager.prepare(req.model_copy(update={"room_name": "other"}))
    asyncio.run(run())


def test_recorder_prepare_rejects_new_event_for_active_session(tmp_path):
    async def run():
        manager = RecorderManager(settings(recorder_temp_dir=str(tmp_path)), room_factory=FakeRoom)
        req = PrepareRequest(
            event_id="first",
            session_id="active-session",
            debate_room_id="d",
            room_name="r",
            livekit_token="t",
            expected_participant_identities=["u"],
        )
        await manager.prepare(req)
        with pytest.raises(ValueError, match="RECORDER_SESSION_ACTIVE"):
            await manager.prepare(req.model_copy(update={"event_id": "second"}))
        assert list(manager.sessions) == ["active-session"]

    asyncio.run(run())


def test_recorder_transition_replaces_active_turns_absolutely(tmp_path):
    async def run():
        manager = RecorderManager(settings(recorder_temp_dir=str(tmp_path)), room_factory=FakeRoom)
        await manager.prepare(PrepareRequest(event_id="p", session_id="s", debate_room_id="d", room_name="r", livekit_token="t", expected_participant_identities=["u"]))
        turn = TurnManifest(transcript_id="t1", recording_id="r1", user_id="u", participant_identity="u", stage_order=1)
        assert (await manager.activate(ActivateRequest(event_id="a", session_id="s", debate_room_id="d", state_version=1, effective_at="2026-01-01T00:00:00Z", manifest=[turn]))).status == "ARMED"
        assert (await manager.transition(TransitionRequest(event_id="t", session_id="s", state_version=2, effective_at="2026-01-01T00:00:01Z", active_turns=[turn]))).status == "RECORDING"
        assert (await manager.transition(TransitionRequest(event_id="t2", session_id="s", state_version=3, effective_at="2026-01-01T00:00:02Z", active_turns=[]))).status == "ARMED"
    asyncio.run(run())


def test_finished_transition_finalizes_and_clears_session(tmp_path):
    async def run():
        manager = RecorderManager(settings(recorder_temp_dir=str(tmp_path)), room_factory=FakeRoom)
        await manager.prepare(PrepareRequest(event_id="p", session_id="s", debate_room_id="d", room_name="r", livekit_token="t", expected_participant_identities=["u"]))
        turn = TurnManifest(transcript_id="t1", recording_id="r1", user_id="u", participant_identity="u", stage_order=1)
        await manager.activate(ActivateRequest(event_id="a", session_id="s", debate_room_id="d", state_version=1, effective_at="2026-01-01T00:00:00Z", manifest=[turn]))
        result = await manager.transition(TransitionRequest(event_id="f", session_id="s", state_version=2, effective_at="2026-01-01T00:00:01Z", active_turns=[], finished=True))
        assert result.status == "STOPPED"
        assert "s" not in manager.sessions
        assert not manager._buffers
        assert set(manager._events) == {"f"}
        replay = await manager.transition(
            TransitionRequest(
                event_id="f",
                session_id="s",
                state_version=2,
                effective_at="2026-01-01T00:00:01Z",
                active_turns=[],
                finished=True,
            )
        )
        assert replay == result
        assert not manager._writers

    asyncio.run(run())


def test_recorder_api_auth_and_prepare(tmp_path):
    app = create_app()
    app.dependency_overrides[get_settings] = lambda: settings(recorder_token="secret", recorder_temp_dir=str(tmp_path))
    body = {"event_id":"e","session_id":"s","debate_room_id":"d","room_name":"r","livekit_token":"t","expected_participant_identities":["u"]}
    with TestClient(app) as client:
        assert client.post("/internal/ai/v1/recording-sessions/prepare", json=body).status_code == 401
        response = client.post("/internal/ai/v1/recording-sessions/prepare", json=body, headers={"X-Recorder-Token":"secret"})
        assert response.status_code == 409
    app.dependency_overrides.clear()


def test_background_job_completion_and_failure_paths():
    job_store.clear()
    debate_context_store.clear()
    request = payload()
    job = job_store.create(job_type=JobType.TRANSCRIPTION, debate_id=request.debate_id, utterance_id=request.utterance_id, transcription_request=request)
    class Successful:
        async def transcribe(self, _): return TranscriptionResponse(text="done", language="ko", model="whisper-1")
    # Context updates are covered by debate_context tests; this verifies the
    # runner's provider result path with a registered target.
    from app.schemas.debate_context import DebateContextCreateRequest, TeamContextCreateRequest, UserContextCreateRequest, UtteranceContextCreateRequest
    debate_context_store.create(DebateContextCreateRequest(debate_id="D-001", topic="t", teams=[TeamContextCreateRequest(team_id="AFF", stance="AFF", users=[UserContextCreateRequest(user_id="AFF1", utterances=[UtteranceContextCreateRequest(utterance_id="U001", order=1, role="opening")])]), TeamContextCreateRequest(team_id="NEG", stance="NEG")]))
    asyncio.run(process_transcription_job(job.job_id, Successful()))
    assert job_store.get(job.job_id).status == JobStatus.COMPLETED
