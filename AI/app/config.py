"""AI 서버 실행에 필요한 환경변수 설정."""

from __future__ import annotations

import os
from dataclasses import dataclass


DEFAULT_GMS_TRANSCRIPTION_URL = (
    "https://gms.ssafy.io/gmsapi/api.openai.com/v1/audio/transcriptions"
)
# Whisper-1의 보수적인 업로드 기본 제한이다. GMS 정책이 바뀌면 환경변수로 조정한다.
DEFAULT_MAX_AUDIO_BYTES = 25 * 1024 * 1024


def _read_float(name: str, default: float) -> float:
    """양수 실수 환경변수를 읽고 잘못된 값은 기본값으로 대체한다."""

    value = os.getenv(name)
    if value is None:
        return default
    try:
        parsed = float(value)
    except ValueError:
        return default
    return parsed if parsed > 0 else default


def _read_int(name: str, default: int) -> int:
    """양의 정수 환경변수를 읽고 잘못된 값은 기본값으로 대체한다."""

    value = os.getenv(name)
    if value is None:
        return default
    try:
        parsed = int(value)
    except ValueError:
        return default
    return parsed if parsed > 0 else default


@dataclass(frozen=True)
class Settings:
    """환경변수에서 읽은 AI runtime 설정."""

    gms_key: str | None = None
    gms_transcription_url: str = DEFAULT_GMS_TRANSCRIPTION_URL
    gms_model: str = "whisper-1"
    gms_timeout_seconds: float = 60.0
    max_audio_bytes: int = DEFAULT_MAX_AUDIO_BYTES

    @classmethod
    def from_env(cls) -> "Settings":
        """비밀값을 출력하지 않고 현재 환경으로 설정을 생성한다."""

        return cls(
            gms_key=os.getenv("GMS_KEY") or None,
            gms_transcription_url=os.getenv(
                "GMS_TRANSCRIPTION_URL",
                DEFAULT_GMS_TRANSCRIPTION_URL,
            ),
            gms_model=os.getenv("GMS_MODEL", "whisper-1"),
            gms_timeout_seconds=_read_float("GMS_TIMEOUT_SECONDS", 60.0),
            max_audio_bytes=_read_int("MAX_AUDIO_BYTES", DEFAULT_MAX_AUDIO_BYTES),
        )
