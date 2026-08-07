"""상·하위 모델 교차 일치 기반 루브릭 안정성 분석.

같은 루브릭에서 상위(H)·하위(L) 모델의 대표 등급이 얼마나 일치하는지를
이전(R0)·현재(R1) 루브릭 사이에서 비교한다. 대표 등급은 반복 결과의
다수결이며, 유효 결과가 2개 미만이거나 3개가 모두 다르면 unstable이다.

여러 결과 파일을 조건 하나로 합칠 수 있다(예: 기존 2반복 + 추가 1반복).
같은 코드 커밋에서 실행된 파일들만 합쳐야 한다.
"""

from __future__ import annotations

import argparse
from collections import Counter, defaultdict
import json
from pathlib import Path

CRITERIA = ("P1", "P2", "P3", "P4")
NA = "not_assessable"
UNSTABLE = "unstable"

# 등급 차이 분류. 인접 등급은 경미, 두 단계 차이와 판단불가-평가가능
# 교차는 중대다.
_SEVERITY_ORDER = {"strong": 2, "partial": 1, "needs_improvement": 0}


def load_condition(paths: list[Path]) -> dict[tuple[str, str], list[str]]:
    """조건 하나의 결과 파일들에서 (케이스, 기준) → 등급 표본을 모은다."""

    samples: dict[tuple[str, str], list[str]] = defaultdict(list)
    for path in paths:
        payload = json.loads(path.read_text(encoding="utf-8"))
        for record in payload["records"]:
            if record["kind"] != "individual":
                continue
            if record["status"] != "completed":
                continue
            for criterion in record["result"]["criteria"]:
                key = (record["case_id"], criterion["criterion_code"])
                samples[key].append(criterion["rating"])
    return samples


def representative(ratings: list[str]) -> str:
    """반복 표본의 대표 등급. 다수결이며 동률·표본 부족은 unstable."""

    if len(ratings) < 2:
        return UNSTABLE
    counts = Counter(ratings).most_common()
    if counts[0][1] >= 2:
        return counts[0][0]
    return UNSTABLE


def disagreement_severity(h: str, l: str) -> str | None:
    """두 대표 등급의 차이 분류: None(일치)/minor/major."""

    if h == l:
        return None
    if NA in (h, l):
        return "major"
    if abs(_SEVERITY_ORDER[h] - _SEVERITY_ORDER[l]) >= 2:
        return "major"
    return "minor"


def condition_table(
    h_samples: dict[tuple[str, str], list[str]],
    l_samples: dict[tuple[str, str], list[str]],
) -> dict[tuple[str, str], tuple[str, str]]:
    """(케이스, 기준) → (H 대표 등급, L 대표 등급)."""

    keys = sorted(set(h_samples) | set(l_samples))
    return {
        key: (
            representative(h_samples.get(key, [])),
            representative(l_samples.get(key, [])),
        )
        for key in keys
    }


def agreement_metrics(table: dict[tuple[str, str], tuple[str, str]]) -> dict:
    comparable = {
        key: pair
        for key, pair in table.items()
        if UNSTABLE not in pair
    }
    agree = {k: (h, l) for k, (h, l) in comparable.items() if h == l}
    both_na = {k for k, (h, l) in comparable.items() if h == NA and l == NA}
    non_na = {
        k: pair for k, pair in comparable.items() if k not in both_na
    }
    non_na_agree = {k for k, (h, l) in non_na.items() if h == l}

    na_pattern = Counter()
    critical_na = []
    for key, (h, l) in comparable.items():
        h_na, l_na = h == NA, l == NA
        if h_na and l_na:
            na_pattern["both_na"] += 1
        elif h_na or l_na:
            na_pattern["h_only_na" if h_na else "l_only_na"] += 1
            critical_na.append((key, h, l))
        else:
            na_pattern["both_assessable"] += 1

    severities = Counter()
    majors = []
    for key, (h, l) in comparable.items():
        severity = disagreement_severity(h, l)
        if severity:
            severities[severity] += 1
            if severity == "major":
                majors.append((key, h, l))

    distribution = Counter(r for pair in table.values() for r in pair)
    return {
        "total_keys": len(table),
        "unstable": len(table) - len(comparable),
        "comparable": len(comparable),
        "agreement": (
            len(agree) / len(comparable) if comparable else float("nan")
        ),
        "agree_count": len(agree),
        "non_na_comparable": len(non_na),
        "non_na_agreement": (
            len(non_na_agree) / len(non_na) if non_na else float("nan")
        ),
        "non_na_agree_count": len(non_na_agree),
        "na_pattern": dict(na_pattern),
        "critical_na": critical_na,
        "minor_disagreements": severities["minor"],
        "major_disagreements": severities["major"],
        "majors": majors,
        "rating_distribution": dict(distribution),
    }


