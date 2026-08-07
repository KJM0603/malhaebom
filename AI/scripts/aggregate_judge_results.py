"""run_judge_experiment.py 결과를 보고서 지표로 집계한다.

1차 응답 분류는 서비스의 semantic validator를 그대로 재사용해 실제
파이프라인과 동일한 기준으로 판정한다. 여러 결과 파일을 주면 파일별
섹션과 마지막 비교 표를 출력한다.
"""

from __future__ import annotations

import argparse
from collections import Counter, defaultdict
import json
from pathlib import Path
import sys

AI_DIR = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(AI_DIR))

from pydantic import ValidationError  # noqa: E402

from app.schemas.evaluation import EvaluationRequest, TeamSide  # noqa: E402
from app.schemas.evaluation_generation import (  # noqa: E402
    IndividualEvaluationGenerationResult,
    TeamEvaluationGenerationResult,
)
from app.services.individual_evaluation import (  # noqa: E402
    _validate_generated_individual_result,
)
from app.services.team_evaluation import (  # noqa: E402
    _validate_generated_team_result,
)

GENERATION_CALL_KINDS = {"individual_evaluation", "team_evaluation"}


def _load_debates(cases_path: Path) -> dict[int, EvaluationRequest]:
    payload = json.loads(cases_path.read_text(encoding="utf-8"))
    return {
        debate["debate_room_id"]: EvaluationRequest.model_validate(debate)
        for debate in payload["debates"]
    }


def _ordered_target_transcripts(request: EvaluationRequest, user_id: int):
    return sorted(
        (
            transcript
            for team in request.teams
            for user in team.users
            if user.user_id == user_id
            for transcript in user.transcripts
        ),
        key=lambda t: (t.stage_order, t.spoken_at, t.transcript_id),
    )


def _ordered_side_transcripts(request: EvaluationRequest):
    return {
        team.side: sorted(
            (
                transcript
                for user in team.users
                for transcript in user.transcripts
            ),
            key=lambda t: (t.stage_order, t.spoken_at, t.transcript_id),
        )
        for team in request.teams
    }


def classify_first_attempt(
    record: dict,
    debates: dict[int, EvaluationRequest],
) -> str:
    """재시도 전 1차 응답을 파이프라인과 같은 기준으로 분류한다."""

    generation_calls = [
        call
        for call in record.get("llm_calls", [])
        if call["kind"] in GENERATION_CALL_KINDS
    ]
    if not generation_calls:
        return "no_llm_call"
    first = generation_calls[0]
    if "raw_response" not in first:
        return f"provider_error:{first.get('error_code', 'unknown')}"

    request = debates[record["debate_room_id"]]
    try:
        if record["kind"] == "individual":
            generated = IndividualEvaluationGenerationResult.model_validate_json(
                first["raw_response"]
            )
            _validate_generated_individual_result(
                generated,
                _ordered_target_transcripts(
                    request,
                    record["target_user_id"],
                ),
            )
        else:
            generated = TeamEvaluationGenerationResult.model_validate_json(
                first["raw_response"]
            )
            _validate_generated_team_result(
                generated,
                _ordered_side_transcripts(request),
                ignored_sides=set(),
            )
    except ValidationError:
        return "schema_error"
    except Exception:
        return "semantic_error"
    return "valid"


def _criterion_ratings(record: dict) -> dict[str, str]:
    if record["kind"] == "individual":
        return {
            criterion["criterion_code"]: criterion["rating"]
            for criterion in record["result"]["criteria"]
        }
    ratings: dict[str, str] = {}
    for report in record["result"]["team_reports"]:
        for criterion in report["criteria"]:
            key = f"{report['side']}:{criterion['criterion_code']}"
            ratings[key] = criterion["rating"]
    return ratings


def _repeat_agreement(records: list[dict]) -> tuple[float, int]:
    """기준별 반복 쌍의 등급 일치율을 평균한다.

    최빈 등급 비율은 반복 2회에서 하한이 0.5라 일치율을 과대표시한다.
    반복 쌍 비교는 2회 반복이면 완전 일치 여부와 같고, 3회 이상에서도
    자연스럽게 일반화된다.
    """

    grouped: dict[tuple, list[dict[str, str]]] = defaultdict(list)
    for record in records:
        if record["status"] != "completed":
            continue
        grouped[(record["case_id"], record["kind"])].append(
            _criterion_ratings(record)
        )
    shares: list[float] = []
    for ratings_by_repeat in grouped.values():
        if len(ratings_by_repeat) < 2:
            continue
        for criterion in ratings_by_repeat[0]:
            ratings = [r[criterion] for r in ratings_by_repeat if criterion in r]
            pairs = [
                (first, second)
                for index, first in enumerate(ratings)
                for second in ratings[index + 1 :]
            ]
            if not pairs:
                continue
            shares.append(
                sum(first == second for first, second in pairs) / len(pairs)
            )
    if not shares:
        return float("nan"), 0
    return sum(shares) / len(shares), len(shares)


