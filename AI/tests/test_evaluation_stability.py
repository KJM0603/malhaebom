"""AI-013 평가 오류와 안정성 설정 계약 테스트."""

import pytest
from pydantic import ValidationError

from app.core.config import Settings
from app.errors import (
    EvaluationInputError,
    EvaluationInvalidResponseError,
    EvaluationProviderError,
    EvaluationRefusalError,
    EvaluationRetryExhaustedError,
    EvaluationTimeoutError,
)


def test_evaluation_stability_settings_have_safe_defaults() -> None:
    """평가 호출의 시도별·전체 timeout과 최대 시도 기본값을 제공한다."""

    settings = Settings()

    assert settings.evaluation_attempt_timeout_seconds == 60.0
    assert settings.evaluation_total_timeout_seconds == 300.0
    assert settings.evaluation_max_attempts == 3
    assert settings.evaluation_retry_base_delay_seconds == 0.2
    assert settings.gms_evaluation_url.endswith("/v1/chat/completions")
    assert settings.gms_evaluation_model == "gpt-5.4-nano"
    assert settings.gms_evaluation_max_completion_tokens == 8192


@pytest.mark.parametrize("max_attempts", [0, 6])
def test_evaluation_max_attempts_rejects_unsafe_values(max_attempts: int) -> None:
    """최대 시도 횟수는 1~5 범위로 제한한다."""

    with pytest.raises(ValidationError):
        Settings(evaluation_max_attempts=max_attempts)


def test_evaluation_error_retryability_is_explicit() -> None:
    """각 평가 오류가 재시도 가능 여부와 안전한 코드를 제공한다."""

    assert EvaluationTimeoutError().retryable is True
    assert EvaluationInvalidResponseError().retryable is True
    assert EvaluationProviderError(retryable=True, status_code=503).retryable is True
    assert EvaluationProviderError(retryable=False, status_code=401).retryable is False
    assert EvaluationRefusalError().retryable is False
    assert EvaluationInputError().retryable is False
    assert EvaluationRetryExhaustedError(
        last_error_code="EVALUATION_TIMEOUT"
    ).retryable is False


def test_evaluation_errors_do_not_require_provider_response_body() -> None:
    """오류 계약에는 provider 원문이나 전사문을 보관하지 않는다."""

    error = EvaluationProviderError(retryable=True, status_code=503)

    assert error.code == "EVALUATION_PROVIDER_ERROR"
    assert error.status_code == 503
    assert not hasattr(error, "response_body")