def transitions(
    r0_table: dict[tuple[str, str], tuple[str, str]],
    r1_table: dict[tuple[str, str], tuple[str, str]],
) -> dict:
    """루브릭 변경에 따른 (케이스, 기준)별 일치 상태 전환."""

    counts = Counter()
    resolved, introduced = [], []
    for key in sorted(set(r0_table) & set(r1_table)):
        pair0, pair1 = r0_table[key], r1_table[key]
        if UNSTABLE in pair0 or UNSTABLE in pair1:
            counts["unstable_either"] += 1
            continue
        was = pair0[0] == pair0[1]
        now = pair1[0] == pair1[1]
        if not was and now:
            counts["resolved"] += 1
            resolved.append((key, pair0, pair1))
        elif was and not now:
            counts["introduced"] += 1
            introduced.append((key, pair0, pair1))
        elif was and now:
            counts["stable_agree"] += 1
        else:
            counts["still_disagree"] += 1
    return {"counts": dict(counts), "resolved": resolved, "introduced": introduced}


def _format_pair(pair: tuple[str, str]) -> str:
    return f"H={pair[0]} / L={pair[1]}"


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    for name in ("r0-h", "r0-l", "r1-h", "r1-l"):
        parser.add_argument(
            f"--{name}",
            type=Path,
            nargs="+",
            required=True,
            help=f"{name.upper()} 조건의 결과 파일(들)",
        )
    arguments = parser.parse_args()

    tables = {}
    for rubric in ("r0", "r1"):
        h = load_condition(getattr(arguments, f"{rubric}_h"))
        l = load_condition(getattr(arguments, f"{rubric}_l"))
        tables[rubric] = condition_table(h, l)

    metrics = {rubric: agreement_metrics(tables[rubric]) for rubric in tables}
    moves = transitions(tables["r0"], tables["r1"])

    for rubric, label in (("r0", "이전 루브릭 R0"), ("r1", "현재 루브릭 R1")):
        m = metrics[rubric]
        print(f"\n=== {label} ===")
        print(
            f"기준 {m['total_keys']}개 중 비교 가능 {m['comparable']}개 "
            f"(unstable {m['unstable']}개)"
        )
        print(
            f"모델 간 정확 일치율: {m['agreement']:.3f} "
            f"({m['agree_count']}/{m['comparable']})"
        )
        print(
            f"판단불가 제외 일치율: {m['non_na_agreement']:.3f} "
            f"({m['non_na_agree_count']}/{m['non_na_comparable']})"
        )
        print(f"판단불가 패턴: {m['na_pattern']}")
        print(
            f"불일치: 경미 {m['minor_disagreements']}건, "
            f"중대 {m['major_disagreements']}건"
        )
        for key, h, l in m["majors"]:
            print(f"  중대: {key[0]} {key[1]}  H={h} / L={l}")
        print(f"등급 분포(대표): {m['rating_distribution']}")

    print("\n=== 일치 상태 전환 (R0 → R1) ===")
    print(moves["counts"])
    for key, pair0, pair1 in moves["resolved"]:
        print(
            f"  해결: {key[0]} {key[1]}  {_format_pair(pair0)} → "
            f"{_format_pair(pair1)}"
        )
    for key, pair0, pair1 in moves["introduced"]:
        print(
            f"  신규 불일치: {key[0]} {key[1]}  {_format_pair(pair0)} → "
            f"{_format_pair(pair1)}"
        )

    a0, a1 = metrics["r0"]["agreement"], metrics["r1"]["agreement"]
    print(f"\n루브릭 안정성 개선량 A1 - A0 = {a1 - a0:+.3f}")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
