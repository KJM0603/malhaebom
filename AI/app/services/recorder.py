"""LiveKit audio capture and absolute turn lifecycle."""
from __future__ import annotations

import asyncio
import hashlib
import json
import time
import inspect
from datetime import datetime, timezone
from collections import deque
from dataclasses import dataclass, field
from pathlib import Path
from typing import Any, Awaitable, Callable, Protocol

from pydantic import BaseModel

from app.core.config import Settings
from app.schemas.recorder import (
    ActivateRequest,
    CancelRequest,
    PrepareRequest,
    RecorderResponse,
    RecorderStatus,
    TransitionRequest,
    TurnManifest,
)
from app.services.wav_writer import ArtifactStore, AudioChunk, WavArtifactWriter


AudioCallback = Callable[[str, AudioChunk], Awaitable[None]]
TrackLostCallback = Callable[[str], Awaitable[None]]


class RoomAdapter(Protocol):
    async def connect(self, room_name: str, token: str) -> None: ...
    async def wait_for_audio_pumps(
        self, identities: set[str], timeout: float
    ) -> set[str]: ...
    async def close(self) -> None: ...


class LiveKitRoomAdapter:
    """RTC adapter. Importing LiveKit is lazy so unit tests stay network-free."""
    def __init__(
        self,
        on_audio: AudioCallback | None = None,
        on_track_lost: TrackLostCallback | None = None,
        url: str = "",
    ) -> None:
        self.room: Any = None
        self.on_audio = on_audio
        self.on_track_lost = on_track_lost
        self.url = url
        self.subscribed_identities: set[str] = set()
        self._pumps: dict[str, asyncio.Task[None]] = {}
        self._pump_identities: dict[str, str] = {}
        self._handler_tasks: set[asyncio.Task[None]] = set()
        self._closing = False

    async def connect(self, room_name: str, token: str) -> None:
        try:
            from livekit import rtc
        except ImportError as exc:
            raise RuntimeError("LIVEKIT_SDK_NOT_INSTALLED") from exc
        if not self.url:
            raise RuntimeError("LIVEKIT_URL_NOT_CONFIGURED")
        self.room = rtc.Room()
        self.room.on("track_published", self._track_published)
        self.room.on("track_subscribed", self._track_subscribed)
        self.room.on("track_unsubscribed", self._track_unsubscribed)
        self.room.on("participant_disconnected", self._participant_disconnected)
        await self.room.connect(
            self.url, token, options=rtc.RoomOptions(auto_subscribe=False)
        )
        for participant in self.room.remote_participants.values():
            for publication in participant.track_publications.values():
                self._subscribe_audio(publication, participant)

    def _track_published(self, publication: Any, participant: Any) -> None:
        self._subscribe_audio(publication, participant)

    def _subscribe_audio(self, publication: Any, participant: Any) -> None:
        try:
            from livekit import rtc
        except ImportError as exc:
            raise RuntimeError("LIVEKIT_SDK_NOT_INSTALLED") from exc
        kind = getattr(publication, "kind", None)
        if kind != rtc.TrackKind.KIND_AUDIO:
            return
        source = getattr(publication, "source", None)
        if source != rtc.TrackSource.SOURCE_MICROPHONE:
            return
        if not getattr(publication, "subscribed", False):
            publication.set_subscribed(True)

    def _track_subscribed(
        self, track: Any, publication: Any, participant: Any
    ) -> None:
        try:
            from livekit import rtc
            stream = rtc.AudioStream.from_track(track=track, sample_rate=16000, num_channels=1)
        except (ImportError, AttributeError) as exc:
            raise RuntimeError("LIVEKIT_AUDIO_STREAM_UNAVAILABLE") from exc
        identity = str(getattr(participant, "identity", ""))
        self.subscribed_identities.add(identity)
        sid = str(getattr(publication, "sid", identity))
        previous = self._pumps.get(sid)
        if previous is not None:
            previous.cancel()
        task = asyncio.create_task(self._pump(identity, sid, stream))
        self._pumps[sid] = task
        self._pump_identities[sid] = identity

    async def _pump(self, identity: str, sid: str, stream: Any) -> None:
        try:
            async for event in stream:
                frame = getattr(event, "frame", event)
                data = bytes(getattr(frame, "data", b""))
                if data and self.on_audio is not None:
                    await self.on_audio(identity, AudioChunk(timestamp=time.time(), pcm=data, sample_rate=int(getattr(frame, "sample_rate", 16000)), channels=int(getattr(frame, "num_channels", 1))))
        finally:
            close = getattr(stream, "aclose", None)
            if close is not None:
                await close()
            was_current = self._pumps.get(sid) is asyncio.current_task()
            if was_current:
                self._pumps.pop(sid, None)
                self._pump_identities.pop(sid, None)
                if identity not in self._pump_identities.values():
                    self.subscribed_identities.discard(identity)
                if not self._closing and self.on_track_lost is not None:
                    await self.on_track_lost(identity)

    def _track_unsubscribed(
        self, track: Any, publication: Any, participant: Any
    ) -> None:
        self._schedule(
            self._handle_track_unsubscribed(publication, participant)
        )

    async def _handle_track_unsubscribed(
        self, publication: Any, participant: Any
    ) -> None:
        identity = str(getattr(participant, "identity", ""))
        sid = str(getattr(publication, "sid", ""))
        task = self._pumps.pop(sid, None)
        self._pump_identities.pop(sid, None)
        if task:
            task.cancel()
            try:
                await task
            except asyncio.CancelledError:
                pass
        if identity not in self._pump_identities.values():
            self.subscribed_identities.discard(identity)
        if not self._closing and self.on_track_lost is not None:
            await self.on_track_lost(identity)

    def _participant_disconnected(self, participant: Any) -> None:
        self._schedule(self._handle_participant_disconnected(participant))

    async def _handle_participant_disconnected(self, participant: Any) -> None:
        identity = str(getattr(participant, "identity", ""))
        self.subscribed_identities.discard(identity)
        for sid, task in list(self._pumps.items()):
            if self._pump_identities.get(sid) == identity:
                task.cancel()
                try:
                    await task
                except asyncio.CancelledError:
                    pass
                self._pumps.pop(sid, None)
                self._pump_identities.pop(sid, None)
        if not self._closing and self.on_track_lost is not None:
            await self.on_track_lost(identity)

    def _schedule(self, coroutine: Awaitable[None]) -> None:
        task = asyncio.create_task(coroutine)
        self._handler_tasks.add(task)

        def complete(completed: asyncio.Task[None]) -> None:
            self._handler_tasks.discard(completed)
            if completed.cancelled():
                return
            error = completed.exception()
            if error is not None:
                asyncio.get_running_loop().call_exception_handler(
                    {
                        "message": "LiveKit recorder event handler failed",
                        "exception": error,
                    }
                )

        task.add_done_callback(complete)

    async def wait_for_audio_pumps(self, identities: set[str], timeout: float) -> set[str]:
        deadline = asyncio.get_running_loop().time() + timeout
        while self.subscribed_identities.intersection(identities) != identities:
            if asyncio.get_running_loop().time() >= deadline:
                break
            await asyncio.sleep(0.02)
        return self.subscribed_identities.intersection(identities)

    async def close(self) -> None:
        self._closing = True
        tasks = list(self._pumps.values())
        for task in tasks:
            task.cancel()
        if tasks:
            await asyncio.gather(*tasks, return_exceptions=True)
        self._pumps.clear()
        self._pump_identities.clear()
        handlers = list(self._handler_tasks)
        for task in handlers:
            task.cancel()
        if handlers:
            await asyncio.gather(*handlers, return_exceptions=True)
        self._handler_tasks.clear()
        if self.room is not None:
            await self.room.disconnect()
            self.room = None


