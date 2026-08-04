"""mock client 기반 개인 평가 및 근거 검증 테스트."""

import asyncio
from datetime import datetime, timedelta
import json

import pytest

from app.errors import EvaluationRetryExhaustedError
from app.schemas.evaluation import EvaluationRequest
from app.services.individual_evaluation import (
    IndividualEvaluationService,
)
from app.services.structured_llm import StructuredLlmExecutor


class MockIndividualEvaluationClient:
    """사용자 호출 순서대로 준비된 JSON을 반환한다."""

    def __init__(self, responses: list[str]) -> None:
        self.responses = list(responses)
        self.calls: list[tuple[str, str]] = []

    async def generate_individual_evaluation(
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
    client: MockIndividualEvaluationClient,
    *,
    max_attempts: int = 1,
) -> IndividualEvaluationService:
    return IndividualEvaluationService(client, _executor(max_attempts))


def _request(*, empty_user_id: int | None = None) -> EvaluationRequest:
    start = datetime(2026, 7, 30, 10, 0, 0)

    def transcripts(user_id: int, transcript_id: int, content: str) -> list[dict]:
        if user_id == empty_user_id:
            return []
        return [
            {
                "transcript_id": transcript_id,
                "role": "입론",
                "stage_order": transcript_id,
                "content": content,
                "spoken_at": start + timedelta(minutes=transcript_id),
                "ended_at": start + timedelta(minutes=transcript_id + 1),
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
                                101,
                                11,
                                "사회적 비용을 줄이기 위해 제한해야 합니다.",
                            ),
                        },
                        {
                            "user_id": 102,
                            "transcripts": transcripts(
                                102,
                                12,
                                "쓰레기 발생량을 줄일 수 있습니다.",
                            ),
                        },
                    ],
                },
                {
                    "side": "NEG",
                    "team_name": "반대팀",
                    "users": [
                        {
                            "user_id": 201,
                            "transcripts": transcripts(
                                201,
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
        "improvement": "연결 설명을 구체화해 보세요.",
        "evidence_feedbacks": [
            {
                "transcript_index": transcript_index,
                "observation": "대표 행동이 확인됩니다.",
                "improvement": "한 문장 더 설명해 보세요.",
                "suggested_phrase": None,
            }
        ],
    }


def _report(*, evidence_index: int = 0) -> dict:
    return {
        "priority_improvement": "근거와 주장의 연결을 더 설명해 보세요.",
        **{
            f"p{number}": _criterion(evidence_index)
            for number in range(1, 5)
        },
        "utterance_feedbacks": [
            {
                "p1": {
                    "observation": "이 발언에서 주장이 확인됩니다.",
                    "improvement": "근거와의 연결을 덧붙여 보세요.",
                    "suggested_phrase": "그 이유는 다음과 같습니다.",
                },
                "p2": None,
                "p3": None,
                "p4": None,
            }
        ],
        "growth_metrics": [
            {
                "metric_code": metric_code,
                "success_count": 1,
                "opportunity_count": 1,
                "evidence_transcript_indexes": [evidence_index],
            }
            for metric_code in (
                "claim_evidence",
                "explained_link",
                "source_context",
                "direct_response",
                "topic_shift",
                "accurate_rebuttal",
                "revision_use",
                "clarity",
                "respectful_response",
            )
        ],
    }


def test_service_evaluates_each_user_independently() -> None:
    """입력 참여자마다 한 번씩 호출하고 개인 결과를 조립한다."""

    client = MockIndividualEvaluationClient(
        [
            json.dumps(_report(), ensure_ascii=False),
            json.dumps(_report(), ensure_ascii=False),
            json.dumps(_report(), ensure_ascii=False),
        ]
    )

    result = asyncio.run(_service(client).evaluate_all(_request()))

    assert [report.user_id for report in result.individual_reports] == [
        101,
        102,
        201,
    ]
    assert len(client.calls) == 3
    assert (
        result.individual_reports[0].utterance_feedbacks[0]
        .feedbacks[0]
        .quoted_text
        == "사회적 비용을 줄이기 위해 제한해야 합니다."
    )
    observation = result.individual_reports[0].growth_observation
    assert observation is not None
    assert observation.session_reliability == 1
    assert observation.role_codes == ["입론"]
    assert observation.metrics[0].evidence_transcript_ids == [11]


def test_service_rejects_evidence_index_outside_target_transcripts() -> None:
    """대상 발언 배열 범위를 벗어난 대표 근거 순번을 거부한다."""

    client = MockIndividualEvaluationClient(
        [json.dumps(_report(evidence_index=1), ensure_ascii=False)]
    )

    with pytest.raises(
        EvaluationRetryExhaustedError,
    ):
        asyncio.run(_service(client).evaluate_user(_request(), 101))


def test_service_skips_client_for_user_without_transcript() -> None:
    """대상 사용자 발언이 없으면 모델 호출 없이 판단 불가를 반환한다."""

    client = MockIndividualEvaluationClient([])
    result = asyncio.run(
        _service(client).evaluate_user(
            _request(empty_user_id=101),
            101,
        )
    )

    assert client.calls == []
    assert all(
        criterion.rating == "not_assessable" for criterion in result.criteria
    )
    assert all(
        criterion.transcript_feedbacks == [] for criterion in result.criteria
    )


def test_service_skips_client_for_fragment_only_transcript() -> None:
    """빈말·한두 단어 전사는 개선 필요가 아니라 판단 불가로 처리한다."""

    client = MockIndividualEvaluationClient([])
    request = _request()
    payload = request.model_dump()
    payload["teams"][0]["users"][0]["transcripts"][0]["content"] = "네"
    fragment_request = EvaluationRequest.model_validate(payload)

    result = asyncio.run(
        _service(client).evaluate_user(fragment_request, 101)
    )

    assert client.calls == []
    assert all(
        criterion.rating == "not_assessable" for criterion in result.criteria
    )
    assert all(
        "단편적" in criterion.observation for criterion in result.criteria
    )


def test_service_skips_client_for_empty_transcript() -> None:
    """빈 문자열 전사도 요청 거절 대신 판단 불가로 처리한다."""

    client = MockIndividualEvaluationClient([])
    request = _request()
    payload = request.model_dump()
    payload["teams"][0]["users"][0]["transcripts"][0]["content"] = ""
    empty_request = EvaluationRequest.model_validate(payload)

    result = asyncio.run(
        _service(client).evaluate_user(empty_request, 101)
    )

    assert client.calls == []
    assert all(
        criterion.rating == "not_assessable" for criterion in result.criteria
    )


def test_service_rejects_invalid_json() -> None:
    """잘못된 provider JSON을 개인 평가 결과로 허용하지 않는다."""

    client = MockIndividualEvaluationClient(["not-json"])

    with pytest.raises(
        EvaluationRetryExhaustedError,
    ):
        asyncio.run(_service(client).evaluate_user(_request(), 101))


def test_service_rejects_missing_utterance_feedback() -> None:
    """대상 사용자의 완료 발언이 하나라도 누락되면 결과를 거부한다."""

    payload = _report()
    payload["utterance_feedbacks"] = []
    client = MockIndividualEvaluationClient(
        [json.dumps(payload, ensure_ascii=False)]
    )

    with pytest.raises(EvaluationRetryExhaustedError):
        asyncio.run(_service(client).evaluate_user(_request(), 101))


def test_service_rejects_growth_evidence_index_outside_target() -> None:
    """성장 관찰 근거 순번도 대상 사용자 발언 범위 안에 있어야 한다."""

    payload = _report()
    payload["growth_metrics"][0]["evidence_transcript_indexes"] = [1]
    client = MockIndividualEvaluationClient(
        [json.dumps(payload, ensure_ascii=False)]
    )

    with pytest.raises(EvaluationRetryExhaustedError):
        asyncio.run(_service(client).evaluate_user(_request(), 101))


def test_service_rejects_missing_growth_metric() -> None:
    """누적 비교를 위해 성장 관찰 지표 9개가 모두 필요하다."""

    payload = _report()
    payload["growth_metrics"] = payload["growth_metrics"][:-1]
    client = MockIndividualEvaluationClient(
        [json.dumps(payload, ensure_ascii=False)]
    )

    with pytest.raises(EvaluationRetryExhaustedError):
        asyncio.run(_service(client).evaluate_user(_request(), 101))


def test_service_retries_invalid_index_then_succeeds() -> None:
    """범위를 벗어난 근거 순번 이후 정상 결과로 복구한다."""

    client = MockIndividualEvaluationClient(
        [
            json.dumps(_report(evidence_index=1), ensure_ascii=False),
            json.dumps(_report(), ensure_ascii=False),
        ]
    )

    result = asyncio.run(
        _service(client, max_attempts=2).evaluate_user(_request(), 101)
    )

    assert result.user_id == 101
    assert len(client.calls) == 2
