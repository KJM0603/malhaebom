"""GMS Chat Completions 평가 client 단위 테스트."""

from __future__ import annotations

import asyncio
import json

import httpx
import pytest

from app.clients.gms_evaluation import GmsEvaluationLlmClient
from app.core.config import Settings
from app.errors import (
    EvaluationInvalidResponseError,
    EvaluationProviderError,
    EvaluationRefusalError,
    EvaluationTimeoutError,
)


def evaluation_settings(**overrides: object) -> Settings:
    values: dict[str, object] = {
        "gms_key": "test-gms-key",
        "gms_evaluation_url": "https://gms.example/v1/chat/completions",
    }
    values.update(overrides)
    return Settings(**values)


def completion_response(
    content: str = '{"debate_room_id":1,"team_reports":[]}',
    *,
    finish_reason: str = "stop",
    refusal: str | None = None,
) -> httpx.Response:
    return httpx.Response(
        200,
        json={
            "choices": [
                {
                    "message": {
                        "role": "assistant",
                        "content": content,
                        "refusal": refusal,
                    },
                    "finish_reason": finish_reason,
                }
            ]
        },
    )


def test_team_request_uses_gms_auth_and_strict_schema() -> None:
    """팀 평가는 키를 노출하지 않고 고정 모델·strict schema로 호출한다."""

    captured: dict[str, object] = {}

    def handler(request: httpx.Request) -> httpx.Response:
        captured["url"] = str(request.url)
        captured["authorization"] = request.headers["Authorization"]
        captured["body"] = json.loads(request.content)
        return completion_response()

    client = GmsEvaluationLlmClient(
        evaluation_settings(),
        transport=httpx.MockTransport(handler),
    )

    result = asyncio.run(
        client.generate_team_evaluation(
            system_prompt="system rules",
            user_prompt="debate input",
        )
    )

    assert result == '{"debate_room_id":1,"team_reports":[]}'
    assert captured["url"] == "https://gms.example/v1/chat/completions"
    assert captured["authorization"] == "Bearer test-gms-key"
    body = captured["body"]
    assert isinstance(body, dict)
    assert body["model"] == "gpt-5.4-nano"
    assert body["messages"] == [
        {"role": "developer", "content": "system rules"},
        {"role": "user", "content": "debate input"},
    ]
    assert body["response_format"]["json_schema"]["strict"] is True
    assert body["response_format"]["json_schema"]["name"] == "team_evaluation"
    assert body["max_completion_tokens"] == 8192
    assert body["store"] is False
    # 기본값에서는 reasoning_effort를 보내지 않아 기존 모델 동작이 유지된다.
    assert "reasoning_effort" not in body


def test_reasoning_effort_is_sent_only_when_configured() -> None:
    """추론형 모델용 reasoning_effort는 설정했을 때만 요청에 포함된다.

    gpt-5-nano는 기본 설정에서 completion 예산 8192를 전부 내부 추론에
    소모해(finish_reason=length, content 없음) 평가가 항상 실패했다.
    """

    captured: dict[str, object] = {}

    def handler(request: httpx.Request) -> httpx.Response:
        captured["body"] = json.loads(request.content)
        return completion_response()

    client = GmsEvaluationLlmClient(
        evaluation_settings(gms_evaluation_reasoning_effort="minimal"),
        transport=httpx.MockTransport(handler),
    )

    asyncio.run(
        client.generate_team_evaluation(
            system_prompt="system rules",
            user_prompt="debate input",
        )
    )

    body = captured["body"]
    assert isinstance(body, dict)
    assert body["reasoning_effort"] == "minimal"


def test_gms_request_and_response_preserve_utf8_korean_text() -> None:
    """GMS 요청 프롬프트와 응답 JSON 문자열의 한글을 그대로 보존한다."""

    captured: dict[str, object] = {}
    response_content = '{"strategy_summary":"근거를 연결해 주장을 전개했습니다."}'

    def handler(request: httpx.Request) -> httpx.Response:
        assert request.headers["Content-Type"].startswith("application/json")
        captured["body"] = json.loads(request.content.decode("utf-8"))
        return completion_response(response_content)

    client = GmsEvaluationLlmClient(
        evaluation_settings(),
        transport=httpx.MockTransport(handler),
    )

    result = asyncio.run(
        client.generate_team_evaluation(
            system_prompt="한국어로 근거 기반 평가를 작성하세요.",
            user_prompt="찬성팀 발언: 스마트폰은 유용한 학습 도구입니다.",
        )
    )

    body = captured["body"]
    assert isinstance(body, dict)
    assert body["messages"] == [
        {
            "role": "developer",
            "content": "한국어로 근거 기반 평가를 작성하세요.",
        },
        {
            "role": "user",
            "content": "찬성팀 발언: 스마트폰은 유용한 학습 도구입니다.",
        },
    ]
    assert result == response_content