@dataclass
class RecorderSession:
    session_id: str
    expected: set[str]
    status: RecorderStatus = RecorderStatus.PREPARING
    state_version: int | None = None
    manifest_hash: str | None = None
    degraded: bool = False
    active: dict[str, TurnManifest] = field(default_factory=dict)
    manifest: dict[str, TurnManifest] = field(default_factory=dict)
    room: Any = None


class RecorderManager:
    def __init__(self, settings: Settings, *, room_factory: Any = None, recording_jobs: Any = None) -> None:
        self.settings = settings
        self.store = ArtifactStore(settings.recorder_temp_dir)
        self.room_factory = room_factory
        self.recording_jobs = recording_jobs
        self.sessions: dict[str, RecorderSession] = {}
        self._locks: dict[str, asyncio.Lock] = {}
        self._events: dict[str, str] = {}
        self._event_sessions: dict[str, str] = {}
        self._responses: dict[str, RecorderResponse] = {}
        self._writers: dict[str, WavArtifactWriter] = {}
        self._job_tasks: set[asyncio.Task[Any]] = set()
        self._buffers: dict[tuple[str, str], deque[AudioChunk]] = {}
        self._terminal_sessions: dict[str, tuple[int | None, float]] = {}

    def _lock(self, session_id: str) -> asyncio.Lock:
        self._prune_terminal_state()
        return self._locks.setdefault(session_id, asyncio.Lock())

    def _prune_terminal_state(self) -> None:
        now = time.monotonic()
        expired = [
            session_id
            for session_id, (_, expires_at) in self._terminal_sessions.items()
            if expires_at <= now
        ]
        for session_id in expired:
            self._terminal_sessions.pop(session_id, None)
            self._locks.pop(session_id, None)
            for event_id in [
                event_id
                for event_id, owner in self._event_sessions.items()
                if owner == session_id
            ]:
                self._event_sessions.pop(event_id, None)
                self._events.pop(event_id, None)
                self._responses.pop(event_id, None)

    def _remember_terminal(
        self, session_id: str, state_version: int | None
    ) -> None:
        self._terminal_sessions[session_id] = (
            state_version,
            time.monotonic() + self.settings.recorder_idempotency_ttl_seconds,
        )

    def _require_event_owner(self, event_id: str, session_id: str) -> None:
        owner = self._event_sessions.get(event_id)
        if owner is not None and owner != session_id:
            raise ValueError("EVENT_SESSION_CONFLICT")

    @staticmethod
    def _fingerprint(payload: BaseModel) -> str:
        return hashlib.sha256(json.dumps(payload.model_dump(mode="json"), sort_keys=True, separators=(",", ":")).encode()).hexdigest()

    @staticmethod
    def _manifest_hash(turns: list[TurnManifest]) -> str:
        canonical = "\x1e".join(
            "\x1f".join(
                (
                    turn.transcript_id,
                    turn.recording_id,
                    turn.user_id,
                    turn.participant_identity,
                    str(turn.stage_order),
                )
            )
            for turn in turns
        )
        return hashlib.sha256(canonical.encode("utf-8")).hexdigest()

    async def _on_audio(self, session_id: str, identity: str, chunk: AudioChunk) -> None:
        session = self.sessions.get(session_id)
        if not session or identity not in session.expected:
            return
        turn = session.active.get(identity)
        buffer = self._buffers.setdefault((session_id, identity), deque())
        buffer.append(chunk)
        horizon = time.time() - (self.settings.recorder_boundary_buffer_ms / 1000)
        while buffer and buffer[0].timestamp < horizon:
            frame = buffer.popleft()
            if turn is None:
                continue
            # Transition/finalize can remove the active turn while this
            # callback is between frames. Do not reopen a writer for a stale
            # turn that is already being finalized.
            if session.active.get(identity) is not turn:
                continue
            writer = self._writers.get(turn.recording_id) or self.open_writer(turn.recording_id)
            try:
                writer.enqueue(frame)
            except OverflowError:
                session.degraded = True
                session.status = RecorderStatus.DEGRADED
                session.active.pop(identity, None)
                await self._finalize_failed(turn, "RECORDING_OVERFLOW")
                break

    async def _on_track_lost(self, session_id: str, identity: str) -> None:
        async with self._lock(session_id):
            session = self.sessions.get(session_id)
            if session is None or identity not in session.expected:
                return
            turn = session.active.pop(identity, None)
            session.degraded = True
            session.status = RecorderStatus.DEGRADED
            self._buffers.pop((session_id, identity), None)
            if turn is not None:
                await self._finalize_failed(turn, "TRACK_CONTINUITY_LOST")

    def _split_buffer(self, identity: str, old: TurnManifest, new: TurnManifest | None, effective_at: float, session: RecorderSession) -> None:
        frames = self._buffers.pop((session.session_id, identity), deque())
        if frames and abs(time.time() - effective_at) > self.settings.recorder_max_clock_skew_ms / 1000:
            session.degraded = True
            session.status = RecorderStatus.DEGRADED
            raise ValueError("BOUNDARY_UNCERTAIN")
        old_writer = self._writers.get(old.recording_id) or self.open_writer(old.recording_id)
        new_writer = self._writers.get(new.recording_id) if new else None
        for frame in frames:
            target = old_writer if frame.timestamp < effective_at else new_writer
            if target is not None:
                try:
                    target.enqueue(frame)
                except OverflowError as exc:
                    session.degraded = True
                    session.status = RecorderStatus.DEGRADED
                    raise ValueError("RECORDING_OVERFLOW") from exc

    def _start_from_buffer(
        self,
        identity: str,
        turn: TurnManifest,
        effective_at: float,
        session: RecorderSession,
    ) -> None:
        frames = self._buffers.pop((session.session_id, identity), deque())
        writer = self._writers.get(turn.recording_id) or self.open_writer(
            turn.recording_id
        )
        if (
            frames
            and abs(time.time() - effective_at)
            > self.settings.recorder_max_clock_skew_ms / 1000
        ):
            session.degraded = True
            session.status = RecorderStatus.DEGRADED
            raise ValueError("BOUNDARY_UNCERTAIN")
        for frame in frames:
            if frame.timestamp < effective_at:
                continue
            try:
                writer.enqueue(frame)
            except OverflowError as exc:
                session.degraded = True
                session.status = RecorderStatus.DEGRADED
                raise ValueError("RECORDING_OVERFLOW") from exc

    async def prepare(self, request: PrepareRequest) -> RecorderResponse:
        worker_received_at = datetime.now(timezone.utc)
        fingerprint = self._fingerprint(request)
        async with self._lock(request.session_id):
            self._require_event_owner(request.event_id, request.session_id)
            prior = self._events.get(request.event_id)
            if prior is not None:
                if prior != fingerprint:
                    raise ValueError("EVENT_PAYLOAD_CONFLICT")
                if request.event_id in self._responses:
                    return self._responses[request.event_id]
                session = self.sessions[request.session_id]
                response = RecorderResponse(
                    event_id=request.event_id,
                    status=session.status,
                    expected_count=len(session.expected),
                    subscribed_pump_count=len(session.expected),
                    worker_received_at=worker_received_at,
                    worker_sent_at=datetime.now(timezone.utc),
                )
                self._responses[request.event_id] = response
                return response
            if request.session_id in self._terminal_sessions:
                raise ValueError("RECORDER_SESSION_TERMINAL")
            existing_session = self.sessions.get(request.session_id)
            if existing_session is not None:
                # A new prepare event must never replace a live room adapter.
                # Retries of the original event are handled by the idempotency
                # branch above; every other event is a conflicting prepare.
                raise ValueError("RECORDER_SESSION_ACTIVE")
            if len(request.expected_participant_identities) != len(set(request.expected_participant_identities)):
                raise ValueError("DUPLICATE_PARTICIPANT_IDENTITY")
            session = RecorderSession(request.session_id, set(request.expected_participant_identities))
            async def callback(identity: str, chunk: AudioChunk) -> None:
                await self._on_audio(request.session_id, identity, chunk)
            async def track_lost(identity: str) -> None:
                await self._on_track_lost(request.session_id, identity)
            if self.room_factory:
                parameter_count = len(inspect.signature(self.room_factory).parameters)
                if parameter_count >= 2:
                    room = self.room_factory(callback, track_lost)
                elif parameter_count == 1:
                    room = self.room_factory(callback)
                else:
                    room = self.room_factory()
            else:
                room = LiveKitRoomAdapter(
                    callback,
                    track_lost,
                    url=self.settings.livekit_recorder_url,
                )
            session.room = room
            self.sessions[request.session_id] = session
            try:
                await room.connect(request.room_name, request.livekit_token)
                ready = await room.wait_for_audio_pumps(session.expected, self.settings.request_timeout_seconds)
            except Exception:
                await room.close()
                self.sessions.pop(request.session_id, None)
                raise
            if ready != session.expected:
                await room.close()
                self.sessions.pop(request.session_id, None)
                raise RuntimeError("RECORDER_NOT_READY")
            self._events[request.event_id] = fingerprint
            self._event_sessions[request.event_id] = request.session_id
            session.status = RecorderStatus.READY
            response = RecorderResponse(
                event_id=request.event_id,
                status=session.status,
                expected_count=len(session.expected),
                subscribed_pump_count=len(ready),
                worker_received_at=worker_received_at,
                worker_sent_at=datetime.now(timezone.utc),
            )
            self._responses[request.event_id] = response
            return response

    async def activate(self, request: ActivateRequest) -> RecorderResponse:
        async with self._lock(request.session_id):
            self._require_event_owner(request.event_id, request.session_id)
            fingerprint = self._fingerprint(request)
            prior = self._events.get(request.event_id)
            if prior is not None and prior != fingerprint:
                raise ValueError("EVENT_PAYLOAD_CONFLICT")
            if request.event_id in self._responses:
                return self._responses[request.event_id]
            session = self.sessions.get(request.session_id)
            if session is None:
                raise ValueError("RECORDER_SESSION_NOT_FOUND")
            if session.status != RecorderStatus.READY:
                raise ValueError("RECORDER_SESSION_NOT_READY")
            turns = request.effective_turns
            if not turns:
                raise ValueError("RECORDER_MANIFEST_EMPTY")
            recording_ids = [turn.recording_id for turn in turns]
            transcript_ids = [turn.transcript_id for turn in turns]
            if len(recording_ids) != len(set(recording_ids)) or len(
                transcript_ids
            ) != len(set(transcript_ids)):
                raise ValueError("RECORDER_MANIFEST_DUPLICATE")
            if {turn.participant_identity for turn in turns} != session.expected:
                raise ValueError("RECORDER_MANIFEST_IDENTITY_MISMATCH")
            self._events[request.event_id] = fingerprint
            self._event_sessions[request.event_id] = request.session_id
            session.state_version = request.effective_state_version
            session.manifest = {turn.recording_id: turn for turn in turns}
            session.manifest_hash = self._manifest_hash(turns)
            session.status = RecorderStatus.ARMED
            response = RecorderResponse(event_id=request.event_id, status=session.status, state_version=session.state_version, manifest_hash=session.manifest_hash, expected_count=len(session.expected), subscribed_pump_count=len(session.expected))
            self._responses[request.event_id] = response
            return response

    async def transition(self, request: TransitionRequest) -> RecorderResponse:
        async with self._lock(request.session_id):
            self._require_event_owner(request.event_id, request.session_id)
            fingerprint = self._fingerprint(request)
            prior = self._events.get(request.event_id)
            if prior is not None and prior != fingerprint:
                raise ValueError("EVENT_PAYLOAD_CONFLICT")
            if request.event_id in self._responses:
                return self._responses[request.event_id]
            session = self.sessions.get(request.session_id)
            if session is None:
                raise ValueError("RECORDER_SESSION_NOT_FOUND")
            if session.status == RecorderStatus.DEGRADED or session.degraded:
                raise ValueError("RECORDER_SESSION_DEGRADED")
            if session.status not in {
                RecorderStatus.ARMED,
                RecorderStatus.RECORDING,
            }:
                raise ValueError("RECORDER_SESSION_NOT_ARMED")
            identities = [
                turn.participant_identity for turn in request.active_turns
            ]
            if len(identities) != len(set(identities)):
                raise ValueError("DUPLICATE_ACTIVE_PARTICIPANT")
            for turn in request.active_turns:
                declared = session.manifest.get(turn.recording_id)
                if declared is None or declared != turn:
                    raise ValueError("RECORDER_TURN_NOT_IN_MANIFEST")
            self._events[request.event_id] = fingerprint
            self._event_sessions[request.event_id] = request.session_id
            if session.state_version is not None and request.state_version < session.state_version:
                response = RecorderResponse(event_id=request.event_id, status=session.status, state_version=session.state_version)
                self._responses[request.event_id] = response
                return response
            if session.state_version is not None and request.state_version > session.state_version + 1:
                session.degraded = True
                session.status = RecorderStatus.DEGRADED
                raise ValueError("RECORDER_EVENT_GAP")
            incoming = {turn.participant_identity: turn for turn in request.active_turns}
            turns_to_finalize: list[TurnManifest] = []
            for identity, old in list(session.active.items()):
                if identity not in incoming or incoming[identity].recording_id != old.recording_id:
                    new = incoming.get(identity)
                    if new:
                        self.open_writer(new.recording_id)
                    try:
                        self._split_buffer(
                            identity,
                            old,
                            new,
                            request.effective_at.timestamp(),
                            session,
                        )
                    except ValueError as exc:
                        session.active.pop(identity, None)
                        await self._finalize_failed(old, str(exc))
                        if new is not None:
                            await self._finalize_failed(new, str(exc))
                        raise
                    # Publish the new active mapping before any writer close
                    # awaits. Audio arriving during finalization must either be
                    # routed to the new turn or dropped after the old turn, but
                    # must never recreate the old writer.
                    session.active.pop(identity, None)
                    turns_to_finalize.append(old)
            for identity, turn in incoming.items():
                if identity not in session.active:
                    try:
                        self._start_from_buffer(
                            identity,
                            turn,
                            request.effective_at.timestamp(),
                            session,
                        )
                    except ValueError as exc:
                        await self._finalize_failed(turn, str(exc))
                        raise
                    session.active[identity] = turn
            for turn in turns_to_finalize:
                await self._finalize(turn)
            if session.degraded:
                raise ValueError("RECORDER_SESSION_DEGRADED")
            session.state_version = request.state_version
            if request.finished:
                for turn in list(session.active.values()):
                    identity = turn.participant_identity
                    session.active.pop(identity, None)
                    await self._finalize(turn)
                if session.room is not None:
                    await session.room.close()
                self._clear_session_state(
                    request.session_id, preserve_event_id=request.event_id
                )
                session.status = RecorderStatus.STOPPED
                self._remember_terminal(
                    request.session_id, session.state_version
                )
            else:
                session.status = RecorderStatus.RECORDING if session.active else RecorderStatus.ARMED
            response = RecorderResponse(event_id=request.event_id, status=session.status, state_version=session.state_version)
            self._responses[request.event_id] = response
            return response

    def _clear_session_state(
        self, session_id: str, preserve_event_id: str | None = None
    ) -> None:
        self.sessions.pop(session_id, None)
        for key in [key for key in self._buffers if key[0] == session_id]:
            self._buffers.pop(key, None)
        # Keep only the terminal event so a Backend retry after a lost STOPPED
        # response remains idempotent without retaining the completed session.
        event_ids = [event_id for event_id, owner in self._event_sessions.items() if owner == session_id]
        for event_id in event_ids:
            if event_id == preserve_event_id:
                continue
            self._event_sessions.pop(event_id, None)
            self._events.pop(event_id, None)
            self._responses.pop(event_id, None)

    async def _finalize(self, turn: TurnManifest) -> None:
        writer = self._writers.pop(turn.recording_id, None)
        if writer is None:
            return
        path = await writer.close()
        if self.recording_jobs is not None:
            task = asyncio.create_task(self.recording_jobs.submit(recording_id=turn.recording_id, transcript_id=turn.transcript_id, audio_path=str(path)))
            self._job_tasks.add(task)
            task.add_done_callback(self._job_tasks.discard)

    async def _finalize_failed(
        self, turn: TurnManifest, error_code: str
    ) -> None:
        writer = self._writers.pop(turn.recording_id, None)
        if writer is None:
            return
        path = await writer.close()
        if self.recording_jobs is None:
            Path(path).unlink(missing_ok=True)
            return
        task = asyncio.create_task(
            self.recording_jobs.fail(
                recording_id=turn.recording_id,
                transcript_id=turn.transcript_id,
                audio_path=str(path),
                error_code=error_code,
            )
        )
        self._job_tasks.add(task)
        task.add_done_callback(self._job_tasks.discard)

    def open_writer(self, recording_id: str) -> WavArtifactWriter:
        existing = self._writers.get(recording_id)
        if existing is not None:
            return existing
        writer = self.store.writer(recording_id, self.settings.recorder_queue_capacity)
        writer.start()
        self._writers[recording_id] = writer
        return writer

    async def cancel(
        self, session_id: str, request: CancelRequest
    ) -> RecorderResponse:
        fingerprint = self._fingerprint(request)
        async with self._lock(session_id):
            self._require_event_owner(request.event_id, session_id)
            prior = self._events.get(request.event_id)
            if prior is not None and prior != fingerprint:
                raise ValueError("EVENT_PAYLOAD_CONFLICT")
            if request.event_id in self._responses:
                return self._responses[request.event_id]

            session = self.sessions.get(session_id)
            terminal = self._terminal_sessions.get(session_id)
            if session is None and terminal is None:
                raise ValueError("RECORDER_SESSION_NOT_FOUND")

            self._events[request.event_id] = fingerprint
            self._event_sessions[request.event_id] = session_id
            state_version = session.state_version if session is not None else terminal[0]
            if session is not None:
                for recording_id in session.manifest:
                    writer = self._writers.pop(recording_id, None)
                    if writer is not None:
                        path = await writer.close()
                        Path(path).unlink(missing_ok=True)
                if session.room is not None:
                    await session.room.close()
                self._clear_session_state(
                    session_id, preserve_event_id=request.event_id
                )
                self._remember_terminal(session_id, state_version)
            response = RecorderResponse(
                event_id=request.event_id,
                status=RecorderStatus.STOPPED,
                state_version=state_version,
            )
            self._responses[request.event_id] = response
            return response

    async def close(self) -> None:
        for session_id in list(self.sessions):
            await self.cancel(
                session_id,
                CancelRequest(
                    event_id=f"shutdown-{session_id}",
                    debate_room_id=session_id,
                    reason="WORKER_SHUTDOWN",
                ),
            )
        while self._job_tasks:
            tasks = list(self._job_tasks)
            await asyncio.gather(*tasks, return_exceptions=True)
        if self.recording_jobs is not None and hasattr(self.recording_jobs, "close"):
            await self.recording_jobs.close()
        self._locks.clear()
        self._events.clear()
        self._event_sessions.clear()
        self._responses.clear()
        self._buffers.clear()
        self._terminal_sessions.clear()
