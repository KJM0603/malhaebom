"""토론 분석 AI 서버의 FastAPI 진입점."""

from fastapi import FastAPI, Request
from fastapi.responses import JSONResponse

from app.api.transcriptions import router as transcription_router
from app.errors import TranscriptionError


app = FastAPI(
    title="Debate Analysis AI API",
    description="AI-based debate analysis and GMS Whisper transcription service.",
    version="0.1.0",
)


@app.exception_handler(TranscriptionError)
async def transcription_error_handler(
    _request: Request,
    exc: TranscriptionError,
) -> JSONResponse:
    """provider의 상세 응답과 비밀정보를 숨긴 공통 오류 형식을 반환한다."""

    return JSONResponse(
        status_code=exc.status_code,
        content={
            "error": {
                "code": exc.code,
                "message": exc.message,
            }
        },
    )


@app.get("/", tags=["health"])
async def root() -> dict[str, str]:
    """사람이 확인하기 쉬운 서버 실행 상태를 반환한다."""
    return {"message": "Debate Analysis AI API is running."}


@app.get("/health", tags=["health"])
async def health_check() -> dict[str, str]:
    """모델이나 GMS를 호출하지 않고 서버 생존 상태만 반환한다."""
    return {"status": "ok"}


# Backend나 다른 내부 호출자가 사용할 수 있도록 전사 API를 internal prefix 아래에 등록한다.
app.include_router(transcription_router, prefix="/internal/ai/v1")


if __name__ == "__main__":
    import uvicorn

    uvicorn.run(app, host="0.0.0.0", port=8000)
