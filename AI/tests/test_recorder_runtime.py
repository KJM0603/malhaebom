import asyncio
import inspect
import sys
import time
import types
import wave
from collections import deque
from datetime import datetime, timezone
from pathlib import Path

import httpx
import pytest

from app.core.config import Settings
from app.schemas.recorder import (
    ActivateRequest,
    CancelRequest,
    ControlRequest,
    RecorderResponse,
    RecorderStatus,
    TransitionRequest,
    TurnManifest,
)
from app.services.recorder import RecorderManager, RecorderSession
from app.services.wav_writer import AudioChunk
from app.clients.backend import (
    BackendCallbackClient,
    BackendCallbackError,
    BackendCallbackOutcome,
)
from app.services.recorder import LiveKitRoomAdapter
from app.services.recording_jobs import RecordingJobCoordinator
from app.stores.debate_context import DebateContextStore, TranscriptionStatus


def recorder_turn(*, team: str = "pro", role: str = "speaker", **values):
    return TurnManifest(team=team, role=role, **values)


def test_recorder_response_serializes_backend_camel_case_contract():
    payload = RecorderResponse(
        eventId="event",
        status=RecorderStatus.ARMED,
        stateVersion=2,
        manifestHash="hash",
        expectedCount=2,
        subscribedPumpCount=2,
    ).model_dump(by_alias=True)

    assert payload == {
        "eventId": "event",
        "status": RecorderStatus.ARMED,
        "stateVersion": 2,
        "manifestHash": "hash",
        "expectedCount": 2,
        "subscribedPumpCount": 2,
        "workerReceivedAt": None,
        "workerSentAt": None,
    }


def test_manifest_hash_matches_backend_contract():
    turn = recorder_turn(
        transcriptId="3",
        recordingId="session:3:1",
        userId="1",
        participantIdentity="user-1",
        stageOrder=1,
        role="찬성 입론",
    )

    assert RecorderManager._manifest_hash([turn]) == (
        "084a9cdc52d4eb5c323f683c505f74237c6945594291da36715c7ecf0168174e"
    )


def test_open_writer_is_idempotent(tmp_path: Path):
    async def run():
        manager = RecorderManager(Settings(recorder_temp_dir=str(tmp_path)))
        first = manager.open_writer("same")
        second = manager.open_writer("same")
        assert first is second
        await manager.close()
    asyncio.run(run())


def test_global_pause_drops_audio_until_resume(tmp_path: Path):
    async def run():
        manager = RecorderManager(Settings(recorder_temp_dir=str(tmp_path)))
        turn = recorder_turn(
            transcriptId="t",
            recordingId="r",
            userId="u",
            participantIdentity="u",
            stageOrder=1,
        )
        manager.sessions["s"] = RecorderSession(
            session_id="s",
            expected={"u"},
            status=RecorderStatus.RECORDING,
            state_version=1,
            active={"u": turn},
            manifest={"r": turn},
        )
        manager.open_writer("r")

        await manager.pause(
            ControlRequest(
                eventId="pause",
                sessionId="s",
                debateRoomId="d",
                stateVersion=2,
                effectiveAt=datetime.now(timezone.utc),
            )
        )
        await manager._on_audio("s", "u", AudioChunk(time.time(), b"\x01\x00"))
        assert manager._writers["r"].queue.qsize() == 0

        transition = await manager.transition(
            TransitionRequest(
                eventId="transition-while-paused",
                sessionId="s",
                stateVersion=3,
                effectiveAt=datetime.now(timezone.utc),
                activeTurns=[turn],
            )
        )
        assert transition.status == RecorderStatus.PAUSED
        assert manager.sessions["s"].paused is True
        assert manager.sessions["s"].active["u"] == turn

        await manager.resume(
            ControlRequest(
                eventId="resume",
                sessionId="s",
                debateRoomId="d",
                stateVersion=4,
                effectiveAt=datetime.now(timezone.utc),
            )
        )
        await manager._on_audio("s", "u", AudioChunk(time.time() - 1, b"\x02\x00"))
        assert manager._writers["r"].queue.qsize() == 1
        assert manager.sessions["s"].active["u"].recording_id == "r"

        await manager.cancel(
            "s",
            CancelRequest(eventId="cancel", debateRoomId="d", reason="test"),
        )
        await manager.close()

    asyncio.run(run())


