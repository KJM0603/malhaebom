"""외부 세션에서 받은 Judge 판정 JSON을 검증해 결과 파일에 합친다.

chat 세션에는 strict structured output이 없으므로, 회수한 JSON을 서비스와
동일한 스키마(`IndividualJudgeResult`)와 동일한 근거 index 검증
(`validate_judge_result`)으로 확인한 뒤에만 병합한다. 검증에 실패한 항목은
병합하지 않고 사유를 출력한다.

병합 결과는 러너가 만드는 구조와 같으므로 aggregate_judge_results.py를
그대로 쓸 수 있다.
"""

from __future__ import annotations

import argparse
import json
from pathlib import Path
import re
import sys

AI_DIR = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(AI_DIR))

from pydantic import ValidationError  # noqa: E402

from app.schemas.judge_evaluation import (  # noqa: E402
    IndividualJudgeResult,
    validate_judge_result,
)

# 코드 블록으로 감싸 온 응답도 받아 준다.
_FENCE = re.compile(r"```(?:json)?\s*(.*?)```", re.DOTALL)


def _load_verdict(path: Path) -> dict:
    text = path.read_text(encoding="utf-8").strip()
    match = _FENCE.search(text)
    if match:
        text = match.group(1).strip()
    return json.loads(text)


def import_verdicts(arguments: argparse.Namespace) -> int:
    manifest = json.loads(
        (arguments.verdicts / "manifest.json").read_text(encoding="utf-8")
    )
    payload = json.loads(arguments.results.read_text(encoding="utf-8"))
    records = {
        (record["case_id"], record["repeat"]): record
        for record in payload["records"]
        if record["kind"] == "individual"
    }

    merged = 0
    missing: list[str] = []
    failed: list[tuple[str, str]] = []

    for entry in manifest["entries"]:
        verdict_path = arguments.verdicts / f"{entry['opaque_id']}.json"
        if not verdict_path.exists():
            missing.append(entry["opaque_id"])
            continue
        try:
            raw = _load_verdict(verdict_path)
            result = IndividualJudgeResult.model_validate(raw)
            validate_judge_result(
                result,
                transcript_count=entry["transcript_count"],
            )
        except (ValidationError, ValueError, json.JSONDecodeError) as exc:
            failed.append((entry["opaque_id"], str(exc).splitlines()[0]))
            continue

        record = records.get((entry["case_id"], entry["repeat"]))
        if record is None:
            failed.append((entry["opaque_id"], "matching record not found"))
            continue
        runs = record.setdefault("judge", [])
        runs.append(
            {
                "attempt": entry["judge_pass"],
                "source": arguments.judge_label,
                "result": result.model_dump(mode="json"),
            }
        )
        runs.sort(key=lambda run: run["attempt"])
        merged += 1

    payload["run_meta"]["judge_model"] = arguments.judge_label
    payload["run_meta"]["judge_source"] = "manual-session"
    arguments.output.parent.mkdir(parents=True, exist_ok=True)
    arguments.output.write_text(
        json.dumps(payload, ensure_ascii=False, indent=2) + "\n",
        encoding="utf-8",
    )

    print(f"status=MERGED merged={merged} output={arguments.output}")
    if missing:
        print(f"미회수({len(missing)}): {', '.join(missing)}")
    for opaque_id, reason in failed:
        print(f"검증 실패 {opaque_id}: {reason}")
    return 1 if failed else 0


def parse_args() -> argparse.Namespace:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("results", type=Path)
    parser.add_argument("--verdicts", type=Path, required=True)
    parser.add_argument("--output", type=Path, required=True)
    parser.add_argument("--judge-label", default="claude-opus-5")
    return parser.parse_args()


if __name__ == "__main__":
    raise SystemExit(import_verdicts(parse_args()))
