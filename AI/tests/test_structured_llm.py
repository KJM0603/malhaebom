"""StructuredLlmExecutor의 JSON 검증·timeout·재시도 테스트."""

import asyncio
import logging
from collections.abc import Awaitable, Callable

from pydantic import BaseModel
import pytest

from app.errors import (
    EvaluationInputError,
    EvaluationInvalidResponseError,
    EvaluationProviderError,
    EvaluationRetryExhaustedError,
    EvaluationTimeoutError,
)
from app.services.structured_llm import StructuredLlmExecutor


class SampleResult(BaseModel):
    value: int


class ResponseSequence:
    """호출 순서대로 문자열 또는 오류를 반환한다."""

    def __init__(self, values: list[str | Exception]) -> None:
        self.values = list(values)
        self.call_count = 0

    async def __call__(self) -> str:
        value = self.values[self.call_count]
        self.call_count += 1
        if isinstance(value, Exception):
            raise value
        return value


def _executor(
    *,
    max_attempts: int = 3,
    attempt_timeout: float = 0.1,
    total_timeout: float = 1.0,
    delays: list[float] | None = None,
) -> StructuredLlmExecutor:
    async def fake_sleep(delay: float) -> None:
        if delays is not None:
            delays.append(delay)

    return StructuredLlmExecutor(
        attempt_timeout_seconds=attempt_timeout,
        total_timeout_seconds=total_timeout,
        max_attempts=max_attempts,
        retry_base_delay_seconds=0.2,
        sleeper=fake_sleep,
    )


def _run(
    executor: StructuredLlmExecutor,
    operation: Callable[[], Awaitable[str]],
    validator=None,
) -> SampleResult:
    return asyncio.run(
        executor.execute(
            operation=operation,
            result_schema=SampleResult,
            semantic_validator=validator,
            operation_name="sample_evaluation",
        )
    )


def test_executor_returns_first_valid_result() -> None:
    """첫 응답이 유효하면 재시도 없이 파싱된 모델을 반환한다."""

    operation = ResponseSequence(['{"value": 1}'])

    result = _run(_executor(), operation)

    assert result.value == 1
    assert operation.call_count == 1


def test_executor_retries_invalid_json_then_succeeds() -> None:
    """깨진 JSON 다음의 정상 응답을 같은 계약으로 검증한다."""

    delays: list[float] = []
    operation = ResponseSequence(["not-json", '{"value": 2}'])

    result = _run(_executor(delays=delays), operation)

    assert result.value == 2
    assert operation.call_count == 2
    assert delays == [0.2]


def test_executor_retries_schema_failure_with_exponential_backoff() -> None:
    """스키마 오류마다 설정된 지수 backoff 뒤 다시 호출한다."""

    delays: list[float] = []
    operation = ResponseSequence(
        ['{"missing": 1}', '{"value": "wrong"}', '{"value": 3}']
    )

    result = _run(_executor(delays=delays), operation)

    assert result.value == 3
    assert delays == [0.2, 0.4]


def test_executor_retries_semantic_validation_failure() -> None:
    """JSON 모양이 맞아도 의미 검증 실패 시 새 응답을 요청한다."""

    operation = ResponseSequence(['{"value": -1}', '{"value": 4}'])

    def validate(result: SampleResult) -> None:
        if result.value < 0:
            raise EvaluationInvalidResponseError()

    result = _run(_executor(), operation, validate)

    assert result.value == 4
    assert operation.call_count == 2


def test_executor_retries_attempt_timeout_then_succeeds() -> None:
    """시도별 timeout 뒤 다음 호출이 정상이라면 결과를 반환한다."""

    call_count = 0

    async def operation() -> str:
        nonlocal call_count
        call_count += 1
        if call_count == 1:
            await asyncio.sleep(0.05)
        return '{"value": 5}'

    result = _run(
        _executor(attempt_timeout=0.001),
        operation,
    )

    assert result.value == 5
    assert call_count == 2


def test_executor_raises_retry_exhausted_without_raw_response() -> None:
    """최대 시도까지 실패하면 원문을 노출하지 않는 고정 오류를 반환한다."""

    secret_response = "student-private-transcript"
    operation = ResponseSequence([secret_response, secret_response])

    with pytest.raises(EvaluationRetryExhaustedError) as raised:
        _run(_executor(max_attempts=2), operation)

    assert raised.value.last_error_code == "INVALID_LLM_RESPONSE"
    assert secret_response not in str(raised.value)
    assert operation.call_count == 2


def test_attempt_failure_log_has_cause_without_raw_response(caplog) -> None:
    """시도 실패 로그에 실패 사유는 남기고 응답 원문은 노출하지 않는다."""

    secret_response = "student-private-transcript"
    operation = ResponseSequence([secret_response, secret_response])

    with caplog.at_level(
        logging.WARNING, logger="app.services.structured_llm"
    ), pytest.raises(EvaluationRetryExhaustedError):
        _run(_executor(max_attempts=2), operation)

    assert "detail=" in caplog.text
    assert "ValidationError" in caplog.text
    assert secret_response not in caplog.text


def test_attempt_failure_log_has_semantic_failure_reason(caplog) -> None:
    """의미 검증 실패 메시지가 로그 detail에 그대로 남는다."""

    operation = ResponseSequence(['{"value": -1}', '{"value": -1}'])

    def validate(result: SampleResult) -> None:
        if result.value < 0:
            raise EvaluationInvalidResponseError(
                "evidence transcript indexes must be unique"
            )

    with caplog.at_level(
        logging.WARNING, logger="app.services.structured_llm"
    ), pytest.raises(EvaluationRetryExhaustedError):
        _run(_executor(max_attempts=2), operation, validate)

    assert "evidence transcript indexes must be unique" in caplog.text


def test_executor_does_not_retry_non_retryable_error() -> None:
    """입력·인증 오류처럼 재시도로 해결되지 않는 오류는 즉시 반환한다."""

    operation = ResponseSequence([EvaluationInputError()])

    with pytest.raises(EvaluationInputError):
        _run(_executor(), operation)

    assert operation.call_count == 1


def test_executor_retries_retryable_provider_error() -> None:
    """일시적인 provider 오류는 새 호출로 복구할 수 있다."""

    operation = ResponseSequence(
        [
            EvaluationProviderError(retryable=True, status_code=503),
            '{"value": 6}',
        ]
    )

    result = _run(_executor(), operation)

    assert result.value == 6


def test_executor_enforces_total_timeout() -> None:
    """시도와 backoff를 포함한 전체 실행 시간을 제한한다."""

    async def slow_operation() -> str:
        await asyncio.sleep(0.05)
        return '{"value": 7}'

    with pytest.raises(EvaluationTimeoutError, match="전체 평가"):
        _run(
            _executor(
                attempt_timeout=1.0,
                total_timeout=0.001,
            ),
            slow_operation,
        )