def test_missing_callback_configuration_fails_closed():
    async def run():
        try:
            await BackendCallbackClient(Settings(backend_base_url="", recorder_ai_to_be_token="")).send("1", {})
        except BackendCallbackError as exc:
            assert str(exc) == "BACKEND_CALLBACK_NOT_CONFIGURED"
        else:
            raise AssertionError("unconfigured callback must fail closed")
    asyncio.run(run())


def test_boundary_buffer_splits_same_identity_recordings(tmp_path: Path):
    async def run():
        manager = RecorderManager(Settings(recorder_temp_dir=str(tmp_path), recorder_boundary_buffer_ms=1000))
        now = time.time()
        manager._buffers[("s", "u")] = deque([
            AudioChunk(timestamp=now - 0.1, pcm=b"\x01\x00" * 4),
            AudioChunk(timestamp=now + 0.1, pcm=b"\x02\x00" * 4),
        ])
        old = type("Turn", (), {"recording_id": "old"})()
        new = type("Turn", (), {"recording_id": "new"})()
        manager.open_writer("old")
        manager.open_writer("new")
        session = type("Session", (), {"session_id": "s", "degraded": False, "status": None})()
        manager._split_buffer("u", old, new, now, session)
        assert manager._writers["old"].queue.qsize() == 1
        assert manager._writers["new"].queue.qsize() == 1
        await manager.close()
    asyncio.run(run())


def test_boundary_split_does_not_use_worker_wall_clock_as_clock_skew(tmp_path: Path):
    async def run():
        manager = RecorderManager(Settings(recorder_temp_dir=str(tmp_path), recorder_max_clock_skew_ms=1))
        manager._buffers[("s", "u")] = deque([AudioChunk(timestamp=time.time(), pcm=b"\0\0")])
        old = type("Turn", (), {"recording_id": "old"})()
        session = type("Session", (), {"session_id": "s", "degraded": False, "status": None})()
        manager.open_writer("old")
        manager._split_buffer("u", old, None, time.time() - 2, session)
        assert session.degraded is False
        await manager.close()

    asyncio.run(run())


def test_audio_callback_does_not_recreate_writer_during_finalize(tmp_path: Path):
    async def run():
        manager = RecorderManager(
            Settings(recorder_temp_dir=str(tmp_path), recorder_boundary_buffer_ms=0)
        )
        turn = recorder_turn(
            transcriptId="t1",
            recordingId="r1",
            userId="u",
            participantIdentity="u",
            stageOrder=1,
        )
        manager.sessions["s"] = RecorderSession(
            session_id="s",
            expected={"u"},
            status=RecorderStatus.RECORDING,
            state_version=1,
            active={"u": turn},
            manifest={"r1": turn},
        )
        manager.open_writer("r1")
        started = asyncio.Event()
        release = asyncio.Event()

        async def delayed_finalize(finalizing: TurnManifest) -> None:
            manager._writers.pop(finalizing.recording_id, None)
            started.set()
            await release.wait()

        manager._finalize = delayed_finalize
        transition = asyncio.create_task(
            manager.transition(
                TransitionRequest(
                    eventId="close-turn",
                    sessionId="s",
                    stateVersion=2,
                    effectiveAt=datetime.now(timezone.utc),
                    activeTurns=[],
                )
            )
        )
        await started.wait()
        await manager._on_audio(
            "s", "u", AudioChunk(timestamp=time.time() - 1, pcm=b"\x00\x00")
        )
        assert "r1" not in manager._writers
        release.set()
        await transition
        await manager.close()

    asyncio.run(run())


