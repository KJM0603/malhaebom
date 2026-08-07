"""합성 케이스로 후보 모델 평가를 반복 실행하고 Judge로 검증한다.

- 후보/Judge 모델명은 CLI 인자로만 받는다 (하드코딩 금지).
- baseline 변형은 스냅샷 프롬프트를 로드해 서비스의 프롬프트 빌더를
  대체한다. 검증·재시도·조립 파이프라인은 두 변형에서 동일하다.
- executor의 재시도가 구조 오류를 최종 출력에서 차단하므로, 클라이언트를
  래핑해 재시도 전 1차 응답 원문과 호출 횟수를 기록한다. 분류는
  aggregate_judge_results.py가 오프라인으로 수행한다.
"""

from __future__ import annotations

import argparse
import asyncio
from dataclasses import dataclass, field
from datetime import datetime, timezone
import hashlib
import json
from pathlib import Path
import sys
from time import perf_counter

AI_DIR = Path(__file__).resolve().parents[1]
PROJECT_DIR = AI_DIR.parent
sys.path.insert(0, str(AI_DIR))

import app.services.individual_evaluation as individual_module  # noqa: E402
import app.services.team_evaluation as team_module  # noqa: E402
from app.clients.gms_evaluation import GmsEvaluationLlmClient  # noqa: E402
from app.core.config import Settings  # noqa: E402
from app.errors import EvaluationExecutionError  # noqa: E402
from app.prompts.evaluation_policy import (  # noqa: E402
    EVALUATION_RUBRIC_VERSION,
)
from app.prompts.individual_evaluation import (  # noqa: E402
    IndividualEvaluationPrompts,
)
from app.prompts.judge_evaluation import (  # noqa: E402
    build_individual_judge_prompts,
    build_team_judge_prompts,
)
from app.prompts.team_evaluation import TeamEvaluationPrompts  # noqa: E402
from app.schemas.evaluation import (  # noqa: E402
    EvaluationRequest,
    EvaluationTranscript,
    TeamSide,
)
from app.schemas.judge_evaluation import (  # noqa: E402
    JUDGE_RUBRIC_VERSION,
    IndividualJudgeResult,
    TeamJudgeResult,
    validate_judge_result,
)
from app.services.individual_evaluation import (  # noqa: E402
    IndividualEvaluationService,
)
from app.services.structured_llm import StructuredLlmExecutor  # noqa: E402
from app.services.team_evaluation import TeamEvaluationService  # noqa: E402

BASELINE_SNAPSHOT_DIR = (
    AI_DIR / "testdata" / "evaluation" / "prompts" / "baseline_v0"
)
PROMPT_VARIANT_RUBRIC_VERSIONS = {
    "baseline": "baseline-rubric-v0",
    "candidate": EVALUATION_RUBRIC_VERSION,
}


class InstrumentedEvaluationClient:
    """LLM 호출별 원시 응답과 소요 시간을 기록하는 래퍼.

    executor가 재시도를 숨기므로, 한 evaluate 호출에서 이 기록이 2건
    이상이면 1차 시도가 실패한 것이다.
    """

    def __init__(self, inner: GmsEvaluationLlmClient) -> None:
        self._inner = inner
        self.calls: list[dict] = []

    def reset(self) -> list[dict]:
        calls, self.calls = self.calls, []
        return calls

    async def generate_individual_evaluation(
        self,
        *,
        system_prompt: str,
        user_prompt: str,
    ) -> str:
        return await self._record(
            "individual_evaluation",
            self._inner.generate_individual_evaluation,
            system_prompt,
            user_prompt,
        )

    async def generate_team_evaluation(
        self,
        *,
        system_prompt: str,
        user_prompt: str,
    ) -> str:
        return await self._record(
            "team_evaluation",
            self._inner.generate_team_evaluation,
            system_prompt,
            user_prompt,
        )

    async def _record(self, kind, operation, system_prompt, user_prompt):
        started = perf_counter()
        record: dict = {"kind": kind}
        try:
            raw = await operation(
                system_prompt=system_prompt,
                user_prompt=user_prompt,
            )
            record["raw_response"] = raw
            return raw
        except EvaluationExecutionError as exc:
            record["error_code"] = exc.code
            raise
        finally:
            record["elapsed_seconds"] = round(perf_counter() - started, 3)
            record["prompt_sha256"] = _sha256(system_prompt + "\n" + user_prompt)
            self.calls.append(record)


