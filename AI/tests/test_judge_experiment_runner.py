"""실험 러너·집계 스크립트의 헬퍼 단위 테스트 (GMS 호출 없음)."""

import asyncio
import json
from pathlib import Path
import sys

import pytest

AI_DIR = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(AI_DIR / "scripts"))

import aggregate_judge_results as aggregator  # noqa: E402
import run_judge_experiment as runner  # noqa: E402

from app.errors import EvaluationProviderError  # noqa: E402
from app.schemas.evaluation import EvaluationRequest  # noqa: E402

CASES_PATH = AI_DIR / "testdata" / "evaluation" / "judge_cases_v1.json"
SNAPSHOT_DIR = AI_DIR / "testdata" / "evaluation" / "prompts" / "baseline_v0"


def _cases_payload() -> dict:
    return json.loads(CASES_PATH.read_text(encoding="utf-8"))


def _debate(debate_room_id: int) -> EvaluationRequest:
    payload = _cases_payload()
    return EvaluationRequest.model_validate(
        next(
            debate
            for debate in payload["debates"]
            if debate["debate_room_id"] == debate_room_id
        )
    )


class _FakeInnerClient:
    def __init__(self, responses: list[str | Exception]) -> None:
        self.responses = list(responses)

    async def generate_individual_evaluation(
        self,
        *,
        system_prompt: str,
        user_prompt: str,
    ) -> str:
        item = self.responses.pop(0)
        if isinstance(item, Exception):
            raise item
        return item


def test_instrumented_client_records_raw_and_errors() -> None:
    """1차 시도 원문·오류 코드·호출 횟수를 기록하고 reset으로 비운다."""

    client = runner.InstrumentedEvaluationClient(
        _FakeInnerClient(
            ["{}", EvaluationProviderError(retryable=True)]
        )
    )

    async def scenario() -> None:
        raw = await client.generate_individual_evaluation(
            system_prompt="s",
            user_prompt="u",
        )
        assert raw == "{}"
        with pytest.raises(EvaluationProviderError):
            await client.generate_individual_evaluation(
                system_prompt="s",
                user_prompt="u",
            )

    asyncio.run(scenario())
    calls = client.reset()
    assert len(calls) == 2
    assert calls[0]["raw_response"] == "{}"
    assert calls[0]["kind"] == "individual_evaluation"
    assert "prompt_sha256" in calls[0]
    assert calls[1]["error_code"]
    assert client.reset() == []


def test_baseline_prompt_loader_uses_snapshot_files() -> None:
    """baseline 변형이 스냅샷 프롬프트를 그대로 로드한다."""

    payload = _cases_payload()
    case_id_by_room = {
        case["debate_room_id"]: case["case_id"] for case in payload["cases"]
    }
    original_individual = (
        runner.individual_module.build_individual_evaluation_prompts
    )
    original_team = runner.team_module.build_team_evaluation_prompts
    try:
        runner._install_baseline_prompts(case_id_by_room)
        request = _debate(9004)
        prompts = runner.individual_module.build_individual_evaluation_prompts(
            request,
            101,
        )
        expected = (
            SNAPSHOT_DIR / "case-04-user-101-system.txt"
        ).read_text(encoding="utf-8")
        assert prompts.system_prompt == expected
        # 스냅샷은 candidate 루브릭 추가분을 포함하지 않아야 한다.
        assert "등급 판정 절차" not in prompts.system_prompt
        team_prompts = runner.team_module.build_team_evaluation_prompts(request)
        assert "[진영=AFF]" in team_prompts.user_prompt
    finally:
        runner.individual_module.build_individual_evaluation_prompts = (
            original_individual
        )
        runner.team_module.build_team_evaluation_prompts = original_team


def test_criteria_summary_maps_transcript_ids_to_indexes() -> None:
    """Judge에 전달하는 요약이 transcript_id를 입력 순번으로 되돌린다."""

    from app.schemas.evaluation import (
        IndividualCriterionCode,
        IndividualCriterionResult,
        Rating,
        TranscriptFeedback,
    )

    request = _debate(9004)
    transcripts = runner._target_transcripts(request, 101)
    criteria = [
        IndividualCriterionResult(
            criterion_code=code,
            rating=Rating.PARTIAL,
            observation="관찰이에요.",
            improvement="개선해 보세요.",
            transcript_feedbacks=[
                TranscriptFeedback(
                    transcript_id=transcripts[-1].transcript_id,
                    quoted_text=transcripts[-1].content,
                    observation="근거 관찰이에요.",
                    improvement="근거 개선이에요.",
                    suggested_phrase=None,
                )
            ],
        )
        for code in IndividualCriterionCode
    ]
    id_to_index = {
        transcript.transcript_id: index
        for index, transcript in enumerate(transcripts)
    }

    summary = runner._criteria_summary(criteria, id_to_index)

    assert set(summary) == {"p1", "p2", "p3", "p4"}
    assert summary["p1"]["evidence_indexes"] == [len(transcripts) - 1]
    assert summary["p1"]["rating"] == "partial"