def test_audio_callback_does_not_recreate_writer_during_finished_finalize(
    tmp_path: Path,
):
    async def run():
        manager = RecorderManager(
            Settings(recorder_temp_dir=str(tmp_path), recorder_boundary_buffer_ms=0)
        )
        turn = recorder_turn(
            transcriptId="t1",
            recordingId="r1",
            userId="u",
            participantIdentity="u",
            stageOrder=1,
        )
        manager.sessions["s"] = RecorderSession(
            session_id="s",
            expected={"u"},
            status=RecorderStatus.RECORDING,
            state_version=1,
            active={"u": turn},
            manifest={"r1": turn},
        )
        manager.open_writer("r1")
        started = asyncio.Event()
        release = asyncio.Event()

        async def delayed_finalize(finalizing: TurnManifest) -> None:
            manager._writers.pop(finalizing.recording_id, None)
            started.set()
            await release.wait()

        manager._finalize = delayed_finalize
        transition = asyncio.create_task(
            manager.transition(
                TransitionRequest(
                    eventId="finish-turn",
                    sessionId="s",
                    stateVersion=2,
                    effectiveAt=datetime.now(timezone.utc),
                    activeTurns=[],
                    finished=True,
                )
            )
        )
        await started.wait()
        await manager._on_audio(
            "s", "u", AudioChunk(timestamp=time.time() - 1, pcm=b"\x00\x00")
        )
        assert "r1" not in manager._writers
        release.set()
        await transition
        await manager.close()

    asyncio.run(run())


def test_audio_during_finalize_is_routed_to_replacement_turn(tmp_path: Path):
    async def run():
        manager = RecorderManager(
            Settings(recorder_temp_dir=str(tmp_path), recorder_boundary_buffer_ms=0)
        )
        old = recorder_turn(
            transcriptId="t1",
            recordingId="r1",
            userId="u",
            participantIdentity="u",
            stageOrder=1,
        )
        new = recorder_turn(
            transcriptId="t2",
            recordingId="r2",
            userId="u",
            participantIdentity="u",
            stageOrder=2,
        )
        manager.sessions["s"] = RecorderSession(
            session_id="s",
            expected={"u"},
            status=RecorderStatus.RECORDING,
            state_version=1,
            active={"u": old},
            manifest={"r1": old, "r2": new},
        )
        old_writer = manager.open_writer("r1")
        started = asyncio.Event()
        release = asyncio.Event()

        async def delayed_finalize(finalizing: TurnManifest) -> None:
            manager._writers.pop(finalizing.recording_id, None)
            started.set()
            await release.wait()

        manager._finalize = delayed_finalize
        transition = asyncio.create_task(
            manager.transition(
                TransitionRequest(
                    eventId="replace-turn",
                    sessionId="s",
                    stateVersion=2,
                    effectiveAt=datetime.now(timezone.utc),
                    activeTurns=[new],
                )
            )
        )
        await started.wait()
        await manager._on_audio(
            "s", "u", AudioChunk(timestamp=time.time() - 1, pcm=b"\x00\x00")
        )

        assert "r1" not in manager._writers
        assert manager.sessions["s"].active["u"] == new
        assert manager._writers["r2"].queue.qsize() == 1

        release.set()
        await transition
        await old_writer.close()
        await manager.cancel(
            "s",
            CancelRequest(
                eventId="cancel-replacement",
                debateRoomId="d",
                reason="test",
            ),
        )
        await manager.close()

    asyncio.run(run())


def test_terminal_callback_conflict_is_disposal_ack():
    async def run():
        transport = httpx.MockTransport(
            lambda request: httpx.Response(
                409,
                json={
                    "success": False,
                    "error": {"code": "RECORDING_TERMINAL_IMMUTABLE"},
                },
                request=request,
            )
        )
        client = BackendCallbackClient(
            Settings(backend_base_url="http://backend", recorder_ai_to_be_token="token"),
            transport=transport,
        )
        outcome = await client.send(
            "t1", {"status": "COMPLETED"}, terminal=True
        )
        assert outcome == BackendCallbackOutcome.TERMINAL_IMMUTABLE

    asyncio.run(run())


def test_generic_terminal_conflict_retains_artifact_contract():
    async def run():
        transport = httpx.MockTransport(
            lambda request: httpx.Response(
                409,
                json={
                    "success": False,
                    "error": {"code": "EVENT_PAYLOAD_CONFLICT"},
                },
                request=request,
            )
        )
        client = BackendCallbackClient(
            Settings(
                backend_base_url="http://backend",
                recorder_ai_to_be_token="token",
            ),
            transport=transport,
        )
        with pytest.raises(
            BackendCallbackError, match="BACKEND_CALLBACK_REJECTED:409"
        ):
            await client.send(
                "t1", {"status": "COMPLETED"}, terminal=True
            )

    asyncio.run(run())