def _sha256(text: str) -> str:
    return hashlib.sha256(text.encode("utf-8")).hexdigest()


def _ordered_transcripts(
    transcripts: list[EvaluationTranscript],
) -> list[EvaluationTranscript]:
    return sorted(
        transcripts,
        key=lambda transcript: (
            transcript.stage_order,
            transcript.spoken_at,
            transcript.transcript_id,
        ),
    )


def _target_transcripts(
    request: EvaluationRequest,
    target_user_id: int,
) -> list[EvaluationTranscript]:
    return _ordered_transcripts(
        [
            transcript
            for team in request.teams
            for user in team.users
            if user.user_id == target_user_id
            for transcript in user.transcripts
        ]
    )


def _side_transcripts(
    request: EvaluationRequest,
    side: TeamSide,
) -> list[EvaluationTranscript]:
    return _ordered_transcripts(
        [
            transcript
            for team in request.teams
            if team.side == side
            for user in team.users
            for transcript in user.transcripts
        ]
    )


def _criteria_summary(criteria, id_to_index: dict[int, int]) -> dict[str, dict]:
    """조립된 결과의 transcript_id를 순번으로 되돌려 Judge에 전달한다."""

    return {
        criterion.criterion_code.value.lower(): {
            "rating": criterion.rating.value,
            "observation": criterion.observation,
            "improvement": criterion.improvement,
            "evidence_indexes": sorted(
                id_to_index[feedback.transcript_id]
                for feedback in criterion.transcript_feedbacks
            ),
        }
        for criterion in criteria
    }


def _install_baseline_prompts(case_id_by_room: dict[int, str]) -> None:
    """서비스의 프롬프트 빌더를 스냅샷 로더로 바꿔 끼운다."""

    def load(name: str) -> str:
        return (BASELINE_SNAPSHOT_DIR / name).read_text(encoding="utf-8")

    def build_individual(request, target_user_id):
        case_id = case_id_by_room[request.debate_room_id]
        return IndividualEvaluationPrompts(
            system_prompt=load(f"{case_id}-user-{target_user_id}-system.txt"),
            user_prompt=load(f"{case_id}-user-{target_user_id}-user.txt"),
        )

    def build_team(request):
        case_id = case_id_by_room[request.debate_room_id]
        return TeamEvaluationPrompts(
            system_prompt=load(f"{case_id}-team-system.txt"),
            user_prompt=load(f"{case_id}-team-user.txt"),
        )

    individual_module.build_individual_evaluation_prompts = build_individual
    team_module.build_team_evaluation_prompts = build_team


@dataclass
class ExperimentContext:
    candidate_client: InstrumentedEvaluationClient
    individual_service: IndividualEvaluationService
    team_service: TeamEvaluationService
    judge_client: GmsEvaluationLlmClient | None
    judge_executor: StructuredLlmExecutor | None
    records: list[dict] = field(default_factory=list)


async def _run_judge(
    context: ExperimentContext,
    *,
    prompts,
    result_schema,
    transcript_count: int,
    repeats: int,
) -> list[dict]:
    judgements = []
    for attempt in range(1, repeats + 1):
        started = perf_counter()
        judged = await context.judge_executor.execute(
            operation=lambda: (
                context.judge_client.generate_individual_judge(
                    system_prompt=prompts.system_prompt,
                    user_prompt=prompts.user_prompt,
                )
                if result_schema is IndividualJudgeResult
                else context.judge_client.generate_team_judge(
                    system_prompt=prompts.system_prompt,
                    user_prompt=prompts.user_prompt,
                )
            ),
            result_schema=result_schema,
            semantic_validator=lambda value: validate_judge_result(
                value,
                transcript_count=transcript_count,
            ),
            operation_name=(
                "individual_judge"
                if result_schema is IndividualJudgeResult
                else "team_judge"
            ),
        )
        judgements.append(
            {
                "attempt": attempt,
                "elapsed_seconds": round(perf_counter() - started, 3),
                "result": judged.model_dump(mode="json"),
            }
        )
    return judgements


