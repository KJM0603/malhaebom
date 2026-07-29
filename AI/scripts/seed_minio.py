"""개발용 예시 오디오를 MinIO bucket에 반복 가능하게 업로드한다."""

from __future__ import annotations

import logging
import mimetypes
import os
from pathlib import Path

from minio import Minio


LOGGER = logging.getLogger("minio-seed")
PROJECT_DIR = Path(__file__).resolve().parents[1]
SAMPLES_DIR = PROJECT_DIR / "testdata" / "audio" / "samples"
SUPPORTED_EXTENSIONS = {
    ".flac",
    ".m4a",
    ".mp3",
    ".mp4",
    ".mpeg",
    ".mpga",
    ".ogg",
    ".wav",
    ".webm",
}
CONTENT_TYPES = {
    ".flac": "audio/flac",
    ".m4a": "audio/x-m4a",
    ".mp3": "audio/mpeg",
    ".mp4": "audio/mp4",
    ".mpeg": "audio/mpeg",
    ".mpga": "audio/mpeg",
    ".ogg": "audio/ogg",
    ".wav": "audio/wav",
    ".webm": "audio/webm",
}


def build_client() -> tuple[Minio, str]:
    """환경변수에 있는 MinIO 접속정보로 client를 만든다."""

    endpoint = os.getenv("MINIO_ENDPOINT", "minio:9000")
    access_key = os.getenv("MINIO_ACCESS_KEY", "")
    secret_key = os.getenv("MINIO_SECRET_KEY", "")
    bucket = os.getenv("MINIO_BUCKET", "stt-audio")
    secure = os.getenv("MINIO_SECURE", "false").lower() in {"1", "true", "yes"}

    if not access_key or not secret_key or not bucket:
        raise RuntimeError("MINIO_ACCESS_KEY, MINIO_SECRET_KEY, MINIO_BUCKET이 필요합니다.")

    return (
        Minio(
            endpoint,
            access_key=access_key,
            secret_key=secret_key,
            secure=secure,
        ),
        bucket,
    )


def seed() -> int:
    """샘플 파일을 같은 object key로 업로드해 여러 번 실행 가능하게 한다."""

    client, bucket = build_client()
    if not client.bucket_exists(bucket):
        client.make_bucket(bucket)

    sample_files = sorted(
        path
        for path in SAMPLES_DIR.rglob("*")
        if path.is_file() and path.suffix.lower() in SUPPORTED_EXTENSIONS
    )
    if not sample_files:
        LOGGER.warning("업로드할 예시 오디오 파일이 없습니다.")
        return 0

    for sample_file in sample_files:
        relative_path = sample_file.relative_to(SAMPLES_DIR).as_posix()
        object_key = f"samples/{relative_path}"
        content_type = CONTENT_TYPES.get(sample_file.suffix.lower()) or mimetypes.guess_type(
            sample_file.name
        )[0] or "application/octet-stream"
        client.fput_object(
            bucket,
            object_key,
            str(sample_file),
            content_type=content_type,
        )

    LOGGER.info("예시 오디오 %d개를 MinIO에 업로드했습니다.", len(sample_files))
    return len(sample_files)


if __name__ == "__main__":
    logging.basicConfig(level=logging.INFO, format="%(levelname)s %(message)s")
    seed()
