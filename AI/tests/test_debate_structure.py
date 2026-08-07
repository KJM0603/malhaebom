"""발언 순서에서 확정되는 구조 사실 테스트."""

from datetime import datetime, timedelta

import pytest

from app.schemas.evaluation import EvaluationRequest, TeamSide
from app.services.debate_structure import (
    ResponseOpportunity,
    criterion_evidence_limit,
    response_opportunity,
    side_response_opportunity,
    target_transcripts,
)

START = datetime(2026, 8, 1, 10, 0, 0)


def _transcript(
    transcript_id: int,
    stage_order: int,
    minute: int,
    content: str = "인조잔디를 설치해야 한다고 생각합니다.",
) -> dict:
    return {
        "transcript_id": transcript_id,
        "role": "입론",
        "stage_order": stage_order,
        "content": content,
        "spoken_at": START + timedelta(minutes=minute),
        "ended_at": START + timedelta(minutes=minute + 1),
    }


def _request(aff: list[dict], neg: list[dict]) -> EvaluationRequest:
    return EvaluationRequest.model_validate(
        {
            "debate_room_id": 9009,
            "topic": "학교 운동장에 인조잔디를 설치해야 한다",
            "format": "modified_karl_popper_3v3",
            "teams": [
                {
                    "side": "AFF",
                    "team_name": "찬성팀",
                    "users": [{"user_id": 101, "transcripts": aff}],
                },
                {
                    "side": "NEG",
                    "team_name": "반대팀",
                    "users": [{"user_id": 201, "transcripts": neg}],
                },
            ],
        }
    )


def test_only_before_opponent_when_target_speaks_first() -> None:
    """대상 발언이 전부 상대보다 앞서면 대응 기회가 없다."""

    request = _request(
        aff=[_transcript(1101, stage_order=1, minute=0)],
        neg=[_transcript(1201, stage_order=2, minute=2)],
    )

    assert (
        response_opportunity(request, 101)
        == ResponseOpportunity.ONLY_BEFORE_OPPONENT
    )
    # 반대로 상대 팀 학생은 대응 기회가 있다.
    assert response_opportunity(request, 201) == ResponseOpportunity.POSSIBLE


def test_opportunity_when_any_target_turn_follows_opponent() -> None:
    """대상 발언 하나라도 상대 뒤에 있으면 기회가 있다."""

    request = _request(
        aff=[
            _transcript(1101, stage_order=1, minute=0),
            _transcript(1102, stage_order=3, minute=4),
        ],
        neg=[_transcript(1201, stage_order=2, minute=2)],
    )

    assert response_opportunity(request, 101) == ResponseOpportunity.POSSIBLE


def test_stage_order_takes_precedence_over_timestamp() -> None:
    """정렬 1순위는 단계 번호다. 시각이 뒤엉켜도 단계로 판단한다."""

    request = _request(
        aff=[_transcript(1101, stage_order=1, minute=9)],
        neg=[_transcript(1201, stage_order=2, minute=0)],
    )

    assert (
        response_opportunity(request, 101)
        == ResponseOpportunity.ONLY_BEFORE_OPPONENT
    )


def test_no_opponent_material_when_opponent_never_speaks() -> None:
    """상대 발언이 없으면 대응할 대상 자체가 없다."""

    request = _request(
        aff=[_transcript(1101, stage_order=1, minute=0)],
        neg=[],
    )

    assert (
        response_opportunity(request, 101)
        == ResponseOpportunity.NO_OPPONENT_MATERIAL
    )


def test_no_opponent_material_when_opponent_only_utters_fragments() -> None:
    """상대 발언 행이 있어도 조각뿐이면 답할 내용이 없다.

    Backend는 빈 전사만 제외하므로 "네." 같은 조각 발언은 그대로 온다.
    """

    request = _request(
        aff=[_transcript(1101, stage_order=3, minute=4)],
        neg=[
            _transcript(1201, stage_order=1, minute=0, content="네."),
            _transcript(1202, stage_order=2, minute=2, content="어... 그게..."),
        ],
    )

    assert (
        response_opportunity(request, 101)
        == ResponseOpportunity.NO_OPPONENT_MATERIAL
    )


def test_side_response_opportunity_mirrors_individual_logic() -> None:
    """팀 단위 대응 기회 판정이 개인 P2와 같은 규칙을 따른다."""

    request = _request(
        aff=[_transcript(1101, stage_order=1, minute=0)],
        neg=[_transcript(1201, stage_order=2, minute=2)],
    )
    assert (
        side_response_opportunity(request, TeamSide.AFF)
        == ResponseOpportunity.ONLY_BEFORE_OPPONENT
    )
    assert (
        side_response_opportunity(request, TeamSide.NEG)
        == ResponseOpportunity.POSSIBLE
    )

    fragments_only = _request(
        aff=[_transcript(1101, stage_order=2, minute=2)],
        neg=[_transcript(1201, stage_order=1, minute=0, content="네.")],
    )
    assert (
        side_response_opportunity(fragments_only, TeamSide.AFF)
        == ResponseOpportunity.NO_OPPONENT_MATERIAL
    )


def test_unknown_target_user_is_rejected() -> None:
    """입력에 없는 대상 사용자는 거부한다."""

    request = _request(
        aff=[_transcript(1101, stage_order=1, minute=0)],
        neg=[_transcript(1201, stage_order=2, minute=2)],
    )

    with pytest.raises(ValueError):
        response_opportunity(request, 999)


def test_target_transcripts_are_ordered() -> None:
    """대상 발언을 단계·시각·식별자 순으로 정렬한다."""

    request = _request(
        aff=[
            _transcript(1102, stage_order=3, minute=4),
            _transcript(1101, stage_order=1, minute=0),
        ],
        neg=[_transcript(1201, stage_order=2, minute=2)],
    )

    assert [t.transcript_id for t in target_transcripts(request, 101)] == [
        1101,
        1102,
    ]


@pytest.mark.parametrize(
    ("transcript_count", "expected"),
    [(0, 0), (1, 1), (2, 2), (3, 2), (10, 2)],
)
def test_evidence_limit_is_capped_by_available_transcripts(
    transcript_count: int,
    expected: int,
) -> None:
    """발언 수보다 큰 근거 상한을 알려 주지 않는다."""

    assert criterion_evidence_limit(transcript_count) == expected