def test_non_terminal_callback_conflict_is_not_an_ack():
    async def run():
        transport = httpx.MockTransport(
            lambda request: httpx.Response(409, request=request)
        )
        client = BackendCallbackClient(
            Settings(
                backend_base_url="http://backend",
                recorder_ai_to_be_token="token",
            ),
            transport=transport,
        )
        with pytest.raises(
            BackendCallbackError, match="BACKEND_CALLBACK_REJECTED:409"
        ):
            await client.send(
                "t1", {"status": "TRANSCRIBING"}, terminal=False
            )

    asyncio.run(run())


def test_livekit_adapter_registers_sync_handlers_and_subscribes_sync(monkeypatch):
    class Publication:
        kind = 1
        source = 2
        subscribed = False

        def __init__(self):
            self.called = False

        def set_subscribed(self, value):
            self.called = value

    publication = Publication()

    class Participant:
        track_publications = {"track": publication}

    class Room:
        def __init__(self):
            self.remote_participants = {"user": Participant()}
            self.callbacks = {}

        def on(self, name, callback):
            assert not inspect.iscoroutinefunction(callback)
            self.callbacks[name] = callback

        async def connect(self, url, token, options):
            assert url == "ws://livekit:7880"
            assert token == "token"
            assert options.auto_subscribe is False

        async def disconnect(self):
            return None

    class RoomOptions:
        def __init__(self, auto_subscribe):
            self.auto_subscribe = auto_subscribe

    rtc = types.SimpleNamespace(
        Room=Room,
        RoomOptions=RoomOptions,
        TrackKind=types.SimpleNamespace(KIND_AUDIO=1),
        TrackSource=types.SimpleNamespace(SOURCE_MICROPHONE=2),
    )
    monkeypatch.setitem(sys.modules, "livekit", types.SimpleNamespace(rtc=rtc))

    async def run():
        adapter = LiveKitRoomAdapter(url="ws://livekit:7880")
        await adapter.connect("ignored-room", "token")
        assert publication.called is True
        await adapter.close()

    asyncio.run(run())


def test_transition_requires_armed_session(tmp_path: Path):
    async def run():
        manager = RecorderManager(Settings(recorder_temp_dir=str(tmp_path)))
        manager.sessions["s"] = RecorderSession(
            session_id="s", expected={"u"}, status=RecorderStatus.READY
        )
        with pytest.raises(ValueError, match="RECORDER_SESSION_NOT_ARMED"):
            await manager.transition(
                TransitionRequest(
                    eventId="transition",
                    sessionId="s",
                    stateVersion=1,
                    effectiveAt=datetime.now(timezone.utc),
                    activeTurns=[],
                )
            )
        await manager.close()

    asyncio.run(run())


def test_activate_requires_manifest_for_every_expected_identity(tmp_path: Path):
    async def run():
        manager = RecorderManager(Settings(recorder_temp_dir=str(tmp_path)))
        manager.sessions["s"] = RecorderSession(
            session_id="s",
            expected={"user-1", "user-2"},
            status=RecorderStatus.READY,
        )
        turn = recorder_turn(
            transcriptId="t1",
            recordingId="r1",
            userId="1",
            participantIdentity="user-1",
            stageOrder=1,
        )
        with pytest.raises(
            ValueError, match="RECORDER_MANIFEST_IDENTITY_MISMATCH"
        ):
            await manager.activate(
                ActivateRequest(
                    eventId="activate",
                    sessionId="s",
                    debateRoomId="d",
                    topic="topic",
                    format="format",
                    armedStateVersion=1,
                    turns=[turn],
                )
            )
        await manager.close()

    asyncio.run(run())


def test_inactive_tail_is_applied_at_effective_boundary(tmp_path: Path):
    async def run():
        manager = RecorderManager(
            Settings(
                recorder_temp_dir=str(tmp_path),
                recorder_boundary_buffer_ms=1000,
                recorder_max_clock_skew_ms=1000,
            )
        )
        turn = recorder_turn(
            transcriptId="t",
            recordingId="r",
            userId="u",
            participantIdentity="u",
            stageOrder=1,
        )
        manager.sessions["s"] = RecorderSession(
            session_id="s",
            expected={"u"},
            status=RecorderStatus.ARMED,
            state_version=1,
            manifest={"r": turn},
        )
        boundary = time.time()
        await manager._on_audio(
            "s",
            "u",
            AudioChunk(timestamp=boundary + 0.01, pcm=b"\x01\x00"),
        )
        await manager.transition(
            TransitionRequest(
                eventId="transition",
                sessionId="s",
                stateVersion=2,
                effectiveAt=datetime.fromtimestamp(boundary, timezone.utc),
                activeTurns=[turn],
            )
        )
        assert manager._writers["r"].queue.qsize() == 1
        await manager.cancel(
            "s",
            CancelRequest(eventId="cancel", debateRoomId="d", reason="test"),
        )
        await manager.close()

    asyncio.run(run())


