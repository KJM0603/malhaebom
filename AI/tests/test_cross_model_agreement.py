"""교차 일치 분석기의 대표 등급·차이 분류·전환 로직 테스트."""

from pathlib import Path
import sys

AI_DIR = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(AI_DIR / "scripts"))

import analyze_cross_model_agreement as cross  # noqa: E402


def test_representative_uses_majority_vote() -> None:
    """3표본 다수결. 동률(3개 모두 다름)과 표본 부족은 unstable."""

    assert cross.representative(["strong", "strong", "partial"]) == "strong"
    assert cross.representative(["partial", "partial"]) == "partial"
    assert (
        cross.representative(["strong", "partial", "needs_improvement"])
        == cross.UNSTABLE
    )
    assert cross.representative(["strong"]) == cross.UNSTABLE
    assert cross.representative([]) == cross.UNSTABLE


def test_disagreement_severity_classification() -> None:
    """인접 등급은 경미, 두 단계 차이와 판단불가 교차는 중대."""

    assert cross.disagreement_severity("strong", "strong") is None
    assert cross.disagreement_severity("strong", "partial") == "minor"
    assert (
        cross.disagreement_severity("partial", "needs_improvement") == "minor"
    )
    assert (
        cross.disagreement_severity("strong", "needs_improvement") == "major"
    )
    assert (
        cross.disagreement_severity("not_assessable", "needs_improvement")
        == "major"
    )


def test_agreement_metrics_excludes_both_na_from_secondary_rate() -> None:
    """양쪽 판단불가 항목은 판단불가 제외 일치율의 분모에서 빠진다."""

    table = {
        ("c1", "P1"): ("not_assessable", "not_assessable"),
        ("c1", "P2"): ("strong", "strong"),
        ("c1", "P3"): ("partial", "needs_improvement"),
        ("c1", "P4"): ("strong", cross.UNSTABLE),
    }

    metrics = cross.agreement_metrics(table)

    assert metrics["comparable"] == 3
    assert metrics["unstable"] == 1
    assert metrics["agreement"] == 2 / 3
    # both-NA 1건 제외 → 분모 2, 일치 1
    assert metrics["non_na_comparable"] == 2
    assert metrics["non_na_agreement"] == 1 / 2
    assert metrics["na_pattern"]["both_na"] == 1
    assert metrics["minor_disagreements"] == 1


def test_transitions_track_resolved_and_introduced() -> None:
    """불일치→일치는 해결, 일치→불일치는 신규 불일치로 센다."""

    r0 = {
        ("c1", "P1"): ("strong", "partial"),
        ("c1", "P2"): ("partial", "partial"),
        ("c1", "P3"): ("strong", "strong"),
        ("c1", "P4"): ("strong", cross.UNSTABLE),
    }
    r1 = {
        ("c1", "P1"): ("strong", "strong"),
        ("c1", "P2"): ("partial", "needs_improvement"),
        ("c1", "P3"): ("strong", "strong"),
        ("c1", "P4"): ("strong", "strong"),
    }

    moves = cross.transitions(r0, r1)

    assert moves["counts"]["resolved"] == 1
    assert moves["counts"]["introduced"] == 1
    assert moves["counts"]["stable_agree"] == 1
    assert moves["counts"]["unstable_either"] == 1
    assert moves["resolved"][0][0] == ("c1", "P1")
    assert moves["introduced"][0][0] == ("c1", "P2")
