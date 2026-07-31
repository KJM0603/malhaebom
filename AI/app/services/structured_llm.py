"""고정 JSON LLM 호출의 timeout·검증·재시도를 공통 처리한다."""

from __future__ import annotations

import asyncio
from collections.abc import Awaitable, Callable
import logging
from typing import TypeVar

from pydantic import BaseModel, ValidationError

from app.core.config import Settings
from app.errors import (
    EvaluationExecutionError,
    EvaluationInvalidResponseError,
    EvaluationProviderError,
    EvaluationRetryExhaustedError,
    EvaluationTimeoutError,
)


logger = logging.getLogger(__name__)

T = TypeVar("T", bound=BaseModel)
RawLlmOperation = Callable[[], Awaitable[str]]
SemanticValidator = Callable[[T], None]
Sleeper = Callable[[float], Awaitable[None]]


class StructuredLlmExecutor:
    """검증된 구조화 결과 또는 안전하게 분류된 오류만 반환한다."""

    def __init__(
        self,
        *,
        attempt_timeout_seconds: float,
        total_timeout_seconds: float,
        max_attempts: int,
        retry_base_delay_seconds: float,
        sleeper: Sleeper = asyncio.sleep,
    ) -> None:
        if attempt_timeout_seconds <= 0:
            raise ValueError("attempt_timeout_seconds must be positive")
        if total_timeout_seconds <= 0:
            raise ValueError("total_timeout_seconds must be positive")
        if not 1 <= max_attempts <= 5:
            raise ValueError("max_attempts must be between 1 and 5")
        if retry_base_delay_seconds < 0:
            raise ValueError("retry_base_delay_seconds must not be negative")

        self._attempt_timeout_seconds = attempt_timeout_seconds
        self._total_timeout_seconds = total_timeout_seconds
        self._max_attempts = max_attempts
        self._retry_base_delay_seconds = retry_base_delay_seconds
        self._sleeper = sleeper

    @classmethod
    def from_settings(cls, settings: Settings) -> StructuredLlmExecutor:
        """애플리케이션 설정으로 공통 실행기를 생성한다."""

        return cls(
            attempt_timeout_seconds=(
                settings.evaluation_attempt_timeout_seconds
            ),
            total_timeout_seconds=settings.evaluation_total_timeout_seconds,
            max_attempts=settings.evaluation_max_attempts,
            retry_base_delay_seconds=(
                settings.evaluation_retry_base_delay_seconds
            ),
        )

    async def execute(
        self,
        *,
        operation: RawLlmOperation,
        result_schema: type[T],
        semantic_validator: SemanticValidator[T] | None,
        operation_name: str,
    ) -> T:
        """전체 제한 시간 안에서 호출·파싱·의미 검증을 재시도한다."""

        try:
            return await asyncio.wait_for(
                self._execute_with_retries(
                    operation=operation,
                    result_schema=result_schema,
                    semantic_validator=semantic_validator,
                    operation_name=operation_name,
                ),
                timeout=self._total_timeout_seconds,
            )
        except TimeoutError as exc:
            logger.warning(
                "structured LLM total timeout operation=%s",
                operation_name,
            )
            raise EvaluationTimeoutError(
                "전체 평가 처리 시간이 초과되었습니다."
            ) from exc

    async def _execute_with_retries(
        self,
        *,
        operation: RawLlmOperation,
        result_schema: type[T],
        semantic_validator: SemanticValidator[T] | None,
        operation_name: str,
    ) -> T:
        last_error: EvaluationExecutionError | None = None

        for attempt in range(1, self._max_attempts + 1):
            try:
                result = await self._execute_once(
                    operation=operation,
                    result_schema=result_schema,
                    semantic_validator=semantic_validator,
                )
            except EvaluationExecutionError as exc:
                last_error = exc
                should_retry = exc.retryable and attempt < self._max_attempts
                logger.warning(
                    "structured LLM attempt failed "
                    "operation=%s attempt=%d max_attempts=%d "
                    "error_code=%s retrying=%s",
                    operation_name,
                    attempt,
                    self._max_attempts,
                    exc.code,
                    should_retry,
                )
                if not exc.retryable:
                    raise
                if not should_retry:
                    raise EvaluationRetryExhaustedError(
                        last_error_code=exc.code
                    ) from exc
                delay = self._retry_base_delay_seconds * (2 ** (attempt - 1))
                await self._sleeper(delay)
            else:
                return result

        # max_attempts는 1 이상이므로 정상적으로는 도달하지 않는다.
        raise EvaluationRetryExhaustedError(
            last_error_code=(
                last_error.code if last_error else "UNKNOWN_EVALUATION_ERROR"
            )
        )

    async def _execute_once(
        self,
        *,
        operation: RawLlmOperation,
        result_schema: type[T],
        semantic_validator: SemanticValidator[T] | None,
    ) -> T:
        try:
            raw_response = await asyncio.wait_for(
                operation(),
                timeout=self._attempt_timeout_seconds,
            )
        except TimeoutError as exc:
            raise EvaluationTimeoutError() from exc
        except EvaluationExecutionError:
            raise
        except Exception as exc:
            raise EvaluationProviderError(retryable=False) from exc

        if not isinstance(raw_response, str) or not raw_response.strip():
            raise EvaluationInvalidResponseError()

        try:
            result = result_schema.model_validate_json(raw_response)
        except (ValidationError, ValueError) as exc:
            raise EvaluationInvalidResponseError() from exc

        if semantic_validator is not None:
            try:
                semantic_validator(result)
            except EvaluationExecutionError:
                raise
            except Exception as exc:
                raise EvaluationInvalidResponseError() from exc
        return result
