"""Evaluate whether transcript text contains enough material to assess.

The rubric distinguishes a missing/insufficient opportunity from a clear
performance problem.  A transcript row by itself is not evidence: recorder
failures and STT fragments can leave a row with only whitespace or one/two
words.  This module is an input sanity gate, not a quality score.
"""

from __future__ import annotations

from collections.abc import Iterable
from dataclasses import dataclass
import re
import unicodedata

from app.schemas.evaluation import EvaluationTranscript


# These thresholds are deliberately conservative.  They only catch blank,
# placeholder, and one/two-word fragments; substantive short answers are still
# passed to the rubric/LLM for criterion-level judgement.
MIN_CONTENT_CHARS = 8
MIN_CONTENT_TOKENS = 2

_CONTENT_CHAR_PATTERN = re.compile(r"[0-9A-Za-z가-힣]")
_CONTENT_TOKEN_PATTERN = re.compile(r"[0-9A-Za-z가-힣]+")


@dataclass(frozen=True)
class MaterialAssessment:
    """Normalized transcript material and the deterministic gate decision."""

    normalized_text: str
    content_chars: int
    content_tokens: int
    is_sufficient: bool


def assess_transcript_text(value: str | None) -> MaterialAssessment:
    """Return a deterministic sufficiency decision for one transcript text."""

    normalized_text = unicodedata.normalize("NFKC", value or "")
    content_chars = len(_CONTENT_CHAR_PATTERN.findall(normalized_text))
    content_tokens = len(_CONTENT_TOKEN_PATTERN.findall(normalized_text))
    is_sufficient = (
        content_chars >= MIN_CONTENT_CHARS
        and content_tokens >= MIN_CONTENT_TOKENS
    )
    return MaterialAssessment(
        normalized_text=normalized_text,
        content_chars=content_chars,
        content_tokens=content_tokens,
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
