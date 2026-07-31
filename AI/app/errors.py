"""전사 API에서 안전하게 반환할 수 있는 애플리케이션 오류."""


class TranscriptionError(Exception):
    """오류 코드·메시지·HTTP 상태를 함께 보관하는 전사 오류."""

    def __init__(self, *, code: str, message: str, status_code: int) -> None:
        self.code = code
        self.message = message
        self.status_code = status_code
        super().__init__(message)


class DebateContextError(Exception):
    """토론 컨텍스트 생성·조회·발언 갱신 오류."""

    def __init__(self, *, code: str, message: str, status_code: int) -> None:
        self.code = code
        self.message = message
        self.status_code = status_code
        super().__init__(message)


class EvaluationExecutionError(Exception):
    """평가 실행 중 안전하게 분류할 수 있는 공통 오류."""

    def __init__(
        self,
        *,
        code: str,
        message: str,
        retryable: bool,
    ) -> None:
        self.code = code
        self.message = message
        self.retryable = retryable
        super().__init__(message)


class EvaluationTimeoutError(EvaluationExecutionError):
    """평가 모델의 시도별 또는 전체 제한 시간이 초과됐다."""

    def __init__(self, message: str = "평가 모델 응답 시간이 초과되었습니다.") -> None:
        super().__init__(
            code="EVALUATION_TIMEOUT",
            message=message,
            retryable=True,
        )


class EvaluationInvalidResponseError(EvaluationExecutionError):
    """평가 모델 응답이 JSON·스키마·의미 검증을 통과하지 못했다."""

    def __init__(
        self,
        message: str = "평가 모델 응답 형식이 올바르지 않습니다.",
    ) -> None:
        super().__init__(
            code="INVALID_LLM_RESPONSE",
            message=message,
            retryable=True,
        )


class EvaluationProviderError(EvaluationExecutionError):
    """평가 provider 호출이 HTTP 또는 전송 계층에서 실패했다."""

    def __init__(
        self,
        *,
        retryable: bool,
        status_code: int | None = None,
    ) -> None:
        self.status_code = status_code
        super().__init__(
            code="EVALUATION_PROVIDER_ERROR",
            message="평가 모델 호출에 실패했습니다.",
            retryable=retryable,
        )


class EvaluationRefusalError(EvaluationExecutionError):
    """평가 요청이 provider 안전 정책에 의해 거절됐다."""

    def __init__(self) -> None:
        super().__init__(
            code="EVALUATION_REFUSED",
            message="평가 모델이 요청 처리를 거절했습니다.",
            retryable=False,
        )


class EvaluationInputError(EvaluationExecutionError):
    """재시도로 해결할 수 없는 평가 입력 오류."""

    def __init__(self, message: str = "평가 입력이 올바르지 않습니다.") -> None:
        super().__init__(
            code="INVALID_EVALUATION_INPUT",
            message=message,
            retryable=False,
        )


class EvaluationRetryExhaustedError(EvaluationExecutionError):
    """재시도 가능한 오류가 최대 시도 횟수까지 반복됐다."""

    def __init__(self, *, last_error_code: str) -> None:
        self.last_error_code = last_error_code
        super().__init__(
            code="EVALUATION_RETRY_EXHAUSTED",
            message="평가 생성 재시도 횟수를 초과했습니다.",
            retryable=False,
        )