def test_cancel_is_idempotent_and_detects_payload_conflict(tmp_path: Path):
    class Room:
        def __init__(self):
            self.close_count = 0

        async def close(self):
            self.close_count += 1

    async def run():
        manager = RecorderManager(Settings(recorder_temp_dir=str(tmp_path)))
        room = Room()
        manager.sessions["s"] = RecorderSession(
            session_id="s",
            expected=set(),
            status=RecorderStatus.ARMED,
            state_version=1,
            room=room,
        )
        request = CancelRequest(
            eventId="cancel", debateRoomId="d", reason="test"
        )
        first = await manager.cancel("s", request)
        replay = await manager.cancel("s", request)
        assert first == replay
        assert first.status == RecorderStatus.STOPPED
        assert room.close_count == 1
        with pytest.raises(ValueError, match="EVENT_PAYLOAD_CONFLICT"):
            await manager.cancel(
                "s", request.model_copy(update={"reason": "different"})
            )
        manager.sessions["other"] = RecorderSession(
            session_id="other",
            expected=set(),
            status=RecorderStatus.ARMED,
        )
        with pytest.raises(ValueError, match="EVENT_SESSION_CONFLICT"):
            await manager.cancel("other", request)
        await manager.close()

    asyncio.run(run())


def test_active_track_loss_keeps_turn_for_reconnect(tmp_path: Path):
    class Jobs:
        def __init__(self):
            self.failures = []

        async def fail(self, **kwargs):
            self.failures.append(kwargs)

        async def close(self):
            return None

    async def run():
        jobs = Jobs()
        manager = RecorderManager(
            Settings(recorder_temp_dir=str(tmp_path)), recording_jobs=jobs
        )
        turn = recorder_turn(
            transcriptId="t",
            recordingId="r",
            userId="u",
            participantIdentity="u",
            stageOrder=1,
        )
        manager.sessions["s"] = RecorderSession(
            session_id="s",
            expected={"u"},
            status=RecorderStatus.RECORDING,
            state_version=2,
            active={"u": turn},
            manifest={"r": turn},
        )
        manager.open_writer("r")
        await manager._on_track_lost("s", "u")
        while manager._job_tasks:
            await asyncio.gather(*list(manager._job_tasks))
        assert manager.sessions["s"].status == RecorderStatus.RECORDING
        assert manager.sessions["s"].active["u"] == turn
        assert manager.sessions["s"].paused_identities == {"u"}
        assert jobs.failures == []
        await manager.cancel(
            "s",
            CancelRequest(eventId="cancel", debateRoomId="d", reason="test"),
        )
        await manager.close()

    asyncio.run(run())


def test_track_reconnect_continues_same_recording_and_preserves_partial_audio(
    tmp_path: Path,
):
    class Jobs:
        def __init__(self):
            self.submissions = []
            self.failures = []

        async def submit(self, **kwargs):
            with wave.open(kwargs["audio_path"], "rb") as audio:
                self.submissions.append(
                    (kwargs["recording_id"], audio.getnframes())
                )

        async def fail(self, **kwargs):
            self.failures.append(kwargs)

        async def close(self):
            return None

    async def run():
        jobs = Jobs()
        manager = RecorderManager(
            Settings(recorder_temp_dir=str(tmp_path), recorder_boundary_buffer_ms=0),
            recording_jobs=jobs,
        )
        turn = recorder_turn(
            transcriptId="t",
            recordingId="r",
            userId="u",
            participantIdentity="u",
            stageOrder=1,
        )
        manager.sessions["s"] = RecorderSession(
            session_id="s",
            expected={"u"},
            status=RecorderStatus.RECORDING,
            state_version=1,
            active={"u": turn},
            manifest={"r": turn},
        )
        timestamp = time.time() - 1
        await manager._on_audio("s", "u", AudioChunk(timestamp, b"\x01\x00"))
        await manager._on_track_lost("s", "u")
        await manager._on_audio("s", "u", AudioChunk(timestamp, b"\x02\x00"))
        assert manager.sessions["s"].paused_identities == set()

        await manager.transition(
            TransitionRequest(
                eventId="finish-turn",
                sessionId="s",
                stateVersion=2,
                effectiveAt=datetime.now(timezone.utc),
                activeTurns=[],
            )
        )
        while manager._job_tasks:
            await asyncio.gather(*list(manager._job_tasks))

        assert jobs.submissions == [("r", 2)]
        assert jobs.failures == []
        await manager.close()

    asyncio.run(run())


