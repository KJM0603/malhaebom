"""Validate task result Markdown files for the repository agent harness."""

from __future__ import annotations

import argparse
import re
import sys
from pathlib import Path


REPO_ROOT = Path(__file__).resolve().parents[2]
RESULT_ROOT = REPO_ROOT / "docs" / "agent-results"
SKILL_TYPES = {
    "feature-development",
    "bug-fix",
    "refactor",
    "documentation",
    "verification",
}
STATUSES = {"planned", "in_progress", "completed", "partial", "blocked"}
FILENAME_PATTERN = re.compile(
    r"^(?P<date>\d{8})-(?P<time>\d{4})-(?P<issue>\d+)-(?P<task_order>\d{2})-(?P<title>[a-z0-9]+(?:-[a-z0-9]+)*)\.md$"
)
DATE_PATTERN = re.compile(r"^\d{4}-\d{2}-\d{2}$")
REQUIRED_HEADINGS = (
    "## 작업 목표",
    "## 변경 범위",
    "## 제외 범위",
    "## 관련 파일과 기존 동작",
    "## 완료 조건",
    "## 작업 계획",
    "## 요약",
    "## 변경 사항",
    "## 수정·추가 파일",
    "## 실행한 검증 명령과 결과",
    "## 실패·미검증·환경 제한",
    "## 남은 문제와 다음 작업",
    "## 데이터·권한·외부 접근 여부",
)
TYPE_HEADINGS = {
    "feature-development": ("## 동작/API 변경", "## 호환성 영향"),
    "bug-fix": ("## 재현 방법", "## 원인", "## 회귀 방지"),
    "refactor": ("## 보존해야 할 동작", "## 구조 변경", "## 영향 범위"),
    "documentation": ("## 대상 독자와 문서 목적", "## 변경된 규칙", "## 링크·참조 점검"),
    "verification": ("## 검사 범위", "## 명령별 결과", "## 환경 제약"),
}
PLACEHOLDER_PATTERNS = ("<!--", "TODO", "TBD", "<skill-type>", "<numeric-issue-number>")


def parse_frontmatter(content: str) -> tuple[dict[str, str], list[str]]:
    lines = content.splitlines()
    if not lines or lines[0].strip() != "---":
        return {}, ["frontmatter가 파일 첫 줄에서 시작하지 않습니다."]

    try:
        end = lines.index("---", 1)
    except ValueError:
        return {}, ["frontmatter 종료 구분자가 없습니다."]

    values: dict[str, str] = {}
    errors: list[str] = []
    for line in lines[1:end]:
        if not line.strip():
            continue
        if ":" not in line:
            errors.append(f"frontmatter 형식이 잘못되었습니다: {line}")
            continue
        key, value = line.split(":", 1)
        values[key.strip()] = value.strip().strip('"\'')
    return values, errors


def section_body(content: str, heading: str) -> str:
    lines = content.splitlines()
    try:
        start = lines.index(heading) + 1
    except ValueError:
        return ""

    end = len(lines)
    for index in range(start, len(lines)):
        if lines[index].startswith("## "):
            end = index
            break
    return "\n".join(lines[start:end]).strip()


