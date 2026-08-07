"""후보 결과를 사람이 다른 LLM 세션에 붙여 넣을 Judge 프롬프트로 내보낸다.

GMS 크레딧 대신 별도 LLM 세션(예: 새 Claude 세션)에서 판정할 때 쓴다.
블라인드를 유지하기 위해 파일에는 후보 모델명, 루브릭 변형 이름, 케이스
식별자를 넣지 않는다. 대응 관계는 manifest.json에만 기록한다.

chat 세션에는 strict structured output이 없으므로 출력 스키마를 프롬프트에
함께 적어 준다. 회수한 JSON은 import_judge_verdicts.py가 서비스와 동일한
스키마·검증으로 확인한다.
"""

from __future__ import annotations

import argparse
import json
from pathlib import Path
import sys

AI_DIR = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(AI_DIR))

from app.prompts.judge_evaluation import (  # noqa: E402
    build_individual_judge_prompts,
)
from app.schemas.evaluation import EvaluationRequest  # noqa: E402
from app.schemas.judge_evaluation import (  # noqa: E402
    JUDGE_RUBRIC_VERSION,
)
from app.services.debate_structure import target_transcripts  # noqa: E402

OUTPUT_SPEC = """
## 출력 형식

JSON 객체 하나만 반환하세요. 설명이나 인사말을 덧붙이지 마세요.
최상위 키는 `p1`, `p2`, `p3`, `p4` 네 개이며 각 값은 다음 필드를 가집니다.

| 필드 | 값 |
|---|---|
| `reference_rating` | `strong` / `partial` / `needs_improvement` / `not_assessable` 중 하나. 후보 결과를 보기 전에 전사문과 루브릭만으로 내린 본인의 독립 판정 |
| `reference_evidence_indexes` | 위 판정의 근거가 되는 대상 발언 index 배열. 중복 없이. `not_assessable`이면 빈 배열, 그 외에는 최소 1개 |
| `candidate_rating` | 검증 대상 결과에 적힌 등급을 그대로 옮겨 적기 |
| `rating_assessment` | `appropriate` / `too_high` / `too_low` |
| `candidate_evidence_assessment` | `relevant` / `partially_relevant` / `irrelevant` / `no_evidence` |
| `not_assessable_error` | 후보가 판단불가와 개선필요를 바꿔 판정했으면 `true` |
| `feedback_quality` | `strong` / `partial` / `needs_improvement` |
| `reason` | 판정 근거 한두 문장 |

### 예시 (형식 참고용, 내용은 무시하세요)

```json
{
  "p1": {
    "reference_rating": "partial",
    "reference_evidence_indexes": [0],
    "candidate_rating": "strong",
    "rating_assessment": "too_high",
    "candidate_evidence_assessment": "relevant",
    "not_assessable_error": false,
    "feedback_quality": "partial",
    "reason": "주장과 근거는 있으나 연결 설명이 없어 partial이 적절하다."
  },
  "p2": { "...": "동일한 형식" },
  "p3": { "...": "동일한 형식" },
  "p4": { "...": "동일한 형식" }
}
```
""".strip()


def _criteria_summary(record: dict) -> dict[str, dict]:
    """저장된 결과에서 Judge에게 보여 줄 요약만 뽑는다."""

    return {
        criterion["criterion_code"].lower(): {
            "rating": criterion["rating"],
            "observation": criterion["observation"],
            "improvement": criterion["improvement"],
            "evidence_count": len(criterion["transcript_feedbacks"]),
        }
        for criterion in record["result"]["criteria"]
    }


def export(arguments: argparse.Namespace) -> int:
    payload = json.loads(arguments.results.read_text(encoding="utf-8"))
    cases_payload = json.loads(arguments.cases.read_text(encoding="utf-8"))
    debates = {
        debate["debate_room_id"]: EvaluationRequest.model_validate(debate)
        for debate in cases_payload["debates"]
    }

    selected = [
        record
        for record in payload["records"]
        if record["status"] == "completed"
        and record["kind"] == "individual"
        and (arguments.all_repeats or record["repeat"] == 1)
        and (not arguments.case_id or record["case_id"] in arguments.case_id)
    ]
    if not selected:
        print("status=FAILED code=NO_RECORDS")
        return 1

    double_ids = set(arguments.double_case_id or [])
    jobs: list[tuple[dict, int]] = []
    for record in selected:
        jobs.append((record, 1))
        if record["case_id"] in double_ids and record["repeat"] == 1:
            # 같은 입력을 두 번 판정해 Judge 자기 일치율을 잰다.
            # 반드시 서로 다른 세션에서 실행해야 독립 판정이 된다.
            jobs.append((record, 2))

    arguments.output.mkdir(parents=True, exist_ok=True)
    manifest = []
    for index, (record, pass_number) in enumerate(jobs, start=1):
        request = debates[record["debate_room_id"]]
        target_user_id = record["target_user_id"]
        transcripts = target_transcripts(request, target_user_id)
        prompts = build_individual_judge_prompts(
            request,
            target_user_id,
            _criteria_summary(record),
        )
        opaque_id = f"judge-{index:03d}"
        document = (
            f"# {opaque_id}\n\n"
            "아래 지시문과 자료만 사용해 판정하세요. 다른 세션의 내용이나\n"
            "사전 지식을 사용하지 마세요.\n\n"
            "---\n\n## 지시문\n\n"
            f"{prompts.system_prompt}\n\n"
            "---\n\n## 판정 자료\n\n"
            f"{prompts.user_prompt}\n\n"
            "---\n\n"
            f"{OUTPUT_SPEC}\n"
        )
        (arguments.output / f"{opaque_id}.md").write_text(
            document,
            encoding="utf-8",
        )
        manifest.append(
            {
                "opaque_id": opaque_id,
                "case_id": record["case_id"],
                "debate_room_id": record["debate_room_id"],
                "target_user_id": target_user_id,
                "repeat": record["repeat"],
                "judge_pass": pass_number,
                "transcript_count": len(transcripts),
            }
        )

    (arguments.output / "manifest.json").write_text(
        json.dumps(
            {
                "source_results": arguments.results.name,
                "judge_rubric_version": JUDGE_RUBRIC_VERSION,
                "entries": manifest,
            },
            ensure_ascii=False,
            indent=2,
        )
        + "\n",
        encoding="utf-8",
    )
    print(
        f"status=EXPORTED files={len(manifest)} output={arguments.output}\n"
        "각 파일을 새 세션에 하나씩 붙여 넣고, 받은 JSON을 "
        "<opaque_id>.json으로 같은 폴더에 저장하세요."
    )
    return 0


def parse_args() -> argparse.Namespace:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("results", type=Path)
    parser.add_argument(
        "--cases",
        type=Path,
        default=AI_DIR / "testdata" / "evaluation" / "judge_cases_v1.json",
    )
    parser.add_argument("--output", type=Path, required=True)
    parser.add_argument("--case-id", action="append")
    parser.add_argument(
        "--double-case-id",
        action="append",
        help="자기 일치율 측정을 위해 두 번 판정할 케이스 (다른 세션에서 실행)",
    )
    parser.add_argument("--all-repeats", action="store_true")
    return parser.parse_args()


if __name__ == "__main__":
    raise SystemExit(export(parse_args()))