def test_individual_request_uses_individual_schema() -> None:
    """개인 평가는 개인 결과 전용 schema 이름을 사용한다."""

    captured: dict[str, object] = {}

    def handler(request: httpx.Request) -> httpx.Response:
        captured.update(json.loads(request.content))
        return completion_response('{"user_id":1,"criteria":[]}')

    client = GmsEvaluationLlmClient(
        evaluation_settings(),
        transport=httpx.MockTransport(handler),
    )

    asyncio.run(
        client.generate_individual_evaluation(
            system_prompt="rules",
            user_prompt="one student",
        )
    )

    response_format = captured["response_format"]
    assert isinstance(response_format, dict)
    assert response_format["json_schema"]["name"] == "individual_evaluation"


def test_growth_request_uses_growth_narrative_schema() -> None:
    """누적 피드백은 계산 결과가 아닌 표현 전용 strict schema를 사용한다."""

    captured: dict[str, object] = {}

    def handler(request: httpx.Request) -> httpx.Response:
        captured.update(json.loads(request.content))
        return completion_response('{"headline":"최근 관찰"}')

    client = GmsEvaluationLlmClient(
        evaluation_settings(),
        transport=httpx.MockTransport(handler),
    )

    asyncio.run(
        client.generate_growth_feedback(
            system_prompt="계산 결과를 바꾸지 마세요.",
            user_prompt='{"status":"ready"}',
        )
    )

    response_format = captured["response_format"]
    assert isinstance(response_format, dict)
    assert (
        response_format["json_schema"]["name"]
        == "individual_growth_feedback"
    )
    assert response_format["json_schema"]["strict"] is True


@pytest.mark.parametrize(
    ("status_code", "retryable"),
    [(400, False), (401, False), (429, True), (500, True), (503, True)],
)
def test_http_error_exposes_only_status_and_retryability(
    status_code: int,
    retryable: bool,
) -> None:
    """provider 오류 body 대신 상태 코드와 재시도 가능 여부만 전달한다."""

    def handler(_request: httpx.Request) -> httpx.Response:
        return httpx.Response(status_code, text="sensitive provider body")

    client = GmsEvaluationLlmClient(
        evaluation_settings(),
        transport=httpx.MockTransport(handler),
    )

    with pytest.raises(EvaluationProviderError) as error:
        asyncio.run(
            client.generate_team_evaluation(
                system_prompt="rules",
                user_prompt="input",
            )
        )

    assert error.value.status_code == status_code
    assert error.value.retryable is retryable
    assert "sensitive" not in str(error.value)


def test_timeout_maps_to_retryable_evaluation_timeout() -> None:
    """HTTP timeout은 공통 평가 timeout 오류로 변환한다."""

    def handler(request: httpx.Request) -> httpx.Response:
        raise httpx.ReadTimeout("provider timeout", request=request)

    client = GmsEvaluationLlmClient(
        evaluation_settings(),
        transport=httpx.MockTransport(handler),
    )

    with pytest.raises(EvaluationTimeoutError) as error:
        asyncio.run(
            client.generate_team_evaluation(
                system_prompt="rules",
                user_prompt="input",
            )
        )

    assert error.value.retryable is True


@pytest.mark.parametrize(
    "response",
    [
        httpx.Response(200, text="not-json"),
        httpx.Response(200, json={}),
        completion_response("", finish_reason="stop"),
        completion_response("{}", finish_reason="length"),
    ],
)
def test_malformed_or_incomplete_completion_is_rejected(
    response: httpx.Response,
) -> None:
    """빈 응답·잘린 응답·잘못된 envelope은 저장 가능한 결과가 아니다."""

    client = GmsEvaluationLlmClient(
        evaluation_settings(),
        transport=httpx.MockTransport(lambda _request: response),
    )

    with pytest.raises(EvaluationInvalidResponseError):
        asyncio.run(
            client.generate_team_evaluation(
                system_prompt="rules",
                user_prompt="input",
            )
        )


def test_refusal_is_non_retryable() -> None:
    """명시적 provider refusal은 같은 입력으로 자동 재시도하지 않는다."""

    client = GmsEvaluationLlmClient(
        evaluation_settings(),
        transport=httpx.MockTransport(
            lambda _request: completion_response(
                "",
                refusal="cannot comply",
            )
        ),
    )

    with pytest.raises(EvaluationRefusalError) as error:
        asyncio.run(
            client.generate_team_evaluation(
                system_prompt="rules",
                user_prompt="input",
            )
        )

    assert error.value.retryable is False


def test_missing_key_fails_before_http_request() -> None:
    """키가 없으면 provider를 호출하지 않고 비재시도 오류를 낸다."""

    called = False

    def handler(_request: httpx.Request) -> httpx.Response:
        nonlocal called
        called = True
        return completion_response()

    client = GmsEvaluationLlmClient(
        evaluation_settings(gms_key=None),
        transport=httpx.MockTransport(handler),
    )

    with pytest.raises(EvaluationProviderError) as error:
        asyncio.run(
            client.generate_team_evaluation(
                system_prompt="rules",
                user_prompt="input",
            )
        )

    assert error.value.retryable is False
    assert called is False