def validate_report(path: Path, expected_type: str | None = None) -> list[str]:
    errors: list[str] = []
    try:
        relative = path.resolve().relative_to(REPO_ROOT)
    except ValueError:
        return ["결과 파일은 저장소 내부에 있어야 합니다."]

    parts = relative.parts
    if len(parts) != 4 or parts[:2] != ("docs", "agent-results"):
        errors.append("결과 파일은 docs/agent-results/<작업유형>/<파일>.md 경로에 있어야 합니다.")
        return errors

    report_type = parts[2]
    if report_type not in SKILL_TYPES:
        errors.append(f"지원하지 않는 작업 유형입니다: {report_type}")
    if expected_type and report_type != expected_type:
        errors.append(f"경로 작업 유형과 --type이 다릅니다: {report_type} != {expected_type}")

    match = FILENAME_PATTERN.fullmatch(parts[3])
    if not match:
        errors.append(
            "파일명은 YYYYMMDD-HHmm-숫자형이슈번호-두자리작업순서-영문하이픈제목.md 형식이어야 합니다."
        )

    try:
        content = path.read_text(encoding="utf-8")
    except OSError as exc:
        return errors + [f"결과 파일을 읽을 수 없습니다: {exc}"]

    metadata, frontmatter_errors = parse_frontmatter(content)
    errors.extend(frontmatter_errors)
    required_metadata = ("skill", "status", "date", "scope", "issue", "task_order")
    for key in required_metadata:
        if not metadata.get(key):
            errors.append(f"frontmatter 필드가 없습니다: {key}")

    if metadata.get("skill") != report_type:
        errors.append("frontmatter의 skill과 결과 경로의 작업 유형이 다릅니다.")
    if metadata.get("status") not in STATUSES:
        errors.append("status는 planned, in_progress, completed, partial, blocked 중 하나여야 합니다.")
    if metadata.get("date") and not DATE_PATTERN.fullmatch(metadata["date"]):
        errors.append("date는 YYYY-MM-DD 형식이어야 합니다.")
    if metadata.get("issue") and not metadata["issue"].isdigit():
        errors.append("issue는 숫자만 허용됩니다.")
    if metadata.get("task_order") and not re.fullmatch(r"\d{2}", metadata["task_order"]):
        errors.append("task_order는 두 자리 숫자여야 합니다.")

    if match:
        groups = match.groupdict()
        if metadata.get("issue") and metadata["issue"] != groups["issue"]:
            errors.append("frontmatter issue와 파일명의 이슈번호가 다릅니다.")
        if metadata.get("task_order") and metadata["task_order"] != groups["task_order"]:
            errors.append("frontmatter task_order와 파일명의 작업순서가 다릅니다.")

    headings = REQUIRED_HEADINGS + TYPE_HEADINGS.get(report_type, ())
    for heading in headings:
        if heading not in content:
            errors.append(f"필수 섹션이 없습니다: {heading}")
        elif not section_body(content, heading):
            errors.append(f"필수 섹션의 내용이 비어 있습니다: {heading}")

    for placeholder in PLACEHOLDER_PATTERNS:
        if placeholder in content:
            errors.append(f"placeholder가 남아 있습니다: {placeholder}")

    return errors


def parse_args() -> argparse.Namespace:
    parser = argparse.ArgumentParser(description="Validate agent work-record Markdown files.")
    parser.add_argument("--file", type=Path, help="검증할 작업 기록 Markdown 파일")
    parser.add_argument("--type", choices=sorted(SKILL_TYPES), help="결과 작업 유형")
    parser.add_argument("--all", action="store_true", help="모든 결과 Markdown 파일을 검증")
    return parser.parse_args()


def main() -> int:
    args = parse_args()
    if args.all and (args.file or args.type):
        print("--all은 --file 또는 --type과 함께 사용할 수 없습니다.")
        return 1
    if not args.all and not args.file:
        print("--file 또는 --all 중 하나를 지정해야 합니다.")
        return 1

    if args.all:
        files = sorted(
            path
            for skill_type in SKILL_TYPES
            for path in (RESULT_ROOT / skill_type).glob("*.md")
        )
        if not files:
            print("검증할 결과 파일이 없습니다.")
            return 0
    else:
        files = [args.file if args.file.is_absolute() else REPO_ROOT / args.file]

    failed = False
    for path in files:
        errors = validate_report(path, args.type)
        if errors:
            failed = True
            print(f"[FAILED] {path}")
            for error in errors:
                print(f"- {error}")
        else:
            print(f"[PASSED] {path}")
    return 1 if failed else 0


if __name__ == "__main__":
    raise SystemExit(main())
