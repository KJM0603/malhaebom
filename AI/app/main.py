"""FastAPI application factory and common error contract."""

import logging
from uuid import uuid4
from contextlib import asynccontextmanager

from fastapi import FastAPI, HTTPException, Request
from fastapi.exceptions import RequestValidationError
from fastapi.responses import JSONResponse
from prometheus_fastapi_instrumentator import Instrumentator

from app.api.health import router as health_router
from app.api.debate_contexts import router as debate_contexts_router
from app.api.jobs import router as jobs_router
from app.api.recorder import router as recorder_router
from app.clients.gms_evaluation import GmsEvaluationLlmClient
from app.core.config import get_settings
from app.errors import DebateContextError, TranscriptionError
from app.mq.consumer import EvaluationQueueConsumer
from app.services.growth_feedback import GrowthFeedbackService
from app.services.individual_evaluation import IndividualEvaluationService
from app.services.recorder import LiveKitRoomAdapter, RecorderManager
from app.services.recording_jobs import RecordingJobCoordinator
from app.services.structured_llm import StructuredLlmExecutor
from app.services.team_evaluation import TeamEvaluationService
from app.stores.debate_context import debate_context_store


def error_response(
    request: Request,
    *,
    status_code: int,
    code: str,
    message: str,
    details: list[dict[str, str | None]] | None = None,
) -> JSONResponse:
    """Build the common error envelope."""

    return JSONResponse(
        status_code=status_code,
        content={
            "success": False,
            "data": None,
            "error": {
                "code": code,
                "message": message,
                "details": details or [],
            },
            "requestId": request.state.request_id,
        },
    )


def _configure_logging(level_name: str) -> None:
    """app 로거의 INFO 이상이 컨테이너 로그로 나가도록 root를 설정한다.

    uvicorn 로거는 자체 handler를 가지므로 영향을 받지 않는다. root에
    이미 handler가 있으면(basicConfig 규약) 아무것도 바꾸지 않는다.
    """

    level = getattr(logging, level_name.upper(), logging.INFO)
    logging.basicConfig(
        level=level,
        format="%(asctime)s %(levelname)s %(name)s %(message)s",
    )


def create_app() -> FastAPI:
    """Create the AI service application."""

    settings = get_settings()
    _configure_logging(settings.log_level)
    @asynccontextmanager
    async def lifespan(app: FastAPI):
        app.state.recording_jobs = RecordingJobCoordinator(
            settings, context_store=debate_context_store
        )
        app.state.recorder_manager = RecorderManager(
            settings,
            room_factory=lambda on_audio, on_track_lost: LiveKitRoomAdapter(
                on_audio,
                on_track_lost,
                url=settings.livekit_recorder_url,
            ),
            recording_jobs=app.state.recording_jobs,
            context_store=debate_context_store,
        )
        llm_client = GmsEvaluationLlmClient(settings)
        llm_executor = StructuredLlmExecutor.from_settings(settings)
        app.state.evaluation_consumer = EvaluationQueueConsumer(
            settings,
            team_service=TeamEvaluationService(llm_client, llm_executor),
            individual_service=IndividualEvaluationService(
                llm_client, llm_executor
            ),
            growth_service=GrowthFeedbackService(llm_client, llm_executor),
        )
        app.state.evaluation_consumer.start()
        yield
        await app.state.evaluation_consumer.close()
        await app.state.recorder_manager.close()

    application = FastAPI(
        title="MalhaeBom AI Internal API",
        description=(
            "Backend-AI contract with asynchronous GMS Whisper transcription "
            "and structured team/individual evaluation."
        ),
        version=settings.version,
        lifespan=lifespan,
    )

    @application.middleware("http")
    async def add_request_id(request: Request, call_next):
        request.state.request_id = request.headers.get("X-Request-ID", str(uuid4()))
        response = await call_next(request)
        response.headers["X-Request-ID"] = request.state.request_id
        return response

    @application.exception_handler(RequestValidationError)
    async def handle_validation_error(
        request: Request,
        exc: RequestValidationError,
    ) -> JSONResponse:
        details = [
            {
                "field": ".".join(str(part) for part in error["loc"][1:]),
                "reason": error["msg"],
            }
            for error in exc.errors()
        ]
        return error_response(
            request,
            status_code=422,
            code="VALIDATION_ERROR",
            message="요청 값이 올바르지 않습니다.",
            details=details,
        )

    @application.exception_handler(TranscriptionError)
    async def handle_transcription_error(
        request: Request,
        exc: TranscriptionError,
    ) -> JSONResponse:
        """전사 오류의 안전한 코드와 메시지만 공통 envelope로 반환한다."""

        return error_response(
            request,
            status_code=exc.status_code,
            code=exc.code,
            message=exc.message,
        )

    @application.exception_handler(DebateContextError)
    async def handle_debate_context_error(
        request: Request,
        exc: DebateContextError,
    ) -> JSONResponse:
        return error_response(
            request,
            status_code=exc.status_code,
            code=exc.code,
            message=exc.message,
        )

    @application.exception_handler(HTTPException)
    async def handle_http_error(
        request: Request,
        exc: HTTPException,
    ) -> JSONResponse:
        code = "JOB_NOT_FOUND" if exc.status_code == 404 else "INVALID_REQUEST"
        return error_response(
            request,
            status_code=exc.status_code,
            code=code,
            message=str(exc.detail),
        )

    @application.get("/", tags=["health"])
    async def root() -> dict[str, str]:
        return {"message": "MalhaeBom AI Internal API is running."}

    application.include_router(health_router)
    application.include_router(debate_contexts_router, prefix=settings.api_prefix)
    application.include_router(jobs_router, prefix=settings.api_prefix)
    application.include_router(recorder_router, prefix=settings.api_prefix)

    # Prometheus가 endpoint별 요청 수·지연을 수집할 수 있도록 /metrics를 노출한다.
    Instrumentator(excluded_handlers=["/metrics"]).instrument(application).expose(
        application, endpoint="/metrics", include_in_schema=False
    )
    return application


app = create_app()
