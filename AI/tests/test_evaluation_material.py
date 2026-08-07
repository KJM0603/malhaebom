"""주요 발언 상한과 자료 충분성 판정 테스트."""

from datetime import datetime, timedelta

from app.schemas.evaluation import EvaluationTranscript
from app.services.evaluation_material import (
    has_assessable_material,
    key_utterance_limit,
)


def _transcripts(contents: list[str]) -> list[EvaluationTranscript]:
    start = datetime(2026, 1, 6, 10, 0, 0)
    return [
        EvaluationTranscript.model_validate(
            {
                "transcript_id": index + 1,
                "role": "입론",
                "stage_order": index + 1,
                "content": content,
                "spoken_at": start + timedelta(minutes=index),
                "ended_at": start + timedelta(minutes=index, seconds=30),
            }
        )
        for index, content in enumerate(contents)
    ]


_SUBSTANTIVE = "저는 교실에 CCTV를 설치해야 한다고 생각합니다."


def test_key_utterance_limit_never_exceeds_available_utterances() -> None:
    """실질 발언이 1개면 상한도 1이다.

    상한이 발언 수보다 크면 프롬프트가 존재하지 않는 발언까지 선택하라고
    지시하게 되어, 모델이 같은 발언을 중복 인용하거나 빈 항목을 만들어
    검증에 실패한다.
    """

    assert key_utterance_limit(_transcripts([_SUBSTANTIVE])) == 1


def test_key_utterance_limit_keeps_band_limit_when_enough_utterances() -> None:
    """발언이 충분하면 구간별 상한을 그대로 사용한다."""

    assert key_utterance_limit(_transcripts([_SUBSTANTIVE] * 2)) == 2
    assert key_utterance_limit(_transcripts([_SUBSTANTIVE] * 3)) == 2
    assert key_utterance_limit(_transcripts([_SUBSTANTIVE] * 4)) == 3
    assert key_utterance_limit(_transcripts([_SUBSTANTIVE] * 8)) == 3
    assert key_utterance_limit(_transcripts([_SUBSTANTIVE] * 9)) == 4


def test_key_utterance_limit_ignores_non_substantive_utterances() -> None:
    """단편 발언은 상한 계산에서 제외한다."""

    transcripts = _transcripts([_SUBSTANTIVE, "어", "네 뭐", ""])

    assert key_utterance_limit(transcripts) == 1


def test_key_utterance_limit_is_zero_without_substantive_material() -> None:
    """실질 발언이 없으면 상한은 0이다."""

    assert key_utterance_limit(_transcripts(["어", "", "그게"])) == 0


def test_has_assessable_material_requires_one_substantive_utterance() -> None:
    """단편만 있으면 자료 부족으로 판정한다."""

    assert has_assessable_material(_transcripts([_SUBSTANTIVE, "어"])) is True
    assert has_assessable_material(_transcripts(["어", "네 뭐", ""])) is False