def test_empty_finalized_turn_is_failed_without_transcription(tmp_path: Path):
    class Jobs:
        def __init__(self):
            self.submissions = []
            self.failures = []

        async def submit(self, **kwargs):
            self.submissions.append(kwargs)

        async def fail(self, **kwargs):
            self.failures.append(kwargs)

        async def close(self):
            return None

    async def run():
        jobs = Jobs()
        manager = RecorderManager(
            Settings(recorder_temp_dir=str(tmp_path)), recording_jobs=jobs
        )
        turn = recorder_turn(
            transcriptId="t-empty",
            recordingId="r-empty",
            userId="u",
            participantIdentity="u",
            stageOrder=1,
        )
        manager.sessions["s"] = RecorderSession(
            session_id="s",
            expected={"u"},
            status=RecorderStatus.RECORDING,
            state_version=1,
            active={"u": turn},
            manifest={"r-empty": turn},
        )
        manager.open_writer("r-empty")
        await manager.transition(
            TransitionRequest(
                eventId="finish-empty",
                sessionId="s",
                stateVersion=2,
                effectiveAt=datetime.now(timezone.utc),
                activeTurns=[],
            )
        )
        while manager._job_tasks:
            await asyncio.gather(*list(manager._job_tasks))

        assert jobs.submissions == []
        assert jobs.failures[0]["error_code"] == "TRACK_NO_AUDIO"
        await manager.close()

    asyncio.run(run())


def test_inactive_track_loss_does_not_degrade_recorder_session(tmp_path: Path):
    async def run():
        manager = RecorderManager(Settings(recorder_temp_dir=str(tmp_path)))
        manager.sessions["s"] = RecorderSession(
            session_id="s",
            expected={"u", "spectator"},
            status=RecorderStatus.RECORDING,
            state_version=2,
            active={},
        )
        await manager._on_track_lost("s", "spectator")
        assert manager.sessions["s"].degraded is False
        assert manager.sessions["s"].status == RecorderStatus.RECORDING
        assert manager.sessions["s"].paused_identities == {"spectator"}
        await manager.close()

    asyncio.run(run())


def test_synthetic_speaker_order_produces_isolated_wavs(tmp_path: Path):
    class Jobs:
        def __init__(self):
            self.frames = {}

        async def submit(self, **kwargs):
            with wave.open(kwargs["audio_path"], "rb") as audio:
                self.frames[kwargs["recording_id"]] = audio.getnframes()

        async def close(self):
            return None

    async def run():
        jobs = Jobs()
        manager = RecorderManager(
            Settings(
                recorder_temp_dir=str(tmp_path),
                recorder_boundary_buffer_ms=1000,
                recorder_max_clock_skew_ms=2000,
            ),
            recording_jobs=jobs,
        )
        first = recorder_turn(
            transcriptId="t1",
            recordingId="r1",
            userId="1",
            participantIdentity="user-1",
            stageOrder=1,
        )
        second = recorder_turn(
            transcriptId="t2",
            recordingId="r2",
            userId="2",
            participantIdentity="user-2",
            stageOrder=2,
        )
        manager.sessions["s"] = RecorderSession(
            session_id="s",
            expected={"user-1", "user-2"},
            status=RecorderStatus.ARMED,
            state_version=1,
            manifest={"r1": first, "r2": second},
        )
        boundary = time.time()
        await manager._on_audio(
            "s", "user-1", AudioChunk(boundary + 0.01, b"\x01\x00")
        )
        await manager.transition(
            TransitionRequest(
                eventId="stage-1",
                sessionId="s",
                stateVersion=2,
                effectiveAt=datetime.fromtimestamp(boundary, timezone.utc),
                activeTurns=[first],
            )
        )
        await manager._on_audio(
            "s", "user-1", AudioChunk(boundary + 0.10, b"\x02\x00")
        )
        await manager._on_audio(
            "s", "user-2", AudioChunk(boundary + 0.21, b"\x03\x00")
        )
        await manager.transition(
            TransitionRequest(
                eventId="stage-2",
                sessionId="s",
                stateVersion=3,
                effectiveAt=datetime.fromtimestamp(
                    boundary + 0.20, timezone.utc
                ),
                activeTurns=[second],
            )
        )
        await manager.transition(
            TransitionRequest(
                eventId="finish",
                sessionId="s",
                stateVersion=4,
                effectiveAt=datetime.fromtimestamp(
                    boundary + 0.30, timezone.utc
                ),
                activeTurns=[],
                finished=True,
            )
        )
        while manager._job_tasks:
            await asyncio.gather(*list(manager._job_tasks))

        assert jobs.frames == {"r1": 2, "r2": 1}
        await manager.close()

    asyncio.run(run())


