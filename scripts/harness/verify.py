"""Run the repository's safe, deterministic validation checks.

The default checks do not download models, access external APIs, use a GPU,
or read real recordings. The script uses only Python's standard library.
"""

from __future__ import annotations

import argparse
import importlib.util
import json
import os
import re
import shutil
import subprocess
import sys
import time
from dataclasses import asdict, dataclass
from pathlib import Path
from typing import Sequence


REPO_ROOT = Path(__file__).resolve().parents[2]
AI_ROOT = REPO_ROOT / "AI"
BACKEND_ROOT = REPO_ROOT / "backend"
SECRET_PATTERN = re.compile(
    r"(?i)(token|secret|password|api[_-]?key)\s*[:=]\s*[^\s,;]+"
)


@dataclass
class CheckResult:
    name: str
    status: str
    command: list[str]
    returncode: int | None = None
    duration_seconds: float = 0.0
    output: str = ""
    reason: str = ""


def redact(value: str) -> str:
    """Remove common secret-shaped values before displaying command output."""

    return SECRET_PATTERN.sub(lambda match: f"{match.group(1)}=[REDACTED]", value)


def command_display(command: Sequence[str]) -> list[str]:
    return [redact(part) for part in command]


def run_command(
    name: str,
    command: Sequence[str],
    cwd: Path,
    *,
    env: dict[str, str] | None = None,
) -> CheckResult:
    started = time.monotonic()
    try:
        completed = subprocess.run(
            list(command),
            cwd=cwd,
            env=env,
            capture_output=True,
            text=True,
            encoding="utf-8",
            errors="replace",
            check=False,
        )
    except FileNotFoundError as exc:
        return CheckResult(
            name=name,
            status="blocked",
            command=command_display(command),
            duration_seconds=round(time.monotonic() - started, 3),
            reason=f"실행 파일을 찾을 수 없습니다: {exc.filename}",
        )
    except OSError as exc:
        return CheckResult(
            name=name,
            status="blocked",
            command=command_display(command),
            duration_seconds=round(time.monotonic() - started, 3),
            reason=f"명령을 실행할 수 없습니다: {exc}",
        )

    combined_output = "\n".join(
        part for part in (completed.stdout.strip(), completed.stderr.strip()) if part
    )
    return CheckResult(
        name=name,
        status="passed" if completed.returncode == 0 else "failed",
        command=command_display(command),
        returncode=completed.returncode,
        duration_seconds=round(time.monotonic() - started, 3),
        output=redact(combined_output[-4000:]),
    )


def skipped(name: str, reason: str) -> CheckResult:
    return CheckResult(name=name, status="skipped", command=[], reason=reason)


def ai_checks(include_docker: bool) -> list[CheckResult]:
    results = [
        run_command(
            "ai.python_compile",
            [sys.executable, "-m", "compileall", "-q", str(AI_ROOT)],
            REPO_ROOT,
        )
    ]

    tests_root = AI_ROOT / "tests"
    test_files = (
        [
            path
            for path in tests_root.rglob("*.py")
            if path.name.startswith("test_") or path.name.endswith("_test.py")
        ]
        if tests_root.exists()
        else []
    )
    if test_files:
        pytest_command = [sys.executable, "-m", "pytest", "-q", str(tests_root)]
        if importlib.util.find_spec("pytest") is None:
            results.append(
                CheckResult(
                    name="ai.pytest",
                    status="blocked",
                    command=command_display(pytest_command),
                    reason="pytest가 설치되지 않았습니다. AI/requirements-dev.txt를 확인하세요.",
                )
            )
        else:
            results.append(run_command("ai.pytest", pytest_command, REPO_ROOT))
    else:
        results.append(skipped("ai.pytest", "AI 테스트 파일이 아직 없습니다."))

    if include_docker:
        docker_command = [
            "docker",
            "build",
            "--tag",
            "malhaebom-ai-harness-check",
            str(AI_ROOT),
        ]
        if shutil.which("docker") is None:
            results.append(
                CheckResult(
                    name="ai.docker_build",
                    status="blocked",
                    command=command_display(docker_command),
                    reason="Docker 실행 파일을 찾을 수 없습니다.",
                )
            )
        else:
            daemon_check = subprocess.run(
                ["docker", "info", "--format", "{{.ServerVersion}}"],
                cwd=REPO_ROOT,
                capture_output=True,
                text=True,
                encoding="utf-8",
                errors="replace",
                check=False,
            )
            if daemon_check.returncode != 0:
                results.append(
                    CheckResult(
                        name="ai.docker_build",
                        status="blocked",
                        command=command_display(docker_command),
                        reason="Docker 데몬에 연결할 수 없습니다.",
                    )
                )
            else:
                results.append(run_command("ai.docker_build", docker_command, REPO_ROOT))
    return results


def backend_checks() -> list[CheckResult]:
    wrapper = BACKEND_ROOT / ("gradlew.bat" if os.name == "nt" else "gradlew")
    if not wrapper.exists():
        return [
            CheckResult(
                name="backend.gradle_test",
                status="blocked",
                command=[str(wrapper), "test"],
                reason=f"Gradle Wrapper를 찾을 수 없습니다: {wrapper}",
            )
        ]

    if shutil.which("java") is None:
        return [
            CheckResult(
                name="backend.gradle_test",
                status="blocked",
                command=[str(wrapper), "test"],
                reason="Java 실행 파일을 찾을 수 없습니다. 프로젝트 기준 Java 17이 필요합니다.",
            )
        ]

    command = [str(wrapper), "test"] if os.name == "nt" else ["bash", str(wrapper), "test"]
    return [run_command("backend.gradle_test", command, BACKEND_ROOT)]


def parse_args() -> argparse.Namespace:
    parser = argparse.ArgumentParser(
        description="Run deterministic validation checks for the MalhaeBom repository."
    )
    parser.add_argument(
        "--area",
        choices=("ai", "backend", "all"),
        default="all",
        help="검증할 영역 (기본값: all)",
    )
    parser.add_argument(
        "--docker",
        action="store_true",
        help="AI Docker 이미지를 빌드합니다. 기본 검증에는 포함되지 않습니다.",
    )
    parser.add_argument(
        "--json",
        action="store_true",
        help="결과를 JSON으로 출력합니다.",
    )
    return parser.parse_args()


def print_human(results: list[CheckResult]) -> None:
    for result in results:
        suffix = f" - {result.reason}" if result.reason else ""
        print(f"[{result.status.upper():7}] {result.name}{suffix}")
        if result.output:
            print(result.output)

    counts: dict[str, int] = {}
    for result in results:
        counts[result.status] = counts.get(result.status, 0) + 1
    summary = ", ".join(f"{key}={value}" for key, value in sorted(counts.items()))
    print(f"Summary: {summary}")


def main() -> int:
    args = parse_args()
    results: list[CheckResult] = []
    if args.area in ("ai", "all"):
        results.extend(ai_checks(args.docker))
    if args.area in ("backend", "all"):
        results.extend(backend_checks())

    if args.json:
        print(json.dumps([asdict(result) for result in results], ensure_ascii=False, indent=2))
    else:
        print_human(results)

    return 1 if any(result.status in {"failed", "blocked"} for result in results) else 0


if __name__ == "__main__":
    raise SystemExit(main())
