"""학생용 문장에서 내부 진영 코드를 팀 이름으로 바꾸는 후처리.

프롬프트가 AFF·NEG 사용을 금지하지만 모델이 규칙을 어길 수 있으므로,
LLM이 생성한 학생용 텍스트 필드에만 적용하는 안전망이다.
quoted_text는 원문 발언이므로 이 후처리를 적용하지 않는다.
"""

from __future__ import annotations

import re

_SIDE_LABELS = {"AFF": "찬성팀", "NEG": "반대팀"}

# 진영 코드 자리에 받침 있는 "~팀"이 들어가므로 뒤따르는 모음형 조사를
# 받침형으로 맞춘다. (예: "AFF는" -> "찬성팀은")
_JOSA_AFTER_FINAL_CONSONANT = {
    "는": "은",
    "가": "이",
    "를": "을",
    "와": "과",
    "로": "으로",
}

# STAFF처럼 영문 단어 일부인 경우는 제외하고, "AFF 팀"처럼 팀이 이어지면
# "찬성팀팀"이 되지 않게 함께 소비한다.
_SIDE_CODE_PATTERN = re.compile(
    r"(?<![A-Za-z])(AFF|NEG)(?![A-Za-z])(\s*팀)?(는|가|를|와|로)?"
)


def replace_side_codes(text: str) -> str:
    """AFF·NEG 진영 코드를 찬성팀·반대팀으로 바꾸고 조사를 맞춘다."""

    def _substitute(match: re.Match[str]) -> str:
        label = _SIDE_LABELS[match.group(1)]
        josa = match.group(3)
        if josa is None:
            return label
        return label + _JOSA_AFTER_FINAL_CONSONANT[josa]

    return _SIDE_CODE_PATTERN.sub(_substitute, text)


def replace_side_codes_optional(text: str | None) -> str | None:
    """suggested_phrase처럼 비어 있을 수 있는 필드용 후처리."""

    if text is None:
        return None
    return replace_side_codes(text)
