"""Atomic PCM/WAV artifact writing with bounded application queues."""
from __future__ import annotations
import asyncio
import wave
import hashlib
from dataclasses import dataclass
from pathlib import Path


@dataclass(frozen=True)
class AudioChunk:
    timestamp: float
    pcm: bytes
    sample_rate: int = 16000
    channels: int = 1


class WavArtifactWriter:
    def __init__(self, root: Path, recording_id: str, *, queue_capacity: int = 256) -> None:
        self.root = root
        self.recording_id = recording_id
        self.root.mkdir(parents=True, exist_ok=True)
        self.part_path = self.root / f"{recording_id}.wav.part"
        self.final_path = self.root / f"{recording_id}.wav"
        self.queue: asyncio.Queue[AudioChunk | None] = asyncio.Queue(maxsize=queue_capacity)
        self.sample_count = 0
        self._task: asyncio.Task[None] | None = None
        self._error: Exception | None = None

    def start(self) -> None:
        if self._task is None:
            self._task = asyncio.create_task(self._run())

    def enqueue(self, chunk: AudioChunk) -> None:
        if chunk.sample_rate != 16000 or chunk.channels != 1 or len(chunk.pcm) % 2:
            raise ValueError("unsupported PCM frame metadata")
        try:
            self.queue.put_nowait(chunk)
        except asyncio.QueueFull as exc:
            raise OverflowError("RECORDING_OVERFLOW") from exc

    async def close(self) -> Path:
        if self._task is None:
            self.start()
        await self.queue.put(None)
        assert self._task is not None
        await self._task
        if self._error:
            raise self._error
        self.part_path.replace(self.final_path)
        return self.final_path

    async def abort(self) -> None:
        """Stop a failed writer and remove its incomplete artifact."""

        if self._task is not None and not self._task.done():
            self._task.cancel()
            await asyncio.gather(self._task, return_exceptions=True)
        self.part_path.unlink(missing_ok=True)

    async def _run(self) -> None:
        try:
            with wave.open(str(self.part_path), "wb") as output:
                output.setnchannels(1)
                output.setsampwidth(2)
                output.setframerate(16000)
                while True:
                    chunk = await self.queue.get()
                    if chunk is None:
                        break
                    output.writeframes(chunk.pcm)
                    self.sample_count += len(chunk.pcm) // 2
        except Exception as exc:  # noqa: BLE001
            self._error = exc


class ArtifactStore:
    """Opaque process-local artifact paths; filenames never contain user data."""
    def __init__(self, root: str) -> None:
        self.root = Path(root).resolve()
        self.root.mkdir(parents=True, exist_ok=True)

    def writer(self, recording_id: str, queue_capacity: int) -> WavArtifactWriter:
        safe = hashlib.sha256(recording_id.encode("utf-8")).hexdigest()
        return WavArtifactWriter(self.root, safe, queue_capacity=queue_capacity)
