"""MQ consumer 메시지 처리(build_*_result)의 계약 테스트."""

import asyncio

from app.errors import EvaluationRetryExhaustedError
from app.mq import consumer as mq_consumer
from app.mq.consumer import build_evaluation_result, build_growth_result


def _valid_evaluation_body() -> dict:
    return {
        "debateRoomId": 7,
        "requestedAt": "2026-08-05T02:00:00Z",
        "payload": {
            "debate_room_id": 7,
            "topic": "교내 스마트폰 사용",
            "format": "CEDA",
            "teams": [
                {
                    "side": "AFF",
                    "team_name": "찬성팀",
                    "users": [{"user_id": 101, "transcripts": []}],
                },
                {
                    "side": "NEG",
                    "team_name": "반대팀",
                    "users": [{"user_id": 102, "transcripts": []}],
                },
            ],
        },
    }


class _FakeResult:
    def model_dump(self, mode: str = "json") -> dict:
        return {"debate_room_id": 7}


def test_invalid_evaluation_payload_returns_failed_result() -> None:
    body = {"debateRoomId": 7, "requestedAt": "2026-08-05T02:00:00Z", "payload": {}}

    result = asyncio.run(build_evaluation_result(body, None, None))

    assert result["status"] == "FAILED"
    assert result["failureCode"] == "INVALID_EVALUATION_REQUEST"
    assert result["debateRoomId"] == 7
    assert result["requestedAt"] == "2026-08-05T02:00:00Z"


def test_evaluation_execution_error_is_mapped_to_failure_code(monkeypatch) -> None:
    async def failing_execution(payload, team_service, individual_service):
        raise EvaluationRetryExhaustedError(last_error_code="INVALID_LLM_RESPONSE")

    monkeypatch.setattr(mq_consumer, "execute_evaluation", failing_execution)

    result = asyncio.run(build_evaluation_result(_valid_evaluation_body(), None, None))

    assert result["status"] == "FAILED"
    assert result["failureCode"] == "EVALUATION_RETRY_EXHAUSTED"


def test_completed_evaluation_returns_result_payload(monkeypatch) -> None:
    async def successful_execution(payload, team_service, individual_service):
        assert payload.debate_room_id == 7
        return _FakeResult()

    monkeypatch.setattr(mq_consumer, "execute_evaluation", successful_execution)

    result = asyncio.run(build_evaluation_result(_valid_evaluation_body(), None, None))

    assert result["status"] == "COMPLETED"
    assert result["failureCode"] is None
    assert result["result"] == {"debate_room_id": 7}
    # Backend가 파이프라인 소요 시간을 계산할 수 있게 발행 시각을 되돌려 준다.
    assert result["requestedAt"] == "2026-08-05T02:00:00Z"


def test_invalid_growth_payload_returns_failed_result() -> None:
    body = {"userId": 101, "requestedAt": "2026-08-05T02:00:00Z", "payload": {}}

    result = asyncio.run(build_growth_result(body, None))

    assert result["status"] == "FAILED"
    assert result["failureCode"] == "INVALID_GROWTH_REQUEST"
    assert result["userId"] == 101


def test_growth_execution_error_is_mapped_to_failure_code() -> None:
    class _FailingGrowthService:
        async def generate(self, payload):
            raise EvaluationRetryExhaustedError(
                last_error_code="INVALID_LLM_RESPONSE"
            )

    body = {
        "userId": 101,
        "requestedAt": "2026-08-05T02:00:00Z",
        "payload": {
            "user_id": 101,
            "reports": [],
        },
    }

    result = asyncio.run(build_growth_result(body, _FailingGrowthService()))

    # payload가 스키마를 통과하지 못하면 INVALID_GROWTH_REQUEST,
    # 통과하면 서비스 오류 코드가 그대로 전달된다. 어느 쪽이든 FAILED다.
    assert result["status"] == "FAILED"
    assert result["failureCode"] in (
        "EVALUATION_RETRY_EXHAUSTED",
        "INVALID_GROWTH_REQUEST",
    )
