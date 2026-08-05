"""AI-016 개인 기준 결과의 발언별 피드백 조립 테스트."""

from datetime import datetime, timedelta

import pytest

from app.schemas.evaluation import (
    EvaluationRequest,
    IndividualEvaluationBatchResult,
)
from app.services.individual_result import (
    IndividualResultError,
    assemble_individual_result,
)


def _request() -> EvaluationRequest:
    start = datetime(2026, 7, 30, 10, 0, 0)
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
                            "transcripts": [
                                {
                                    "transcript_id": 12,
                                    "role": "찬성 반론",
                                    "stage_order": 2,
                                    "content": "벌점은 습관을 바꾸는 보조 수단입니다.",
                                    "spoken_at": start + timedelta(minutes=2),
                                    "ended_at": start + timedelta(minutes=3),
                                },
                                {
                                    "transcript_id": 11,
                                    "role": "찬성 입론",
                                    "stage_order": 1,
                                    "content": "사회적 비용을 줄여야 합니다.",
                                    "spoken_at": start,
                                    "ended_at": start + timedelta(minutes=1),
                                },
                            ],
                        }
                    ],
                },
                {
                    "side": "NEG",
                    "team_name": "반대팀",
                    "users": [
                        {
                            "user_id": 201,
                            "transcripts": [
                                {
                                    "transcript_id": 21,
                                    "role": "반대 입론",
                                    "stage_order": 3,
                                    "content": "벌점보다 교육이 먼저입니다.",
                                    "spoken_at": start + timedelta(minutes=4),
                                    "ended_at": start + timedelta(minutes=5),
                                }
                            ],
                        }
                    ],
                },
            ],
        }
    )


def _criterion(
    code: str,
    *,
    transcript_id: int | None = None,
    quote: str | None = None,
) -> dict:
    feedbacks = []
    if transcript_id is not None and quote is not None:
        feedbacks.append(
            {
                "transcript_id": transcript_id,
                "quoted_text": quote,
                "observation": f"{code} 관찰",
                "improvement": f"{code} 개선",
                "suggested_phrase": f"{code} 제안",
            }
        )
    return {
        "criterion_code": code,
        "rating": "partial",
        "observation": f"{code} 기준 총평",
        "improvement": f"{code} 기준 개선점",
        "transcript_feedbacks": feedbacks,
    }


def _batch() -> IndividualEvaluationBatchResult:
    return IndividualEvaluationBatchResult.model_validate(
        {
            "debate_room_id": 17,
            "individual_reports": [
                {
                    "user_id": 101,
                    "priority_improvement": "근거 연결을 보완합니다.",
                    "criteria": [
                        _criterion(
                            "P1",
                            transcript_id=12,
                            quote="벌점은 습관을 바꾸는 보조 수단입니다.",
                        ),
                        _criterion(
                            "P2",
                            transcript_id=11,
                            quote="사회적 비용을 줄여야 합니다.",
                        ),
                        _criterion(
                            "P3",
                            transcript_id=12,
                            quote="벌점은 습관을 바꾸는 보조 수단입니다.",
                        ),
                        _criterion("P4"),
                    ],
                    "utterance_feedbacks": [
                        {
                            "transcript_id": 11,
                            "feedbacks": [
                                {
                                    "criterion_code": "P2",
                                    "quoted_text": (
                                        "사회적 비용을 줄여야 합니다."
                                    ),
                                    "observation": "P2 발언 관찰",
                                    "improvement": "P2 발언 개선",
                                    "suggested_phrase": "P2 발언 제안",
                                }
                            ],
                        },
                        {
                            "transcript_id": 12,
                            "feedbacks": [
                                {
                                    "criterion_code": code,
                                    "quoted_text": (
                                        "벌점은 습관을 바꾸는 보조 수단입니다."
                                    ),
                                    "observation": f"{code} 발언 관찰",
                                    "improvement": f"{code} 발언 개선",
                                    "suggested_phrase": f"{code} 발언 제안",
                                }
                                for code in ("P1", "P3")
                            ],
                        },
                    ],
                },
                {
                    "user_id": 201,
                    "priority_improvement": "근거를 구체화합니다.",
                    "criteria": [
                        _criterion(
                            "P1",
                            transcript_id=21,
                            quote="벌점보다 교육이 먼저입니다.",
                        ),
                        _criterion("P2"),
                        _criterion("P3"),
                        _criterion("P4"),
                    ],
                    "utterance_feedbacks": [
                        {
                            "transcript_id": 21,
                            "feedbacks": [
                                {
                                    "criterion_code": "P1",
                                    "quoted_text": (
                                        "벌점보다 교육이 먼저입니다."
                                    ),
                                    "observation": "P1 발언 관찰",
                                    "improvement": "P1 발언 개선",
                                    "suggested_phrase": "P1 발언 제안",
                                }
                            ],
                        }
                    ],
                },
            ],
        }
    )


