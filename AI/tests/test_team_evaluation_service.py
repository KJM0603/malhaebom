"""mock client 기반 팀 전략 요약·평가 서비스 테스트."""

import asyncio
from copy import deepcopy
from datetime import datetime, timedelta
import json

import pytest

from app.errors import EvaluationRetryExhaustedError
from app.schemas.evaluation import EvaluationRequest
from app.services.team_evaluation import (
    TeamEvaluationService,
)
from app.services.structured_llm import StructuredLlmExecutor


class MockEvaluationClient:
    """정해진 JSON을 반환하고 호출 프롬프트를 기록한다."""

    def __init__(self, response: str | list[str]) -> None:
        self.responses = (
            list(response) if isinstance(response, list) else [response]
        )
        self.calls: list[tuple[str, str]] = []

    async def generate_team_evaluation(
        self,
        *,
        system_prompt: str,
        user_prompt: str,
    ) -> str:
        self.calls.append((system_prompt, user_prompt))
        return self.responses.pop(0)


def _executor(max_attempts: int = 1) -> StructuredLlmExecutor:
    return StructuredLlmExecutor(
        attempt_timeout_seconds=1,
        total_timeout_seconds=5,
        max_attempts=max_attempts,
        retry_base_delay_seconds=0,
    )


def _service(
    client: MockEvaluationClient,
    *,
    max_attempts: int = 1,
) -> TeamEvaluationService:
    return TeamEvaluationService(client, _executor(max_attempts))


def _request(*, empty_side: str | None = None) -> EvaluationRequest:
    start = datetime(2026, 7, 30, 10, 0, 0)

    def transcripts(side: str, transcript_id: int, content: str) -> list[dict]:
        if side == empty_side:
            return []
        return [
            {
                "transcript_id": transcript_id,
                "role": f"{side} 입론",
                "stage_order": 1 if side == "AFF" else 2,
                "content": content,
                "spoken_at": start,
                "ended_at": start + timedelta(minutes=1),
            }
        ]

    return EvaluationRequest.model_validate(
        {
            "debate_room_id": 17,
            "topic": "교실에서 일회용품 사용을 제한해야 하는가",
            "format": "modified_karl_popper_3v3",
            "teams": [
                {
                    "side": "AFF",
                    "team_name": "찬성팀",
                    "users": [
                        {
                            "user_id": 101,
                            "transcripts": transcripts(
                                "AFF",
                                11,
                                "사회적 비용을 줄이기 위해 사용을 제한해야 합니다.",
                            ),
                        }
                    ],
                },
                {
                    "side": "NEG",
                    "team_name": "반대팀",
                    "users": [
                        {
                            "user_id": 201,
                            "transcripts": transcripts(
                                "NEG",
                                21,
                                "벌점보다 교육을 먼저 시행해야 합니다.",
                            ),
                        }
                    ],
                },
            ],
        }
    )


def _criterion(transcript_index: int = 0) -> dict:
    return {
        "rating": "partial",
        "observation": "핵심 행동을 일부 수행했습니다.",
        "improvement": "주장과 근거의 연결을 더 구체적으로 설명해 보세요.",
        "evidence_feedbacks": [
            {
                "transcript_index": transcript_index,
                "observation": "대표 행동이 확인됩니다.",
                "improvement": "연결 설명을 보완해 보세요.",
                "suggested_phrase": None,
            }
        ],
    }


def _valid_payload() -> dict:
    return {
        "aff": {
            "strategy_summary": "사회적 비용을 중심으로 제한 필요성을 설명했습니다.",
            "priority_improvement": "대표 근거와 주장의 연결을 강화해 보세요.",
            **{f"t{number}": _criterion() for number in range(1, 5)},
        },
        "neg": {
            "strategy_summary": "교육을 우선하는 단계적 접근을 주장했습니다.",
            "priority_improvement": "교육 효과를 보여 주는 사례를 보완해 보세요.",
            **{f"t{number}": _criterion() for number in range(1, 5)},
        },
    }


def test_service_returns_validated_team_evaluation() -> None:
    """정상 mock 결과를 양 팀 평가 계약으로 반환한다."""

    client = MockEvaluationClient(json.dumps(_valid_payload(), ensure_ascii=False))
    result = asyncio.run(_service(client).evaluate(_request()))

    assert [report.side for report in result.team_reports] == ["AFF", "NEG"]
    assert all(len(report.criteria) == 4 for report in result.team_reports)
    assert (
        result.team_reports[0].criteria[0]
        .transcript_feedbacks[0]
        .quoted_text
        == "사회적 비용을 줄이기 위해 사용을 제한해야 합니다."
    )
    assert len(client.calls) == 1


def test_service_rejects_evidence_index_outside_team_transcripts() -> None:
    """해당 팀 발언 배열 범위를 벗어난 근거 순번을 거부한다."""

    payload = _valid_payload()
    payload["aff"]["t1"] = _criterion(transcript_index=1)
    client = MockEvaluationClient(json.dumps(payload, ensure_ascii=False))

    with pytest.raises(
        EvaluationRetryExhaustedError,
    ) as raised:
        asyncio.run(_service(client).evaluate(_request()))
    assert raised.value.last_error_code == "INVALID_LLM_RESPONSE"


