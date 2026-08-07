"""mock client 기반 개인 평가 및 근거 검증 테스트."""

import asyncio
from copy import deepcopy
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
    # 반대팀이 먼저 말하고 찬성팀이 뒤를 잇는다. 대상 학생(101)에게 상대
    # 발언에 대응할 기회가 있는 일반적인 배치여야 P2가 판단 불가로
    # 확정되지 않는다.
    stage_orders = {201: 1, 101: 2, 102: 3}

    def transcripts(user_id: int, transcript_id: int, content: str) -> list[dict]:
        if user_id == empty_user_id:
            return []
        stage_order = stage_orders[user_id]
        return [
            {
                "transcript_id": transcript_id,
                "role": "입론",
                "stage_order": stage_order,
                "content": content,
                "spoken_at": start + timedelta(minutes=stage_order),
                "ended_at": start + timedelta(minutes=stage_order + 1),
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
                "transcript_index": 0,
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


def test_service_replaces_side_codes_in_student_facing_text() -> None:
    """개인 평가 문장의 AFF·NEG도 찬성팀·반대팀으로 바꿔 반환한다."""

    payload = _report()
    payload["priority_improvement"] = (
        "NEG의 반박을 다시 정리해서 답해 보세요."
    )
    payload["p1"]["observation"] = "AFF는 근거를 먼저 제시했어요."
    payload["utterance_feedbacks"][0]["p1"]["suggested_phrase"] = (
        "NEG가 말한 내용을 이렇게 정리할 수 있어요."
    )
    client = MockIndividualEvaluationClient(
        [json.dumps(payload, ensure_ascii=False)]
    )

    result = asyncio.run(_service(client).evaluate_user(_request(), 101))

    assert result.priority_improvement == (
        "반대팀의 반박을 다시 정리해서 답해 보세요."
    )
    assert result.criteria[0].observation == "찬성팀은 근거를 먼저 제시했어요."
    assert (
        result.utterance_feedbacks[0].feedbacks[0].suggested_phrase
        == "반대팀이 말한 내용을 이렇게 정리할 수 있어요."
    )


def test_service_forces_p2_not_assessable_without_response_opportunity() -> None:
    """대상이 상대보다 먼저만 말했으면 모델 판정과 무관하게 P2를 확정한다.

    실험에서 nano·mini 모두 이 상황을 "대응 기회가 있었는데 답하지
    않았다"로 판정했다. 대응 기회는 입력에서 확정되는 사실이다.
    """

    payload = _request().model_dump()
    # 대상(101)을 1단계로 올려 상대(201)보다 먼저만 말하게 만든다.
    payload["teams"][0]["users"][0]["transcripts"][0]["stage_order"] = 1
    payload["teams"][1]["users"][0]["transcripts"][0]["stage_order"] = 5
    request = EvaluationRequest.model_validate(payload)

    report = _report()
    report["utterance_feedbacks"][0]["p2"] = {
        "observation": "상대 주장에 답했어요.",
        "improvement": "핵심을 더 짚어 보세요.",
        "suggested_phrase": None,
    }
    client = MockIndividualEvaluationClient(
        [json.dumps(report, ensure_ascii=False)]
    )

    result = asyncio.run(_service(client).evaluate_user(request, 101))

    criteria = {c.criterion_code: c for c in result.criteria}
    assert criteria["P2"].rating == "not_assessable"
    assert criteria["P2"].transcript_feedbacks == []
    assert "기회가 없었어요" in criteria["P2"].observation
    # 나머지 기준은 모델 판정을 그대로 유지한다.
    assert criteria["P1"].rating == "partial"
    # 판단 불가 기준은 주요 발언 피드백에 남지 않는다.
    assert all(
        feedback.criterion_code != "P2"
        for utterance in result.utterance_feedbacks
        for feedback in utterance.feedbacks
    )
    # 대응 관련 성장 지표의 기회 수를 0으로 정리한다.
    metrics = {m.metric_code: m for m in result.growth_observation.metrics}
    for code in ("direct_response", "topic_shift", "accurate_rebuttal"):
        assert metrics[code].opportunity_count == 0
        assert metrics[code].success_count == 0
        assert metrics[code].evidence_transcript_ids == []
    # 대응과 무관한 지표는 건드리지 않는다.
    assert metrics["claim_evidence"].opportunity_count == 1
    assert result.growth_observation.session_reliability == 0.75


def test_service_does_not_retry_for_overridden_p2_evidence_violation() -> None:
    """버려질 P2의 근거 정합성 위반으로 재시도하지 않는다.

    P2가 구조적으로 판단 불가로 확정되는데도 모델이 평가 가능 등급을
    근거 없이 반환하면, 예전에는 검증이 거부해 재시도를 소모하고 결국
    사용자 평가 전체가 실패했다.
    """

    payload = _request().model_dump()
    payload["teams"][0]["users"][0]["transcripts"][0]["stage_order"] = 1
    payload["teams"][1]["users"][0]["transcripts"][0]["stage_order"] = 5
    request = EvaluationRequest.model_validate(payload)

    report = _report()
    report["p2"] = {
        "observation": "상대 발언에 답하지 않았어요.",
        "improvement": "상대 의견에 직접 답해 보세요.",
        "rating": "needs_improvement",
        "evidence_feedbacks": [],
    }
    client = MockIndividualEvaluationClient(
        [json.dumps(report, ensure_ascii=False)]
    )

    result = asyncio.run(_service(client).evaluate_user(request, 101))

    assert len(client.calls) == 1
    criteria = {c.criterion_code: c for c in result.criteria}
    assert criteria["P2"].rating == "not_assessable"


def test_service_still_rejects_evidence_violation_on_judged_criteria() -> None:
    """덮어쓰지 않는 기준의 근거 누락은 그대로 거부한다."""

    report = _report()
    report["p1"]["evidence_feedbacks"] = []
    client = MockIndividualEvaluationClient(
        [json.dumps(report, ensure_ascii=False)]
    )

    with pytest.raises(EvaluationRetryExhaustedError):
        asyncio.run(_service(client).evaluate_user(_request(), 101))


def test_service_rewrites_priority_improvement_after_p2_override() -> None:
    """P2를 덮어쓰면 최우선 개선점도 남은 기준에서 다시 고른다."""

    payload = _request().model_dump()
    payload["teams"][0]["users"][0]["transcripts"][0]["stage_order"] = 1
    payload["teams"][1]["users"][0]["transcripts"][0]["stage_order"] = 5
    request = EvaluationRequest.model_validate(payload)

    report = _report()
    report["priority_improvement"] = "상대 의견에 직접 답하는 연습이 필요해요."
    report["p3"]["rating"] = "needs_improvement"
    report["p3"]["improvement"] = "맡은 역할의 발언을 먼저 준비해 보세요."
    client = MockIndividualEvaluationClient(
        [json.dumps(report, ensure_ascii=False)]
    )

    result = asyncio.run(_service(client).evaluate_user(request, 101))

    # 가장 시급한 남은 기준(P3, needs_improvement)의 개선점으로 대체된다.
    assert result.priority_improvement == "맡은 역할의 발언을 먼저 준비해 보세요."


def test_service_explains_missing_opponent_material_differently() -> None:
    """상대가 조각 발언만 했으면 먼저 말했다고 설명하지 않는다."""

    payload = _request().model_dump()
    payload["teams"][1]["users"][0]["transcripts"][0]["content"] = "네."
    request = EvaluationRequest.model_validate(payload)

    client = MockIndividualEvaluationClient(
        [json.dumps(_report(), ensure_ascii=False)]
    )

    result = asyncio.run(_service(client).evaluate_user(request, 101))

    criteria = {c.criterion_code: c for c in result.criteria}
    assert criteria["P2"].rating == "not_assessable"
    assert "답할 만한 발언이 확인되지 않아" in criteria["P2"].observation


def test_service_keeps_p2_when_response_opportunity_exists() -> None:
    """상대 발언 뒤에 대상 차례가 있으면 모델 판정을 유지한다."""

    client = MockIndividualEvaluationClient(
        [json.dumps(_report(), ensure_ascii=False)]
    )

    result = asyncio.run(_service(client).evaluate_user(_request(), 101))

    criteria = {c.criterion_code: c for c in result.criteria}
    assert criteria["P2"].rating == "partial"
    assert result.growth_observation.session_reliability == 1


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


def _request_with_target_contents(contents: list[str]) -> EvaluationRequest:
    payload = _request().model_dump()
    target = payload["teams"][0]["users"][0]
    template = target["transcripts"][0]
    target["transcripts"] = [
        {
            **template,
            "transcript_id": 110 + index,
            "stage_order": index + 1,
            "content": content,
            "spoken_at": template["spoken_at"] + timedelta(minutes=index),
            "ended_at": template["ended_at"] + timedelta(minutes=index),
        }
        for index, content in enumerate(contents)
    ]
    return EvaluationRequest.model_validate(payload)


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
        "너무 짧아서" in criterion.observation for criterion in result.criteria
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


def test_service_allows_no_key_utterance_feedback() -> None:
    """주요 발언 조건을 충족하지 않으면 발언별 피드백은 비어도 된다."""

    payload = _report()
    payload["utterance_feedbacks"] = []
    client = MockIndividualEvaluationClient(
        [json.dumps(payload, ensure_ascii=False)]
    )

    result = asyncio.run(_service(client).evaluate_user(_request(), 101))

    assert result.utterance_feedbacks == []


def test_service_rejects_key_utterance_index_outside_target() -> None:
    """주요 발언은 대상 사용자의 target_index만 참조해야 한다."""

    payload = _report()
    payload["utterance_feedbacks"][0]["transcript_index"] = 1
    client = MockIndividualEvaluationClient(
        [json.dumps(payload, ensure_ascii=False)]
    )

    with pytest.raises(EvaluationRetryExhaustedError):
        asyncio.run(_service(client).evaluate_user(_request(), 101))


def test_service_rejects_non_substantive_key_utterance() -> None:
    """추임새·맞장구 발언은 주요 발언으로 선정할 수 없다."""

    request = _request_with_target_contents(
        [
            "사회적 비용을 줄이기 위해 제한해야 합니다.",
            "네 그렇습니다 맞아요",
        ]
    )
    payload = _report()
    payload["utterance_feedbacks"][0]["transcript_index"] = 1
    client = MockIndividualEvaluationClient(
        [json.dumps(payload, ensure_ascii=False)]
    )

    with pytest.raises(EvaluationRetryExhaustedError):
        asyncio.run(_service(client).evaluate_user(request, 101))


def test_service_rejects_duplicate_key_utterance_selection() -> None:
    """같은 주요 발언을 여러 번 선택할 수 없다."""

    payload = _report()
    payload["utterance_feedbacks"].append(
        deepcopy(payload["utterance_feedbacks"][0])
    )
    client = MockIndividualEvaluationClient(
        [json.dumps(payload, ensure_ascii=False)]
    )

    with pytest.raises(EvaluationRetryExhaustedError):
        asyncio.run(_service(client).evaluate_user(_request(), 101))


def test_service_rejects_feedback_for_not_assessable_criterion() -> None:
    """판단 불가 기준을 채우기 위한 발언별 피드백을 생성하지 않는다."""

    payload = _report()
    payload["p1"] = {
        "rating": "not_assessable",
        "observation": "판단할 발언이 없습니다.",
        "improvement": "평가 가능한 발언이 필요합니다.",
        "evidence_feedbacks": [],
    }
    client = MockIndividualEvaluationClient(
        [json.dumps(payload, ensure_ascii=False)]
    )

    with pytest.raises(EvaluationRetryExhaustedError):
        asyncio.run(_service(client).evaluate_user(_request(), 101))


def test_service_enforces_v111_key_utterance_count_limit() -> None:
    """실질 발언 1~3개인 참여자는 주요 발언을 최대 2개만 선택한다."""

    request = _request_with_target_contents(
        [
            "학교에서 휴대폰 사용을 제한해야 합니다.",
            "수업에 집중할 수 있다는 이유가 있습니다.",
            "보관함을 사용하면 문제를 줄일 수 있습니다.",
        ]
    )
    payload = _report()
    template = payload["utterance_feedbacks"][0]
    payload["utterance_feedbacks"] = [
        {**deepcopy(template), "transcript_index": index}
        for index in range(3)
    ]
    client = MockIndividualEvaluationClient(
        [json.dumps(payload, ensure_ascii=False)]
    )

    with pytest.raises(EvaluationRetryExhaustedError):
        asyncio.run(_service(client).evaluate_user(request, 101))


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