async def _run_individual_case(
    context: ExperimentContext,
    *,
    case: dict,
    request: EvaluationRequest,
    repeat: int,
    judge_repeats: int,
) -> None:
    target_user_id = case["target_user_id"]
    transcripts = _target_transcripts(request, target_user_id)
    record: dict = {
        "case_id": case["case_id"],
        "debate_room_id": request.debate_room_id,
        "kind": "individual",
        "target_user_id": target_user_id,
        "repeat": repeat,
        "target_transcript_count": len(transcripts),
    }
    context.candidate_client.reset()
    started = perf_counter()
    try:
        result = await context.individual_service.evaluate_user(
            request,
            target_user_id,
        )
        record["status"] = "completed"
        record["result"] = result.model_dump(mode="json")
    except EvaluationExecutionError as exc:
        record["status"] = "failed"
        record["error_code"] = exc.code
    record["elapsed_seconds"] = round(perf_counter() - started, 3)
    record["llm_calls"] = context.candidate_client.reset()

    if (
        record["status"] == "completed"
        and context.judge_client is not None
        and judge_repeats > 0
    ):
        id_to_index = {
            transcript.transcript_id: index
            for index, transcript in enumerate(transcripts)
        }
        result_model = individual_module.IndividualEvaluationResult.model_validate(
            record["result"]
        )
        summary = _criteria_summary(result_model.criteria, id_to_index)
        prompts = build_individual_judge_prompts(
            request,
            target_user_id,
            summary,
        )
        record["judge"] = await _run_judge(
            context,
            prompts=prompts,
            result_schema=IndividualJudgeResult,
            transcript_count=len(transcripts),
            repeats=judge_repeats,
        )
    context.records.append(record)
    print(
        f"status={record['status'].upper()} case={case['case_id']} "
        f"kind=individual repeat={repeat} "
        f"llm_calls={len(record['llm_calls'])} "
        f"elapsed_seconds={record['elapsed_seconds']}",
        flush=True,
    )


async def _run_team_case(
    context: ExperimentContext,
    *,
    case: dict,
    request: EvaluationRequest,
    repeat: int,
    judge_repeats: int,
) -> None:
    record: dict = {
        "case_id": case["case_id"],
        "debate_room_id": request.debate_room_id,
        "kind": "team",
        "repeat": repeat,
        "side_transcript_counts": {
            side.value: len(_side_transcripts(request, side))
            for side in TeamSide
        },
    }
    context.candidate_client.reset()
    started = perf_counter()
    try:
        result = await context.team_service.evaluate(request)
        record["status"] = "completed"
        record["result"] = result.model_dump(mode="json")
    except EvaluationExecutionError as exc:
        record["status"] = "failed"
        record["error_code"] = exc.code
    record["elapsed_seconds"] = round(perf_counter() - started, 3)
    record["llm_calls"] = context.candidate_client.reset()

    if (
        record["status"] == "completed"
        and context.judge_client is not None
        and judge_repeats > 0
    ):
        record["judge"] = {}
        result_model = team_module.TeamEvaluationBatchResult.model_validate(
            record["result"]
        )
        for report in result_model.team_reports:
            side_rows = _side_transcripts(request, report.side)
            id_to_index = {
                transcript.transcript_id: index
                for index, transcript in enumerate(side_rows)
            }
            summary = _criteria_summary(report.criteria, id_to_index)
            prompts = build_team_judge_prompts(request, report.side, summary)
            record["judge"][report.side.value] = await _run_judge(
                context,
                prompts=prompts,
                result_schema=TeamJudgeResult,
                transcript_count=len(side_rows),
                repeats=judge_repeats,
            )
    context.records.append(record)
    print(
        f"status={record['status'].upper()} case={case['case_id']} "
        f"kind=team repeat={repeat} "
        f"llm_calls={len(record['llm_calls'])} "
        f"elapsed_seconds={record['elapsed_seconds']}",
        flush=True,
    )