def test_service_rejects_invalid_json() -> None:
    """잘못된 provider JSON을 내부 결과로 허용하지 않는다."""

    client = MockEvaluationClient("not-json")

    with pytest.raises(
        EvaluationRetryExhaustedError,
    ):
        asyncio.run(_service(client).evaluate(_request()))


def test_service_skips_client_when_both_teams_have_no_transcripts() -> None:
    """양 팀 자료가 없으면 모델을 호출하지 않고 판단 불가를 반환한다."""

    request = _request(empty_side="AFF")
    payload = request.model_dump()
    payload["teams"][1]["users"][0]["transcripts"] = []
    empty_request = EvaluationRequest.model_validate(payload)
    client = MockEvaluationClient("not-used")

    result = asyncio.run(_service(client).evaluate(empty_request))

    assert client.calls == []
    assert all(
        criterion.rating == "not_assessable"
        for report in result.team_reports
        for criterion in report.criteria
    )
    assert all(
        criterion.transcript_feedbacks == []
        for report in result.team_reports
        for criterion in report.criteria
    )


def test_service_overrides_empty_team_with_insufficient_result() -> None:
    """한 팀 자료만 없으면 해당 팀의 모델 생성을 버리고 판단 불가로 고정한다."""

    payload = deepcopy(_valid_payload())
    client = MockEvaluationClient(json.dumps(payload, ensure_ascii=False))

    result = asyncio.run(
        _service(client).evaluate(_request(empty_side="NEG"))
    )

    reports = {report.side: report for report in result.team_reports}
    assert reports["AFF"].criteria[0].rating == "partial"
    assert all(
        criterion.rating == "not_assessable"
        for criterion in reports["NEG"].criteria
    )


def test_service_overrides_fragment_only_team_with_insufficient_result() -> None:
    """한두 단어만 있는 팀은 LLM의 개선 필요 판정을 사용하지 않는다."""

    payload = deepcopy(_valid_payload())
    request_payload = _request().model_dump()
    request_payload["teams"][1]["users"][0]["transcripts"][0]["content"] = "네"
    fragment_request = EvaluationRequest.model_validate(request_payload)
    client = MockEvaluationClient(json.dumps(payload, ensure_ascii=False))

    result = asyncio.run(_service(client).evaluate(fragment_request))

    reports = {report.side: report for report in result.team_reports}
    assert reports["AFF"].criteria[0].rating == "partial"
    assert all(
        criterion.rating == "not_assessable"
        for criterion in reports["NEG"].criteria
    )


def test_service_replaces_side_codes_in_student_facing_text() -> None:
    """모델이 규칙을 어기고 쓴 AFF·NEG를 찬성팀·반대팀으로 바꿔 반환한다."""

    payload = _valid_payload()
    payload["aff"]["strategy_summary"] = (
        "AFF는 확인할 방법이 없다는 점을 중심으로 주장했어요."
    )
    payload["neg"]["strategy_summary"] = (
        "NEG는 사물함 잠금장치를 먼저 갖추자고 했어요."
    )
    payload["aff"]["t1"]["observation"] = "AFF가 근거를 제시했어요."
    payload["aff"]["t1"]["evidence_feedbacks"][0]["improvement"] = (
        "NEG의 질문에 더 직접 답해 보세요."
    )
    client = MockEvaluationClient(json.dumps(payload, ensure_ascii=False))

    result = asyncio.run(_service(client).evaluate(_request()))

    reports = {report.side: report for report in result.team_reports}
    assert reports["AFF"].strategy_summary == (
        "찬성팀은 확인할 방법이 없다는 점을 중심으로 주장했어요."
    )
    assert reports["NEG"].strategy_summary == (
        "반대팀은 사물함 잠금장치를 먼저 갖추자고 했어요."
    )
    assert (
        reports["AFF"].criteria[0].observation == "찬성팀이 근거를 제시했어요."
    )
    assert (
        reports["AFF"].criteria[0].transcript_feedbacks[0].improvement
        == "반대팀의 질문에 더 직접 답해 보세요."
    )


def test_service_retries_semantic_failure_then_succeeds() -> None:
    """상대 팀 근거 혼입 응답 다음의 정상 결과를 다시 검증한다."""

    invalid_payload = _valid_payload()
    invalid_payload["aff"]["t1"] = _criterion(transcript_index=1)
    client = MockEvaluationClient(
        [
            json.dumps(invalid_payload, ensure_ascii=False),
            json.dumps(_valid_payload(), ensure_ascii=False),
        ]
    )

    result = asyncio.run(
        _service(client, max_attempts=2).evaluate(_request())
    )

    assert result.team_reports[0].criteria[0].criterion_code == "T1"
    assert len(client.calls) == 2
