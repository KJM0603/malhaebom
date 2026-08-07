"""저장된 실험 결과의 학생용 문장을 정책 위반 기준으로 훑는다.

이미 생성된 응답만 읽으므로 LLM을 호출하지 않는다. 자동 검사가 잡는 것은
문체·용어·표기 규칙 위반이며, 등급이 옳은지 같은 내용 판단은 하지 않는다.
정규식은 후보이지 판정이 아니므로 출력은 사람이 확인할 목록이다.
"""

from __future__ import annotations

import argparse
from collections import Counter
import json
from pathlib import Path
import re
import sys

AI_DIR = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(AI_DIR))

# 학생용 문장 규칙(STUDENT_FACING_WRITING_POLICY)에 대응하는 검사들.
_CHECKS: dict[str, re.Pattern[str]] = {
    # 규칙 2: 부드러운 존댓말. 반말·보고서체 종결을 잡는다.
    "보고서체_종결": re.compile(
        r"(?:했다|한다|이다|였다|된다|있다|없다|같다|보인다|함|음)"
        r"\s*(?:[.。]|$)"
    ),
    # 규칙 7: 진영 코드 노출
    "진영코드_노출": re.compile(r"(?<![A-Za-z])(?:AFF|NEG)(?![A-Za-z])"),
    # 규칙 6: JSON 필드명·영문 등급 노출
    "영문등급_노출": re.compile(
        r"\b(?:strong|partial|needs_improvement|not_assessable)\b"
    ),
    "필드명_노출": re.compile(
        r"\b(?:transcript_index|target_index|criterion_code|evidence_feedbacks"
        r"|utterance_feedbacks|growth_metrics|speech_score|rating)\b"
    ),
    # 규칙 5: 평가 전문 용어를 풀어 쓰지 않고 그대로 노출
    "전문용어_노출": re.compile(r"논증|쟁점|맥락|구체성|일관성|수행|종합"),
    # 규칙 3: 개선점은 권유형. 지시·단정형을 잡는다.
    "지시형_개선점": re.compile(r"(?:하라|해라|하시오|할 것)\s*(?:[.。]|$)"),
}

# 사용자에게 그대로 보이는 문자열 필드. quoted_text는 발언 원문이므로 제외한다.
_TEXT_FIELDS = ("observation", "improvement", "suggested_phrase")
_TOP_LEVEL_FIELDS = ("priority_improvement", "strategy_summary")


def _iter_student_text(node: object, path: str = ""):
    """결과 트리에서 학생에게 보이는 문장만 경로와 함께 뽑는다."""

    if isinstance(node, dict):
        for key, value in node.items():
            if key == "quoted_text":
                continue
            child_path = f"{path}.{key}" if path else key
            if key in _TEXT_FIELDS or key in _TOP_LEVEL_FIELDS:
                if isinstance(value, str) and value.strip():
                    yield child_path, value
            else:
                yield from _iter_student_text(value, child_path)
    elif isinstance(node, list):
        for index, item in enumerate(node):
            yield from _iter_student_text(item, f"{path}[{index}]")


def audit(result_paths: list[Path], show: int) -> int:
    findings: list[tuple[str, str, str, str]] = []
    sentence_count = 0
    file_count = 0

    for result_path in result_paths:
        payload = json.loads(result_path.read_text(encoding="utf-8"))
        model = payload["run_meta"]["candidate_model"]
        variant = payload["run_meta"]["prompt_variant"]
        label = f"{variant}/{model}"
        file_count += 1
        for record in payload["records"]:
            if record["status"] != "completed":
                continue
            source = f"{label} {record['case_id']}#{record['repeat']}"
            for field_path, text in _iter_student_text(record["result"]):
                sentence_count += 1
                for check_name, pattern in _CHECKS.items():
                    match = pattern.search(text)
                    if match:
                        findings.append(
                            (check_name, source, field_path, text)
                        )

    print(f"검사 파일 {file_count}개 / 학생용 문장 {sentence_count}건")
    if not findings:
        print("정책 위반 후보 없음")
        return 0

    counts = Counter(name for name, _, _, _ in findings)
    print("\n위반 후보 집계 (분모=문장 수):")
    for name, count in counts.most_common():
        print(f"  {name}: {count}건 / {sentence_count}")

    print(f"\n항목별 예시 (최대 {show}건씩):")
    for name in counts:
        print(f"\n[{name}]")
        shown = 0
        for check_name, source, field_path, text in findings:
            if check_name != name:
                continue
            print(f"  - {source} {field_path}")
            print(f"    {text}")
            shown += 1
            if shown >= show:
                break
    return 0


def parse_args() -> argparse.Namespace:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("results", type=Path, nargs="+")
    parser.add_argument("--show", type=int, default=3)
    return parser.parse_args()


if __name__ == "__main__":
    arguments = parse_args()
    raise SystemExit(audit(arguments.results, arguments.show))
