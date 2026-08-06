"""Evaluate whether transcript text contains enough material to assess.

The rubric distinguishes a missing/insufficient opportunity from a clear
performance problem.  A transcript row by itself is not evidence: recorder
failures, STT fragments, fillers, and acknowledgements can leave a row with
text that is non-empty but still says nothing that can be assessed.  This
module is an input sanity gate, not a quality score.
"""

from __future__ import annotations

from collections.abc import Iterable
from dataclasses import dataclass
import re
import unicodedata

from app.schemas.evaluation import EvaluationTranscript


# These thresholds are deliberately conservative.  They do not decide whether
# an argument is good or bad.  They only decide whether there is enough
# observable language to give the rubric a fair opportunity to judge it.
MIN_CONTENT_CHARS = 4
MIN_CONTENT_TOKENS = 2
MIN_SUBSTANTIVE_TOKENS = 2
MIN_SUBSTANTIVE_TOKEN_CHARS = 2

_CONTENT_CHAR_PATTERN = re.compile(r"[0-9A-Za-z가-힣]")
_CONTENT_TOKEN_PATTERN = re.compile(r"[0-9A-Za-z가-힣]+")

# Common STT filler/acknowledgement words.  They are ignored only for the
# material gate; the original transcript remains unchanged in the report.
_NON_SUBSTANTIVE_TOKENS = frozenset(
    {
        "네",
        "예",
        "응",
        "어",
        "음",
        "아",
        "그냥",
        "뭐",
        "저기",
        "아무튼",
        "그렇게",
        "하면",
        "같고",
        "그럴",
        "있죠",
        "생각합니다",
        "생각해요",
        "모르겠습니다",
        "모르겠어요",
        "맞아요",
        "맞습니다",
        "그렇죠",
        "그렇습니다",
        "알겠습니다",
        "알겠어요",
        "좋아요",
    }
)


@dataclass(frozen=True)
class MaterialAssessment:
    """Normalized transcript material and the deterministic gate decision."""

    normalized_text: str
    content_chars: int
    content_tokens: int
    substantive_tokens: tuple[str, ...]
    is_sufficient: bool


def assess_transcript_text(value: str | None) -> MaterialAssessment:
    """Return a deterministic sufficiency decision for one transcript text."""

    normalized_text = unicodedata.normalize("NFKC", value or "")
    content_chars = len(_CONTENT_CHAR_PATTERN.findall(normalized_text))
    tokens = tuple(_CONTENT_TOKEN_PATTERN.findall(normalized_text))
    content_tokens = len(tokens)
    substantive_tokens = tuple(
        token
        for token in tokens
        if (
            token not in _NON_SUBSTANTIVE_TOKENS
            and len(token) >= MIN_SUBSTANTIVE_TOKEN_CHARS
        )
    )
    unique_substantive_tokens = set(substantive_tokens)
    is_sufficient = (
        content_chars >= MIN_CONTENT_CHARS
        and content_tokens >= MIN_CONTENT_TOKENS
        and len(substantive_tokens) >= MIN_SUBSTANTIVE_TOKENS
        and len(unique_substantive_tokens) >= MIN_SUBSTANTIVE_TOKENS
    )
    return MaterialAssessment(
        normalized_text=normalized_text,
        content_chars=content_chars,
        content_tokens=content_tokens,
        substantive_tokens=substantive_tokens,
        is_sufficient=is_sufficient,
    )


def has_assessable_material(
    transcripts: Iterable[EvaluationTranscript],
) -> bool:
    """Whether at least one transcript contains assessable text."""

    return any(
        assess_transcript_text(transcript.content).is_sufficient
        for transcript in transcripts
    )


def key_utterance_limit(
    transcripts: Iterable[EvaluationTranscript],
) -> int:
    """Return the v1.11 maximum key-utterance count for one participant.

    The band limit is capped by the number of substantive utterances that
    actually exist.  Without the cap a participant with a single substantive
    utterance is told to select up to two key utterances, which pushes the
    model to either cite the same utterance twice or emit a filler entry with
    no criterion feedback.  Both outcomes fail validation and burn retries.
    """

    substantive_count = sum(
        assess_transcript_text(transcript.content).is_sufficient
        for transcript in transcripts
    )
    if substantive_count == 0:
        return 0
    if substantive_count <= 3:
        band_limit = 2
    elif substantive_count <= 8:
        band_limit = 3
    elif substantive_count <= 15:
        band_limit = 4
    else:
        band_limit = 5
    return min(band_limit, substantive_count)
