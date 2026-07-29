"""Backend가 전달한 audio_url에서 오디오 바이트를 읽는 client."""

from __future__ import annotations

from dataclasses import dataclass
from pathlib import Path
from urllib.parse import unquote, urlparse

import httpx

from app.core.config import Settings
from app.errors import TranscriptionError


@dataclass(frozen=True)
class DownloadedAudio:
    """요청 처리 중에만 사용하는 오디오 데이터."""

    filename: str
    content: bytes
    content_type: str


class AudioSourceClient:
    """presigned URL의 오디오를 제한된 크기로 메모리에 읽는다."""

    def __init__(
        self,
        settings: Settings,
        transport: httpx.AsyncBaseTransport | None = None,
    ) -> None:
        self.settings = settings
        self._transport = transport

    async def download(self, source_url: str) -> DownloadedAudio:
        """URL 응답을 읽고 실패 원인은 안전한 애플리케이션 오류로 변환한다."""

        try:
            async with httpx.AsyncClient(
                timeout=self.settings.request_timeout_seconds,
                follow_redirects=True,
                transport=self._transport,
            ) as client:
                async with client.stream("GET", source_url) as response:
                    if response.status_code >= 400:
                        raise TranscriptionError(
                            code="AUDIO_SOURCE_ERROR",
                            message="오디오 원본을 읽을 수 없습니다.",
                            status_code=502,
                        )

                    content_length = response.headers.get("content-length")
                    if content_length is not None:
                        try:
                            if int(content_length) > self.settings.max_audio_bytes:
                                raise TranscriptionError(
                                    code="AUDIO_TOO_LARGE",
                                    message="오디오 파일 크기 제한을 초과했습니다.",
                                    status_code=413,
                                )
                        except ValueError:
                            pass

                    chunks: list[bytes] = []
                    total_size = 0
                    read_limit = self.settings.max_audio_bytes + 1
                    async for chunk in response.aiter_bytes():
                        remaining = read_limit - total_size
                        bounded_chunk = chunk[:remaining]
                        total_size += len(bounded_chunk)
                        if total_size > self.settings.max_audio_bytes:
                            raise TranscriptionError(
                                code="AUDIO_TOO_LARGE",
                                message="오디오 파일 크기 제한을 초과했습니다.",
                                status_code=413,
                            )
                        chunks.append(bounded_chunk)

                    content_type = (
                        response.headers.get("content-type")
                        or "application/octet-stream"
                    ).split(";", 1)[0].strip().lower()
        except TranscriptionError:
            raise
        except httpx.TimeoutException as exc:
            raise TranscriptionError(
                code="AUDIO_SOURCE_TIMEOUT",
                message="오디오 원본 다운로드 시간이 초과되었습니다.",
                status_code=504,
            ) from exc
        except httpx.HTTPError as exc:
            raise TranscriptionError(
                code="AUDIO_SOURCE_ERROR",
                message="오디오 원본을 읽을 수 없습니다.",
                status_code=502,
            ) from exc

        parsed_path = unquote(urlparse(source_url).path)
        filename = Path(parsed_path).name or "downloaded-audio"
        return DownloadedAudio(
            filename=filename,
            content=b"".join(chunks),
            content_type=content_type,
        )