def test_assembler_groups_criteria_by_transcript_in_debate_order() -> None:
    """기준별 피드백을 발언별로 묶고 실제 토론 순서로 정렬한다."""

    result = assemble_individual_result(_request(), _batch())

    assert [
        feedback.transcript_id for feedback in result.transcript_feedbacks
    ] == [11, 12, 21]
    transcript_12 = result.transcript_feedbacks[1]
    assert [
        feedback.criterion_code for feedback in transcript_12.feedbacks
    ] == ["P1", "P3"]
    assert transcript_12.feedbacks[0].observation == "P1 발언 관찰"
    assert transcript_12.feedbacks[0].suggested_phrase == "P1 발언 제안"


def test_assembler_preserves_individual_reports() -> None:
    """조립 과정에서 개인 평가 문구와 구조를 변경하지 않는다."""

    batch = _batch()
    result = assemble_individual_result(_request(), batch)

    assert result.individual_reports == batch.individual_reports


def test_assembler_rejects_missing_participant_result() -> None:
    """입력 참여자 중 한 명의 개인 평가가 없으면 거부한다."""

    payload = _batch().model_dump()
    payload["individual_reports"] = payload["individual_reports"][:1]
    incomplete = IndividualEvaluationBatchResult.model_validate(payload)

    with pytest.raises(
        IndividualResultError,
        match="participants exactly",
    ):
        assemble_individual_result(_request(), incomplete)


def test_assembler_rejects_feedback_owned_by_other_user() -> None:
    """개인 결과가 다른 사용자의 발언을 참조하면 조립하지 않는다."""

    payload = _batch().model_dump()
    payload["individual_reports"][0]["criteria"][0][
        "transcript_feedbacks"
    ][0] = {
        "transcript_id": 21,
        "quoted_text": "벌점보다 교육이 먼저입니다.",
        "observation": "잘못 연결된 관찰",
        "improvement": "잘못 연결된 개선",
        "suggested_phrase": None,
    }
    invalid_ownership = IndividualEvaluationBatchResult.model_validate(payload)

    with pytest.raises(
        IndividualResultError,
        match="owned by the evaluated user",
    ):
        assemble_individual_result(_request(), invalid_ownership)


def test_assembler_keeps_feedback_only_for_selected_key_utterances() -> None:
    """일반 발언은 전사 원문에만 남고 발언별 피드백 결과에서는 빠진다."""

    payload = _batch().model_dump()
    payload["individual_reports"][0]["utterance_feedbacks"] = [
        payload["individual_reports"][0]["utterance_feedbacks"][1]
    ]
    payload["individual_reports"][1]["utterance_feedbacks"] = []
    batch = IndividualEvaluationBatchResult.model_validate(payload)

    result = assemble_individual_result(_request(), batch)

    assert [
        feedback.transcript_id for feedback in result.transcript_feedbacks
    ] == [12]
