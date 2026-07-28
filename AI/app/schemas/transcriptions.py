"""파일 전사 API의 요청·응답 schema."""

from pydantic import BaseModel


class TranscriptionResponse(BaseModel):
    """provider 응답에서 필요한 값만 추린 내부 전사 응답."""

    text: str
    language: str
    model: str
