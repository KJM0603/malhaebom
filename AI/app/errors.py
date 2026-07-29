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
