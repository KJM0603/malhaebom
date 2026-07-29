"""MinIO에서 STT 대상 오디오를 읽는 client."""

from __future__ import annotations

import asyncio
from dataclasses import dataclass
from pathlib import Path

from minio import Minio
from minio.error import S3Error

from app.core.config import Settings
from app.errors import TranscriptionError


@dataclass(frozen=True)
class DownloadedAudio:
    """GMS 요청 직전까지 메모리에만 보관하는 오디오 데이터."""

    filename: str
    content: bytes
    content_type: str


class MinioAudioSourceClient:
    """MinIO object를 제한된 크기로 읽어 FastAPI 서비스에 제공한다."""

    def __init__(self, settings: Settings, client: Minio | None = None) -> None:
        self.settings = settings
        self._configured = all(
            (
                settings.minio_endpoint,
                settings.minio_access_key,
                settings.minio_secret_key,
                settings.minio_bucket,
            )
        )
        self.client = client
        if self.client is None and self._configured:
            self.client = Minio(
                settings.minio_endpoint,
                access_key=settings.minio_access_key,
                secret_key=settings.minio_secret_key,
                secure=settings.minio_secure,
            )

    async def download(self, object_key: str) -> DownloadedAudio:
        """동기식 MinIO SDK 호출을 worker thread에서 실행한다."""

        self._validate_object_key(object_key)
        if not self._configured and self.client is None:
            raise TranscriptionError(
                code="MINIO_NOT_CONFIGURED",
                message="MinIO 연결 환경변수가 설정되지 않았습니다.",
                status_code=503,
            )

        try:
            return await asyncio.to_thread(self._download_sync, object_key)
        except TranscriptionError:
            raise
        except S3Error as exc:
            if exc.code in {"NoSuchKey", "NoSuchObject", "NoSuchBucket", "NotFound"}:
                raise TranscriptionError(
                    code="AUDIO_OBJECT_NOT_FOUND",
                    message="요청한 오디오 객체를 찾을 수 없습니다.",
                    status_code=404,
                ) from exc
            raise TranscriptionError(
                code="AUDIO_STORAGE_ERROR",
                message="오디오 저장소에서 파일을 읽을 수 없습니다.",
                status_code=502,
            ) from exc
        except TimeoutError as exc:
            raise TranscriptionError(
                code="AUDIO_STORAGE_TIMEOUT",
                message="오디오 저장소 요청 시간이 초과되었습니다.",
                status_code=504,
            ) from exc
        except Exception as exc:  # noqa: BLE001 - provider 예외를 외부에 노출하지 않는다.
            raise TranscriptionError(
                code="AUDIO_STORAGE_ERROR",
                message="오디오 저장소에서 파일을 읽을 수 없습니다.",
                status_code=502,
            ) from exc

    def _download_sync(self, object_key: str) -> DownloadedAudio:
        """MinIO response를 반드시 닫고 연결을 반환하면서 bounded read를 수행한다."""

        assert self.client is not None
        response = None
        try:
            response = self.client.get_object(self.settings.minio_bucket, object_key)
            chunks: list[bytes] = []
            total_size = 0
            read_limit = self.settings.max_audio_bytes + 1

            while total_size < read_limit:
                chunk = response.read(min(64 * 1024, read_limit - total_size))
                if not chunk:
                    break
                total_size += len(chunk)
                if total_size > self.settings.max_audio_bytes:
                    raise TranscriptionError(
                        code="AUDIO_TOO_LARGE",
                        message="오디오 파일 크기 제한을 초과했습니다.",
                        status_code=413,
                    )
                chunks.append(chunk)

            headers = getattr(response, "headers", {})
            content_type = (
                headers.get("Content-Type")
                or headers.get("content-type")
                or "application/octet-stream"
            ).split(";", 1)[0].strip().lower()
            return DownloadedAudio(
                filename=Path(object_key).name or "audio",
                content=b"".join(chunks),
                content_type=content_type,
            )
        finally:
            if response is not None:
                response.close()
                response.release_conn()

    @staticmethod
    def _validate_object_key(object_key: str) -> None:
        """bucket 외부 경로와 빈 path segment를 거부한다."""

        if (
            not object_key
            or object_key.startswith("/")
            or "\\" in object_key
            or any(part in {"", ".", ".."} for part in object_key.split("/"))
        ):
            raise TranscriptionError(
                code="INVALID_AUDIO_KEY",
                message="audio_key는 MinIO bucket 내부의 상대 object key여야 합니다.",
                status_code=422,
            )