async def run_experiment(arguments: argparse.Namespace) -> int:
    cases_text = arguments.cases.read_text(encoding="utf-8")
    payload = json.loads(cases_text)
    debates = {
        debate["debate_room_id"]: EvaluationRequest.model_validate(debate)
        for debate in payload["debates"]
    }
    cases = payload["cases"]
    if arguments.case_id:
        cases = [case for case in cases if case["case_id"] in arguments.case_id]
    if arguments.smoke:
        cases = cases[:1]
    if not cases:
        print("status=FAILED code=EMPTY_CASES")
        return 1

    repeats = 1 if arguments.smoke else arguments.repeats
    case_id_by_room = {
        case["debate_room_id"]: case["case_id"] for case in payload["cases"]
    }
    if arguments.prompt_variant == "baseline":
        _install_baseline_prompts(case_id_by_room)

    candidate_settings = Settings(
        _env_file=PROJECT_DIR / ".env",
        gms_evaluation_model=arguments.candidate_model,
        gms_evaluation_reasoning_effort=arguments.reasoning_effort,
    )
    if not candidate_settings.gms_key:
        print("status=FAILED code=GMS_NOT_CONFIGURED")
        return 1
    candidate_client = InstrumentedEvaluationClient(
        GmsEvaluationLlmClient(candidate_settings)
    )
    executor = StructuredLlmExecutor.from_settings(candidate_settings)

    judge_client = None
    judge_executor = None
    if arguments.judge_model:
        judge_settings = Settings(
            _env_file=PROJECT_DIR / ".env",
            gms_evaluation_model=arguments.judge_model,
        )
        judge_client = GmsEvaluationLlmClient(judge_settings)
        judge_executor = StructuredLlmExecutor.from_settings(judge_settings)

    context = ExperimentContext(
        candidate_client=candidate_client,
        individual_service=IndividualEvaluationService(
            candidate_client,
            executor,
        ),
        team_service=TeamEvaluationService(candidate_client, executor),
        judge_client=judge_client,
        judge_executor=judge_executor,
    )

    # Judge 샘플링: 반복 일치율은 코드가 계산하므로 기본적으로 반복
    # 1회차만 판정하고, --judge-case-id가 있으면 해당 케이스만 판정한다.
    judge_case_ids = (
        set(arguments.judge_case_id)
        if arguments.judge_case_id
        else {case["case_id"] for case in cases}
    )
    judge_eligible_order = [
        case["case_id"]
        for case in cases
        if case["case_id"] in judge_case_ids
    ]
    if arguments.smoke:
        double_judge_cases: set[str] = set()
    elif arguments.judge_double_case_id:
        double_judge_cases = set(arguments.judge_double_case_id)
    else:
        double_judge_cases = set(
            judge_eligible_order[: arguments.judge_double_cases]
        )
    for case in cases:
        request = debates[case["debate_room_id"]]
        for repeat in range(1, repeats + 1):
            judge_eligible = case["case_id"] in judge_case_ids and (
                arguments.judge_all_repeats or repeat == 1
            )
            if not judge_eligible:
                judge_repeats = 0
            elif case["case_id"] in double_judge_cases and repeat == 1:
                judge_repeats = 2
            else:
                judge_repeats = 1
            if arguments.target in ("individual", "both"):
                await _run_individual_case(
                    context,
                    case=case,
                    request=request,
                    repeat=repeat,
                    judge_repeats=judge_repeats,
                )
            if arguments.target in ("team", "both"):
                await _run_team_case(
                    context,
                    case=case,
                    request=request,
                    repeat=repeat,
                    judge_repeats=judge_repeats,
                )

    output = {
        "run_meta": {
            "generated_at": datetime.now(timezone.utc).isoformat(),
            "cases_file": arguments.cases.name,
            "cases_sha256": _sha256(cases_text),
            "prompt_variant": arguments.prompt_variant,
            "rubric_version": PROMPT_VARIANT_RUBRIC_VERSIONS[
                arguments.prompt_variant
            ],
            "judge_rubric_version": JUDGE_RUBRIC_VERSION,
            "candidate_model": arguments.candidate_model,
            "judge_model": arguments.judge_model,
            "repeats": repeats,
            "target": arguments.target,
            "smoke": arguments.smoke,
            "judge_case_ids": sorted(judge_case_ids),
            "judge_double_case_ids": sorted(double_judge_cases),
            "judge_all_repeats": arguments.judge_all_repeats,
            "model_settings": {
                "max_completion_tokens": (
                    candidate_settings.gms_evaluation_max_completion_tokens
                ),
                "attempt_timeout_seconds": (
                    candidate_settings.evaluation_attempt_timeout_seconds
                ),
                "total_timeout_seconds": (
                    candidate_settings.evaluation_total_timeout_seconds
                ),
                "max_attempts": candidate_settings.evaluation_max_attempts,
                "reasoning_effort": (
                    candidate_settings.gms_evaluation_reasoning_effort
                    or "provider-default"
                ),
                "sampling": "provider-default (temperature/top_p/seed 미지정)",
            },
        },
        "records": context.records,
    }
    arguments.output.parent.mkdir(parents=True, exist_ok=True)
    arguments.output.write_text(
        json.dumps(output, ensure_ascii=False, indent=2) + "\n",
        encoding="utf-8",
    )
    failed = sum(
        1 for record in context.records if record["status"] != "completed"
    )
    print(
        f"status=ALL_COMPLETED records={len(context.records)} "
        f"failed={failed} output={arguments.output}",
        flush=True,
    )
    return 0