def _generated_individual_payload(evidence_index: int) -> str:
    criterion = {
        "observation": "핵심 행동을 일부 수행했어요.",
        "improvement": "연결 설명을 덧붙여 보세요.",
        "rating": "partial",
        "evidence_feedbacks": [
            {
                "transcript_index": evidence_index,
                "observation": "대표 행동이 확인돼요.",
                "improvement": "한 문장 더 설명해 보세요.",
                "suggested_phrase": None,
            }
        ],
    }
    metric_codes = [
        "claim_evidence",
        "explained_link",
        "source_context",
        "direct_response",
        "topic_shift",
        "accurate_rebuttal",
        "revision_use",
        "clarity",
        "respectful_response",
    ]
    return json.dumps(
        {
            "priority_improvement": "근거 연결을 더 설명해 보세요.",
            **{f"p{number}": criterion for number in range(1, 5)},
            "utterance_feedbacks": [
                {
                    "transcript_index": 0,
                    "p1": {
                        "observation": "주장이 확인돼요.",
                        "improvement": "근거를 이어 보세요.",
                        "suggested_phrase": None,
                    },
                    "p2": None,
                    "p3": None,
                    "p4": None,
                }
            ],
            "growth_metrics": [
                {
                    "metric_code": code,
                    "success_count": 0,
                    "opportunity_count": 0,
                    "evidence_transcript_indexes": [],
                }
                for code in metric_codes
            ],
        },
        ensure_ascii=False,
    )


def test_classify_first_attempt_uses_pipeline_validators() -> None:
    """1차 응답 분류가 파이프라인 semantic validator와 같은 기준을 쓴다."""

    debates = aggregator._load_debates(CASES_PATH)

    def record(raw: str) -> dict:
        return {
            "case_id": "case-04",
            "debate_room_id": 9004,
            "kind": "individual",
            "target_user_id": 101,
            "status": "completed",
            "llm_calls": [
                {"kind": "individual_evaluation", "raw_response": raw}
            ],
        }

    assert (
        aggregator.classify_first_attempt(
            record(_generated_individual_payload(0)),
            debates,
        )
        == "valid"
    )
    assert (
        aggregator.classify_first_attempt(
            record(_generated_individual_payload(99)),
            debates,
        )
        == "semantic_error"
    )
    assert (
        aggregator.classify_first_attempt(record("not-json"), debates)
        == "schema_error"
    )
    assert (
        aggregator.classify_first_attempt(
            {
                "case_id": "case-01",
                "debate_room_id": 9001,
                "kind": "individual",
                "target_user_id": 101,
                "status": "completed",
                "llm_calls": [],
            },
            debates,
        )
        == "no_llm_call"
    )


def test_repeat_agreement_counts_pairwise_share() -> None:
    """반복 등급 일치율이 반복 쌍 일치 비율의 평균으로 계산된다.

    최빈 등급 비율은 반복 2회에서 하한이 0.5라 과대표시된다.
    """

    def record(repeat: int, p1_rating: str) -> dict:
        return {
            "case_id": "case-04",
            "kind": "individual",
            "status": "completed",
            "repeat": repeat,
            "result": {
                "criteria": [
                    {"criterion_code": "P1", "rating": p1_rating},
                    {"criterion_code": "P2", "rating": "partial"},
                ]
            },
        }

    agreement, count = aggregator._repeat_agreement(
        [record(1, "strong"), record(2, "strong"), record(3, "partial")]
    )
    # P1 쌍: (s,s) (s,p) (s,p) → 1/3, P2 쌍: 3/3 → 평균 (1/3 + 1) / 2
    assert count == 2
    assert agreement == pytest.approx((1 / 3 + 1) / 2)

    two_repeat, count = aggregator._repeat_agreement(
        [record(1, "strong"), record(2, "partial")]
    )
    # 반복 2회면 완전 일치 여부와 같다: P1 0/1, P2 1/1
    assert count == 2
    assert two_repeat == pytest.approx(0.5)
