"""Private local audio artifact reader used by the recorder worker."""

from dataclasses import dataclass
from pathlib import Path

from app.core.config import Settings
from app.errors import TranscriptionError


@dataclass(frozen=True)
class DownloadedAudio:
    filename: str
    content: bytes
    content_type: str


class LocalAudioSourceClient:
    """Read only artifacts created below the configured recorder directory."""

    def __init__(self, settings: Settings) -> None:
        self.root = Path(settings.recorder_temp_dir).resolve()
        self.max_audio_bytes = settings.max_audio_bytes

    async def download(self, artifact_path: str) -> DownloadedAudio:
        path = Path(artifact_path).resolve()
        try:
            path.relative_to(self.root)
        except ValueError as exc:
            raise TranscriptionError(code="INVALID_AUDIO_PATH", message="Invalid audio artifact.", status_code=422) from exc
        if not path.is_file():
            raise TranscriptionError(code="AUDIO_ARTIFACT_NOT_FOUND", message="Audio artifact was not found.", status_code=404)
        size = path.stat().st_size
        if size <= 0:
            raise TranscriptionError(code="EMPTY_AUDIO_FILE", message="Audio artifact is empty.", status_code=400)
        if size > self.max_audio_bytes:
            raise TranscriptionError(code="AUDIO_TOO_LARGE", message="Audio artifact exceeds the configured limit.", status_code=413)
        return DownloadedAudio(path.name, path.read_bytes(), "audio/wav")
