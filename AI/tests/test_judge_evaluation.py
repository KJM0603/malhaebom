"""Judge 스키마 검증 규칙과 Judge 프롬프트 빌더 테스트."""

from datetime import datetime, timedelta

import pytest
from pydantic import ValidationError

from app.prompts.judge_evaluation import (
    build_individual_judge_prompts,
    build_team_judge_prompts,
)
from app.schemas.evaluation import EvaluationRequest, TeamSide
from app.schemas.judge_evaluation import (
    IndividualJudgeResult,
    JudgeCriterionJudgement,
    TeamJudgeResult,
    validate_judge_result,
)


def _judgement(**overrides) -> dict:
    payload = {
        "reference_rating": "partial",
        "reference_evidence_indexes": [0],
        "candidate_rating": "partial",
        "rating_assessment": "appropriate",
        "candidate_evidence_assessment": "relevant",
        "not_assessable_error": False,
        "feedback_quality": "partial",
        "reason": "주장과 근거는 있으나 연결 설명이 부족하다.",
    }
    payload.update(overrides)
    return payload


def _request() -> EvaluationRequest:
    start = datetime(2026, 8, 1, 10, 0, 0)
    return EvaluationRequest.model_validate(
        {
            "debate_room_id": 9001,
            "topic": "교실에 CCTV를 설치해야 한다",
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
                                    "transcript_id": 11,
                                    "role": "찬성 입론",
                                    "stage_order": 1,
                                    "content": "분실 확인을 위해 설치해야 합니다.",
                                    "spoken_at": start,
                                    "ended_at": start + timedelta(minutes=1),
                                },
                                {
                                    "transcript_id": 12,
                                    "role": "찬성 반론",
                                    "stage_order": 3,
                                    "content": "복도 CCTV처럼 관리하면 됩니다.",
                                    "spoken_at": start + timedelta(minutes=4),
                                    "ended_at": start + timedelta(minutes=5),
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
                                    "stage_order": 2,
                                    "content": "사물함 잠금장치가 먼저입니다.",
                                    "spoken_at": start + timedelta(minutes=2),
                                    "ended_at": start + timedelta(minutes=3),
                                }
                            ],
                        }
                    ],
                },
            ],
        }
    )


def _candidate_summary() -> dict:
    return {
        f"p{number}": {
            "rating": "partial",
            "observation": "핵심 행동을 일부 수행했어요.",
            "improvement": "연결 설명을 덧붙여 보세요.",
            "evidence_indexes": [0],
        }
        for number in range(1, 5)
    }


def test_judgement_rejects_duplicate_or_negative_indexes() -> None:
    """중복·음수 근거 순번을 스키마 단계에서 거부한다."""

    with pytest.raises(ValidationError):
        JudgeCriterionJudgement.model_validate(
            _judgement(reference_evidence_indexes=[0, 0])
        )
    with pytest.raises(ValidationError):
        JudgeCriterionJudgement.model_validate(
            _judgement(reference_evidence_indexes=[-1])
        )


def test_judgement_requires_evidence_consistency_with_rating() -> None:
    """판단 불가는 근거를 비우고 평가 가능 등급은 근거를 요구한다."""

    with pytest.raises(ValidationError):
        JudgeCriterionJudgement.model_validate(
            _judgement(
                reference_rating="not_assessable",
                reference_evidence_indexes=[0],
            )
        )
    with pytest.raises(ValidationError):
        JudgeCriterionJudgement.model_validate(
            _judgement(reference_evidence_indexes=[])
        )
    judgement = JudgeCriterionJudgement.model_validate(
        _judgement(
            reference_rating="not_assessable",
            reference_evidence_indexes=[],
        )
    )
    assert judgement.reference_evidence_indexes == []


def test_validate_judge_result_rejects_out_of_range_index() -> None:
    """입력 발언 범위를 벗어난 Judge 근거 순번을 거부한다."""

    result = IndividualJudgeResult.model_validate(
        {f"p{number}": _judgement() for number in range(1, 5)}
    )
    validate_judge_result(result, transcript_count=1)

    outside = IndividualJudgeResult.model_validate(
        {
            **{f"p{number}": _judgement() for number in range(1, 4)},
            "p4": _judgement(reference_evidence_indexes=[3]),
        }
    )
    with pytest.raises(ValueError):
        validate_judge_result(outside, transcript_count=2)

    team_result = TeamJudgeResult.model_validate(
        {f"t{number}": _judgement() for number in range(1, 5)}
    )
    validate_judge_result(team_result, transcript_count=1)
    with pytest.raises(ValueError):
        validate_judge_result(team_result, transcript_count=0)


def test_individual_judge_prompt_marks_target_and_hides_model() -> None:
    """대상 발언에만 순번을 표시하고 모델 정보를 노출하지 않는다."""

    prompts = build_individual_judge_prompts(
        _request(),
        101,
        _candidate_summary(),
    )

    assert "[평가 대상][index=0]" in prompts.user_prompt
    assert "[평가 대상][index=1]" in prompts.user_prompt
    assert "[맥락 참고]" in prompts.user_prompt
    assert "판정 대상 사용자의 발언 순번: [0, 1]" in prompts.user_prompt
    assert "연결 설명을 덧붙여 보세요." in prompts.user_prompt
    assert "후보 모델의 등급을 정답으로 간주하지 마라" in prompts.system_prompt
    assert "등급 판정 절차" in prompts.system_prompt
    # judge-rubric-v1은 공통 규칙을 누락해 조각 발언을 수행 실패로 오판했다.
    # Judge는 후보와 동일한 규칙으로 채점해야 한다.
    assert "자료 부족을 needs_improvement로 평가하지 않는다" in (
        prompts.system_prompt
    )
    assert "한두 단어 수준으로 의미를 확인할 수 없으면" in prompts.system_prompt
    assert "대상 사용자의 수행으로" in prompts.system_prompt
    assert "gpt" not in prompts.user_prompt.lower()
    assert "gpt" not in prompts.system_prompt.lower()


def test_individual_judge_prompt_rejects_unknown_user() -> None:
    """존재하지 않는 대상 사용자를 거부한다."""

    with pytest.raises(ValueError):
        build_individual_judge_prompts(_request(), 999, _candidate_summary())


def test_team_judge_prompt_marks_target_side() -> None:
    """판정 대상 팀 발언에만 순번을 표시한다."""

    summary = {
        f"t{number}": {
            "rating": "partial",
            "observation": "일부 쟁점만 정리했어요.",
            "improvement": "상대 지적을 반영해 보세요.",
            "evidence_indexes": [0],
        }
        for number in range(1, 5)
    }
    prompts = build_team_judge_prompts(_request(), TeamSide.NEG, summary)

    assert "판정 대상 팀: NEG (반대팀)" in prompts.user_prompt
    assert "[판정 대상 팀][index=0]" in prompts.user_prompt
    assert "[상대 팀]" in prompts.user_prompt
    assert "판정 대상 팀의 발언 순번: [0]" in prompts.user_prompt
    assert "자료 부족을 needs_improvement로 평가하지 않는다" in (
        prompts.system_prompt
    )
    assert "대상 팀의 수행으로" in prompts.system_prompt