def _judge_metrics(records: list[dict]) -> dict:
    appropriate = 0
    total = 0
    not_assessable_errors = 0
    evidence_counter: Counter = Counter()
    self_agree = 0
    self_total = 0
    for record in records:
        judge = record.get("judge")
        if not judge:
            continue
        judge_runs = (
            {"_": judge} if isinstance(judge, list) else judge
        )  # individual은 list, team은 side별 dict
        for runs in judge_runs.values():
            first = runs[0]["result"]
            for judgement in first.values():
                total += 1
                if judgement["rating_assessment"] == "appropriate":
                    appropriate += 1
                if judgement["not_assessable_error"]:
                    not_assessable_errors += 1
                evidence_counter[judgement["candidate_evidence_assessment"]] += 1
            if len(runs) >= 2:
                second = runs[1]["result"]
                for key in first:
                    self_total += 1
                    if (
                        first[key]["reference_rating"]
                        == second[key]["reference_rating"]
                    ):
                        self_agree += 1
    return {
        "judged_criteria": total,
        "appropriate_share": (appropriate / total) if total else float("nan"),
        "not_assessable_errors": not_assessable_errors,
        "evidence_assessments": dict(evidence_counter),
        "judge_self_agreement": (
            (self_agree / self_total) if self_total else None
        ),
        "judge_self_agreement_n": self_total,
    }


def _p95(values: list[float]) -> float:
    if not values:
        return float("nan")
    ordered = sorted(values)
    return ordered[min(len(ordered) - 1, int(round(0.95 * (len(ordered) - 1))))]


def summarize(result_path: Path, debates: dict[int, EvaluationRequest]) -> dict:
    payload = json.loads(result_path.read_text(encoding="utf-8"))
    records = payload["records"]
    completed = [r for r in records if r["status"] == "completed"]
    with_calls = [
        r
        for r in records
        if any(
            c["kind"] in GENERATION_CALL_KINDS for c in r.get("llm_calls", [])
        )
    ]
    first_attempt = Counter(
        classify_first_attempt(record, debates) for record in records
    )
    retried = sum(
        1
        for r in with_calls
        if len(
            [c for c in r["llm_calls"] if c["kind"] in GENERATION_CALL_KINDS]
        )
        > 1
    )
    agreement, agreement_n = _repeat_agreement(records)
    elapsed = [r["elapsed_seconds"] for r in completed]
    return {
        "file": result_path.name,
        "meta": payload["run_meta"],
        "records": len(records),
        "completed": len(completed),
        "failed": len(records) - len(completed),
        "first_attempt": dict(first_attempt),
        "first_attempt_valid_share": (
            first_attempt["valid"] / len(with_calls)
            if with_calls
            else float("nan")
        ),
        "retried_records": retried,
        "retried_denominator": len(with_calls),
        "repeat_agreement": agreement,
        "repeat_agreement_n": agreement_n,
        "elapsed_mean": (
            sum(elapsed) / len(elapsed) if elapsed else float("nan")
        ),
        "elapsed_p95": _p95(elapsed),
        "judge": _judge_metrics(records),
    }


def print_report(summary: dict) -> None:
    meta = summary["meta"]
    judge = summary["judge"]
    print(f"\n=== {summary['file']} ===")
    print(
        f"variant={meta['prompt_variant']} rubric={meta['rubric_version']} "
        f"candidate_model={meta['candidate_model']} "
        f"judge_model={meta['judge_model']} repeats={meta['repeats']}"
    )
    print(
        f"records={summary['records']} completed={summary['completed']} "
        f"failed={summary['failed']}"
    )
    print(
        "1차 응답 분류 (분모="
        f"{summary['retried_denominator']}): {summary['first_attempt']}"
    )
    print(
        f"1차 응답 유효율={summary['first_attempt_valid_share']:.2f} "
        f"재시도 발생 레코드={summary['retried_records']}"
    )
    print(
        f"반복 등급 일치율={summary['repeat_agreement']:.2f} "
        f"(기준 수 n={summary['repeat_agreement_n']})"
    )
    print(
        f"처리 시간: 평균={summary['elapsed_mean']:.1f}s "
        f"P95={summary['elapsed_p95']:.1f}s"
    )
    if judge["judged_criteria"]:
        print(
            f"Judge 적합(appropriate) 비율={judge['appropriate_share']:.2f} "
            f"(판정 기준 수={judge['judged_criteria']})"
        )
        print(
            f"판단불가 오판 표시={judge['not_assessable_errors']}건, "
            f"근거 평가 분포={judge['evidence_assessments']}"
        )
        if judge["judge_self_agreement"] is not None:
            print(
                f"Judge 자기 일치율={judge['judge_self_agreement']:.2f} "
                f"(n={judge['judge_self_agreement_n']})"
            )


def parse_args() -> argparse.Namespace:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("results", type=Path, nargs="+")
    parser.add_argument(
        "--cases",
        type=Path,
        default=AI_DIR / "testdata" / "evaluation" / "judge_cases_v1.json",
    )
    parser.add_argument("--json-output", type=Path, default=None)
    return parser.parse_args()


def main() -> int:
    arguments = parse_args()
    debates = _load_debates(arguments.cases)
    summaries = [
        summarize(result_path, debates) for result_path in arguments.results
    ]
    for summary in summaries:
        print_report(summary)
    if arguments.json_output:
        arguments.json_output.write_text(
            json.dumps(summaries, ensure_ascii=False, indent=2, default=str)
            + "\n",
            encoding="utf-8",
        )
        print(f"\njson_output={arguments.json_output}")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
