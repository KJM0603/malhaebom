"""학생용 문장 진영 코드 후처리 테스트."""

import pytest

from app.services.student_text import (
    replace_side_codes,
    replace_side_codes_optional,
)


@pytest.mark.parametrize(
    ("text", "expected"),
    [
        (
            "AFF는 확인할 방법이 없다는 점을 주장했어요.",
            "찬성팀은 확인할 방법이 없다는 점을 주장했어요.",
        ),
        (
            "NEG는 사물함 잠금장치를 먼저 갖추자고 했어요.",
            "반대팀은 사물함 잠금장치를 먼저 갖추자고 했어요.",
        ),
        ("AFF가 먼저 질문했어요.", "찬성팀이 먼저 질문했어요."),
        ("NEG를 설득했어요.", "반대팀을 설득했어요."),
        ("AFF와 NEG의 쟁점이에요.", "찬성팀과 반대팀의 쟁점이에요."),
        ("NEG로 논의가 넘어갔어요.", "반대팀으로 논의가 넘어갔어요."),
    ],
)
def test_replaces_side_code_and_adjusts_josa(text: str, expected: str) -> None:
    """진영 코드를 팀 이름으로 바꾸고 조사를 받침형으로 맞춘다."""

    assert replace_side_codes(text) == expected


def test_collapses_side_code_followed_by_team_word() -> None:
    """"AFF 팀"이 "찬성팀팀"으로 겹치지 않는다."""

    assert replace_side_codes("AFF 팀은 잘했어요.") == "찬성팀은 잘했어요."
    assert replace_side_codes("NEG팀이 답했어요.") == "반대팀이 답했어요."


def test_keeps_english_words_containing_side_code() -> None:
    """STAFF, NEGATIVE처럼 영문 단어 일부는 바꾸지 않는다."""

    assert replace_side_codes("STAFF NEGATIVE") == "STAFF NEGATIVE"


def test_keeps_text_without_side_codes() -> None:
    """진영 코드가 없는 문장은 그대로 반환한다."""

    text = "찬성팀은 근거를 잘 연결했어요."
    assert replace_side_codes(text) == text


def test_optional_variant_passes_none_through() -> None:
    """suggested_phrase가 없는 경우 None을 유지한다."""

    assert replace_side_codes_optional(None) is None
    assert replace_side_codes_optional("AFF는 답했어요.") == "찬성팀은 답했어요."
