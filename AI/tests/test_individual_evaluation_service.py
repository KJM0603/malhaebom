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


def _report(user_id: int, transcript_id: int, quote: str) -> dict:
    return {
        "user_id": user_id,
        "priority_improvement": "근거와 주장의 연결을 더 설명해 보세요.",
        "criteria": [
            {
                "criterion_code": f"P{number}",
                "rating": "partial",
                "observation": "핵심 행동을 일부 수행했습니다.",
                "improvement": "연결 설명을 구체화해 보세요.",
                "transcript_feedbacks": [
                    {
                        "transcript_id": transcript_id,
                        "quoted_text": quote,
                        "observation": "대표 행동이 확인됩니다.",
                        "improvement": "한 문장 더 설명해 보세요.",
                    }
                ],
            }
            for number in range(1, 5)
        ],
    }


def test_service_evaluates_each_user_independently() -> None:
    """입력 참여자마다 한 번씩 호출하고 개인 결과를 조립한다."""

    client = MockIndividualEvaluationClient(
        [
            json.dumps(
                _report(
                    101,
                    11,
                    "사회적 비용을 줄이기 위해 제한해야 합니다.",
                ),
                ensure_ascii=False,
            ),
            json.dumps(
                _report(102, 12, "쓰레기 발생량을 줄일 수 있습니다."),
                ensure_ascii=False,
            ),
            json.dumps(
                _report(201, 21, "벌점보다 교육을 먼저 시행해야 합니다."),
                ensure_ascii=False,
            ),
        ]
    )

    result = asyncio.run(_service(client).evaluate_all(_request()))

    assert [report.user_id for report in result.individual_reports] == [
        101,
        102,
        201,
    ]
    assert len(client.calls) == 3


def test_service_rejects_feedback_owned_by_teammate() -> None:
    """같은 팀원 발언도 대상 사용자의 개인 근거로 사용할 수 없다."""

    client = MockIndividualEvaluationClient(
        [
            json.dumps(
                _report(101, 12, "쓰레기 발생량을 줄일 수 있습니다."),
                ensure_ascii=False,
            )
        ]
    )

    with pytest.raises(
        EvaluationRetryExhaustedError,
    ):
        asyncio.run(_service(client).evaluate_user(_request(), 101))


def test_service_rejects_feedback_owned_by_opponent() -> None:
    """상대 팀 발언을 대상 사용자의 개인 근거로 사용할 수 없다."""

    client = MockIndividualEvaluationClient(
        [
            json.dumps(
                _report(101, 21, "벌점보다 교육을 먼저 시행해야 합니다."),
                ensure_ascii=False,
            )
        ]
    )

    with pytest.raises(
        EvaluationRetryExhaustedError,
    ):
        asyncio.run(_service(client).evaluate_user(_request(), 101))


def test_service_rejects_user_id_mismatch() -> None:
    """요청 대상과 다른 사용자의 결과를 거부한다."""

    client = MockIndividualEvaluationClient(
        [
            json.dumps(
                _report(102, 12, "쓰레기 발생량을 줄일 수 있습니다."),
                ensure_ascii=False,
            )
        ]
    )

    with pytest.raises(
        EvaluationRetryExhaustedError,
    ):
        asyncio.run(_service(client).evaluate_user(_request(), 101))


def test_service_rejects_quote_not_found_in_owned_transcript() -> None:
    """대상 사용자 발언이라도 실제로 없는 인용문은 거부한다."""

    client = MockIndividualEvaluationClient(
        [
            json.dumps(
                _report(101, 11, "입력에는 없는 인용문"),
                ensure_ascii=False,
            )
        ]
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


def test_service_rejects_invalid_json() -> None:
    """잘못된 provider JSON을 개인 평가 결과로 허용하지 않는다."""

    client = MockIndividualEvaluationClient(["not-json"])

    with pytest.raises(
        EvaluationRetryExhaustedError,
    ):
        asyncio.run(_service(client).evaluate_user(_request(), 101))


def test_service_retries_foreign_feedback_then_succeeds() -> None:
    """타인 발언 혼입 응답 이후 대상 사용자 근거만 든 결과로 복구한다."""

    client = MockIndividualEvaluationClient(
        [
            json.dumps(
                _report(101, 12, "쓰레기 발생량을 줄일 수 있습니다."),
                ensure_ascii=False,
            ),
            json.dumps(
                _report(
                    101,
                    11,
                    "사회적 비용을 줄이기 위해 제한해야 합니다.",
                ),
                ensure_ascii=False,
            ),
        ]
    )

    result = asyncio.run(
        _service(client, max_attempts=2).evaluate_user(_request(), 101)
    )

    assert result.user_id == 101
    assert len(client.calls) == 2
