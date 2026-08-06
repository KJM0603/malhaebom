"""합성 케이스별 렌더링된 평가 프롬프트를 파일로 고정한다.

baseline 루브릭 실험은 이 스냅샷을 그대로 로드해 사용하므로,
루브릭(프롬프트)을 변경하기 전에 실행해야 한다. system prompt만
저장하면 user prompt 생성 방식 차이를 놓치므로 둘 다 저장한다.
"""

from __future__ import annotations

import argparse
from datetime import datetime, timezone
import hashlib
import json
from pathlib import Path
import subprocess
import sys

AI_DIR = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(AI_DIR))

from app.prompts.individual_evaluation import (  # noqa: E402
    build_individual_evaluation_prompts,
)
from app.prompts.team_evaluation import (  # noqa: E402
    build_team_evaluation_prompts,
)
from app.schemas.evaluation import EvaluationRequest  # noqa: E402


def _git_commit_hash() -> str:
    try:
        return subprocess.run(
            ["git", "rev-parse", "--short", "HEAD"],
            capture_output=True,
            text=True,
            check=True,
            cwd=AI_DIR,
        ).stdout.strip()
    except (OSError, subprocess.CalledProcessError):
        return "unknown"


def snapshot_prompts(cases_path: Path, output_dir: Path) -> int:
    """케이스별 팀·대상 사용자 프롬프트를 렌더링해 저장한다."""

    raw_text = cases_path.read_text(encoding="utf-8")
    payload = json.loads(raw_text)
    debates = {
        debate["debate_room_id"]: EvaluationRequest.model_validate(debate)
        for debate in payload["debates"]
    }

    output_dir.mkdir(parents=True, exist_ok=True)
    written_files: list[str] = []

    def write(name: str, content: str) -> None:
        (output_dir / name).write_text(content, encoding="utf-8")
        written_files.append(name)

    for case in payload["cases"]:
        case_id = case["case_id"]
        request = debates[case["debate_room_id"]]
        target_user_id = case["target_user_id"]

        team_prompts = build_team_evaluation_prompts(request)
        write(f"{case_id}-team-system.txt", team_prompts.system_prompt)
        write(f"{case_id}-team-user.txt", team_prompts.user_prompt)

        individual_prompts = build_individual_evaluation_prompts(
            request,
            target_user_id,
        )
        write(
            f"{case_id}-user-{target_user_id}-system.txt",
            individual_prompts.system_prompt,
        )
        write(
            f"{case_id}-user-{target_user_id}-user.txt",
            individual_prompts.user_prompt,
        )
        print(f"status=SNAPSHOTTED case={case_id}")

    metadata = {
        "rubric_version": "baseline-rubric-v0",
        "source_commit": _git_commit_hash(),
        "generated_at": datetime.now(timezone.utc).isoformat(),
        "cases_file": cases_path.name,
        "cases_sha256": hashlib.sha256(raw_text.encode("utf-8")).hexdigest(),
        "files": sorted(written_files),
    }
    (output_dir / "metadata.json").write_text(
        json.dumps(metadata, ensure_ascii=False, indent=2) + "\n",
        encoding="utf-8",
    )
    print(f"status=ALL_COMPLETED files={len(written_files)} output={output_dir}")
    return 0


def parse_args() -> argparse.Namespace:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument(
        "--cases",
        type=Path,
        default=AI_DIR / "testdata" / "evaluation" / "judge_cases_v1.json",
    )
    parser.add_argument(
        "--output",
        type=Path,
        default=AI_DIR / "testdata" / "evaluation" / "prompts" / "baseline_v0",
    )
    return parser.parse_args()


if __name__ == "__main__":
    arguments = parse_args()
    raise SystemExit(snapshot_prompts(arguments.cases, arguments.output))
