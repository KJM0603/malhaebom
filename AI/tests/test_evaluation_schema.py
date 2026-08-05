"""v1.9 평가 결과 스키마 검증 테스트."""

import pytest
from pydantic import ValidationError

from app.schemas.evaluation import (
    EvaluationResult,
    IndividualCriterionResult,
    IndividualEvaluationBatchResult,
    IndividualUtteranceFeedback,
    TeamCriterionResult,
)


def _criterion(code: str) -> dict[str, object]:
    return {
        "criterion_code": code,
        "rating": "partial",
        "observation": "발언에서 관찰한 내용입니다.",
        "improvement": "다음 토론에서 실행할 개선 행동입니다.",
        "transcript_feedbacks": [],
    }


def _valid_result() -> dict[str, object]:
    return {
        "debate_room_id": 1,
        "team_reports": [
            {
                "team_name": "찬성팀",
                "side": "AFF",
                "strategy_summary": "핵심 주장과 사례를 연결했습니다.",
                "priority_improvement": "근거의 출처를 구체화합니다.",
                "criteria": [_criterion(f"T{number}") for number in range(1, 5)],
            },
            {
                "team_name": "반대팀",
                "side": "NEG",
                "strategy_summary": "상대 주장의 예외를 중심으로 반박했습니다.",
                "priority_improvement": "대안의 실행 방법을 설명합니다.",
                "criteria": [_criterion(f"T{number}") for number in range(1, 5)],
            },
        ],
        "individual_reports": [
            {
                "user_id": 101,
                "priority_improvement": "근거와 주장의 연결을 설명합니다.",
                "criteria": [_criterion(f"P{number}") for number in range(1, 5)],
            }
        ],
    }


def test_evaluation_result_accepts_complete_v19_contract() -> None:
    """양 팀과 개인별 필수 평가 기준을 모두 허용한다."""

    result = EvaluationResult.model_validate(_valid_result())

    assert result.debate_room_id == 1
    assert [report.side for report in result.team_reports] == ["AFF", "NEG"]
    assert len(result.individual_reports[0].criteria) == 4


def test_evaluation_result_rejects_duplicate_team_criterion() -> None:
    """T1~T4 중복이나 누락을 거부한다."""

    payload = _valid_result()
    team_reports = payload["team_reports"]
    assert isinstance(team_reports, list)
    first_report = team_reports[0]
    assert isinstance(first_report, dict)
    first_report["criteria"] = [
        _criterion("T1"),
        _criterion("T1"),
        _criterion("T2"),
        _criterion("T3"),
    ]

    with pytest.raises(ValidationError, match="T1-T4 exactly once"):
        EvaluationResult.model_validate(payload)


def test_evaluation_result_rejects_duplicate_individual_criterion() -> None:
    """P1~P4 중복이나 누락을 거부한다."""

    payload = _valid_result()
    individual_reports = payload["individual_reports"]
    assert isinstance(individual_reports, list)
    first_report = individual_reports[0]
    assert isinstance(first_report, dict)
    first_report["criteria"] = [
        _criterion("P1"),
        _criterion("P1"),
        _criterion("P2"),
        _criterion("P3"),
    ]

    with pytest.raises(ValidationError, match="P1-P4 exactly once"):
        EvaluationResult.model_validate(payload)


def test_team_criterion_rejects_more_than_two_transcript_feedbacks() -> None:
    """기준별 대표 근거는 최대 두 개만 허용한다."""

    payload = _criterion("T1")
    payload["transcript_feedbacks"] = [
        {
            "transcript_id": transcript_id,
            "quoted_text": f"근거 발언 {transcript_id}",
            "observation": "관찰 내용",
            "improvement": "개선 내용",
        }
        for transcript_id in (1, 2, 3)
    ]

    with pytest.raises(ValidationError, match="at most 2 items"):
        TeamCriterionResult.model_validate(payload)


def test_not_assessable_team_criterion_rejects_transcript_feedback() -> None:
    """판단 불가 기준에는 수행 근거 발언을 연결하지 않는다."""

    payload = _criterion("T1")
    payload["rating"] = "not_assessable"
    payload["transcript_feedbacks"] = [
        {
            "transcript_id": 1,
            "quoted_text": "근거 발언",
            "observation": "관찰 내용",
            "improvement": "개선 내용",
        }
    ]

    with pytest.raises(
        ValidationError,
        match="must not contain transcript feedbacks",
    ):
        TeamCriterionResult.model_validate(payload)


def test_individual_criterion_rejects_more_than_two_transcript_feedbacks() -> None:
    """개인 기준도 대표 근거를 최대 두 개만 허용한다."""

    payload = _criterion("P1")
    payload["transcript_feedbacks"] = [
        {
            "transcript_id": transcript_id,
            "quoted_text": f"근거 발언 {transcript_id}",
            "observation": "관찰 내용",
            "improvement": "개선 내용",
        }
        for transcript_id in (1, 2, 3)
    ]

    with pytest.raises(ValidationError, match="at most 2 items"):
        IndividualCriterionResult.model_validate(payload)


def test_not_assessable_individual_criterion_rejects_feedback() -> None:
    """판단 불가 개인 기준에는 수행 근거 발언을 연결하지 않는다."""

    payload = _criterion("P1")
    payload["rating"] = "not_assessable"
    payload["transcript_feedbacks"] = [
        {
            "transcript_id": 1,
            "quoted_text": "근거 발언",
            "observation": "관찰 내용",
            "improvement": "개선 내용",
        }
    ]

    with pytest.raises(
        ValidationError,
        match="must not contain transcript feedbacks",
    ):
        IndividualCriterionResult.model_validate(payload)


def test_individual_batch_rejects_duplicate_user() -> None:
    """개인 평가 batch에서 같은 사용자의 결과 중복을 거부한다."""

    report = {
        "user_id": 101,
        "priority_improvement": "근거 연결을 보완합니다.",
        "criteria": [_criterion(f"P{number}") for number in range(1, 5)],
    }

    with pytest.raises(ValidationError, match="user_id values must be unique"):
        IndividualEvaluationBatchResult.model_validate(
            {
                "debate_room_id": 1,
                "individual_reports": [report, report],
            }
        )


def test_utterance_feedback_requires_at_least_one_feedback() -> None:
    """판단 불가 발언도 observation을 가진 피드백 한 건이 필요하다."""

    with pytest.raises(
        ValidationError,
        match="at least 1 item",
    ):
        IndividualUtteranceFeedback.model_validate(
            {
                "transcript_id": 11,
                "feedbacks": [],
            }
        )