def parse_args() -> argparse.Namespace:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument(
        "--cases",
        type=Path,
        default=AI_DIR / "testdata" / "evaluation" / "judge_cases_v1.json",
    )
    parser.add_argument("--candidate-model", required=True)
    parser.add_argument(
        "--reasoning-effort",
        default=None,
        help=(
            "추론형 모델용 reasoning_effort (예: minimal). 생략하면 "
            "요청에 포함하지 않는다"
        ),
    )
    parser.add_argument(
        "--judge-model",
        default=None,
        help="생략하면 Judge 단계를 건너뛴다",
    )
    parser.add_argument(
        "--prompt-variant",
        choices=("baseline", "candidate"),
        default="candidate",
    )
    parser.add_argument("--repeats", type=int, default=2, choices=range(1, 6))
    parser.add_argument(
        "--case-id",
        action="append",
        help="반복 지정 가능. 생략하면 전체 케이스",
    )
    parser.add_argument(
        "--target",
        choices=("individual", "team", "both"),
        default="individual",
    )
    parser.add_argument(
        "--judge-case-id",
        action="append",
        help="Judge를 실행할 케이스만 지정 (반복 지정 가능, 생략하면 전체)",
    )
    parser.add_argument(
        "--judge-double-cases",
        type=int,
        default=2,
        help="Judge 자기 일치율 측정을 위해 2회 판정할 케이스 수",
    )
    parser.add_argument(
        "--judge-double-case-id",
        action="append",
        help="자기 일치율용 sentinel 케이스를 명시 지정",
    )
    parser.add_argument(
        "--judge-all-repeats",
        action="store_true",
        help="기본은 반복 1회차만 Judge. 모든 반복을 판정하려면 지정",
    )
    parser.add_argument("--output", type=Path, required=True)
    parser.add_argument(
        "--smoke",
        action="store_true",
        help="케이스 1개 × 반복 1회로 강제 (파이프라인 검증용)",
    )
    return parser.parse_args()


if __name__ == "__main__":
    raise SystemExit(asyncio.run(run_experiment(parse_args())))