def test_room_close_cancels_and_awaits_pumps():
    async def run():
        adapter = LiveKitRoomAdapter()
        completed = asyncio.Event()

        async def pump():
            try:
                await asyncio.Event().wait()
            finally:
                completed.set()

        task = asyncio.create_task(pump())
        adapter._pumps["sid"] = task
        adapter._pump_identities["sid"] = "user"
        await asyncio.sleep(0)
        await adapter.close()
        assert completed.is_set()
        assert not adapter._pumps

    asyncio.run(run())


def test_finished_transition_replay_returns_terminal_response(tmp_path: Path):
    class Room:
        def __init__(self):
            self.close_count = 0

        async def close(self):
            self.close_count += 1

    async def run():
        manager = RecorderManager(Settings(recorder_temp_dir=str(tmp_path)))
        room = Room()
        manager.sessions["s"] = RecorderSession(
            session_id="s",
            expected=set(),
            status=RecorderStatus.ARMED,
            state_version=1,
            room=room,
        )
        request = TransitionRequest(
            eventId="finish-2",
            sessionId="s",
            stateVersion=2,
            effectiveAt=datetime.now(timezone.utc),
            activeTurns=[],
            finished=True,
        )

        first = await manager.transition(request)
        replay = await manager.transition(request)

        assert first == replay
        assert replay.status == RecorderStatus.STOPPED
        assert room.close_count == 1
        assert "s" not in manager.sessions
        await manager.close()

    asyncio.run(run())


def test_transcribing_callback_failure_retries_and_skips_gms(tmp_path: Path):
    class Callback:
        def __init__(self):
            self.transcribing_calls = 0
            self.failed_calls = 0

        async def transcribing(self, **kwargs):
            self.transcribing_calls += 1
            raise BackendCallbackError("unavailable")

        async def failed(self, **kwargs):
            self.failed_calls += 1
            raise BackendCallbackError("unavailable")

    class Service:
        called = False

        async def transcribe_file(self, *args, **kwargs):
            self.called = True
            raise AssertionError("GMS must not run before TRANSCRIBING ACK")

    async def run():
        artifact = tmp_path / "turn.wav"
        artifact.write_bytes(b"wav")
        callback = Callback()
        service = Service()
        coordinator = RecordingJobCoordinator(
            Settings(
                recorder_failed_artifact_ttl_seconds=60,
                recorder_temp_dir=str(tmp_path),
                recorder_callback_max_attempts=2,
                recorder_callback_retry_base_delay_seconds=0,
            ),
            service=service,
            callback_client=callback,
        )

        result = await coordinator.submit(
            recording_id="recording",
            transcript_id="transcript",
            audio_path=str(artifact),
        )

        assert result.status == "FAILED"
        assert callback.transcribing_calls == 2
        assert callback.failed_calls == 2
        assert service.called is False
        assert artifact.exists()
        await coordinator.close()

    asyncio.run(run())


def test_completed_recorder_job_projects_text_after_backend_ack(tmp_path: Path):
    class Callback:
        async def transcribing(self, **kwargs):
            return BackendCallbackOutcome.APPLIED_OR_IDEMPOTENT

        async def completed(self, **kwargs):
            return BackendCallbackOutcome.APPLIED_OR_IDEMPOTENT

        async def failed(self, **kwargs):
            raise AssertionError("successful jobs must not emit FAILED")

    class Service:
        async def transcribe_file(self, audio_path: str, language: str):
            return types.SimpleNamespace(
                text="저장된 전사 내용", language=language, model="whisper-1"
            )

    async def run():
        store = DebateContextStore()
        activation = ActivateRequest(
            eventId="activate",
            sessionId="session",
            debateRoomId=10,
            topic="토론 주제",
            format="minsa",
            armedStateVersion=1,
            turns=[
                recorder_turn(
                    transcriptId=101,
                    recordingId="session:101:1",
                    userId=1,
                    participantIdentity="user-1",
                    stageOrder=1,
                    role="찬성 입론",
                )
            ],
        )
        store.ensure_from_recorder_manifest(activation)
        started_at = datetime(2026, 1, 1, 0, 0, tzinfo=timezone.utc)
        ended_at = datetime(2026, 1, 1, 0, 1, tzinfo=timezone.utc)
        store.apply_turn_transition(
            "10",
            ended_transcript_ids=[],
            started_transcript_ids=["101"],
            effective_at=started_at,
            finished=False,
        )
        store.apply_turn_transition(
            "10",
            ended_transcript_ids=["101"],
            started_transcript_ids=[],
            effective_at=ended_at,
            finished=True,
        )
        artifact = tmp_path / "turn.wav"
        artifact.write_bytes(b"wav")
        coordinator = RecordingJobCoordinator(
            Settings(recorder_temp_dir=str(tmp_path)),
            service=Service(),
            callback_client=Callback(),
            context_store=store,
        )

        result = await coordinator.submit(
            debate_id="10",
            recording_id="session:101:1",
            transcript_id="101",
            audio_path=str(artifact),
        )

        utterance = store.require("10").teams["AFF"].users["1"].utterances[
            "101"
        ]
        assert result.status == "COMPLETED"
        assert utterance.transcription_status == TranscriptionStatus.COMPLETED
        assert utterance.content == "저장된 전사 내용"
        assert utterance.language == "ko"
        assert utterance.model == "whisper-1"
        assert not artifact.exists()
        await coordinator.close()

    asyncio.run(run())


def test_transcribing_is_announced_only_after_stt_slot_is_acquired(tmp_path: Path):
    class Callback:
        def __init__(self):
            self.transcribing_recordings: list[str] = []

        async def transcribing(self, **kwargs):
            self.transcribing_recordings.append(kwargs["recording_id"])

        async def completed(self, **kwargs):
            return None

        async def failed(self, **kwargs):
            raise AssertionError("successful jobs must not emit FAILED")

    class Service:
        def __init__(self):
            self.first_started = asyncio.Event()
            self.release_first = asyncio.Event()

        async def transcribe_file(self, audio_path: str, language: str):
            if audio_path.endswith("first.wav"):
                self.first_started.set()
                await self.release_first.wait()
            return types.SimpleNamespace(
                text="done", language=language, model="whisper-1"
            )

    async def run():
        first_artifact = tmp_path / "first.wav"
        second_artifact = tmp_path / "second.wav"
        first_artifact.write_bytes(b"wav")
        second_artifact.write_bytes(b"wav")
        callback = Callback()
        service = Service()
        coordinator = RecordingJobCoordinator(
            Settings(
                recorder_temp_dir=str(tmp_path),
                recorder_max_concurrent_stt=1,
            ),
            service=service,
            callback_client=callback,
        )

        first_task = asyncio.create_task(
            coordinator.submit(
                recording_id="first",
                transcript_id="transcript-1",
                audio_path=str(first_artifact),
            )
        )
        await service.first_started.wait()
        second_task = asyncio.create_task(
            coordinator.submit(
                recording_id="second",
                transcript_id="transcript-2",
                audio_path=str(second_artifact),
            )
        )
        await asyncio.sleep(0)

        assert callback.transcribing_recordings == ["first"]

        service.release_first.set()
        await asyncio.gather(first_task, second_task)
        assert callback.transcribing_recordings == ["first", "second"]
        await coordinator.close()

    asyncio.run(run())
