"""발언 순서와 개수만으로 확정되는 토론 구조 사실.

`evaluation_material`이 발언 "내용"이 평가 가능한지를 보는 반면, 이 모듈은
발언의 "순서와 소유"만 본다. 모델이 직접 세거나 추론하면 틀리는 항목을
코드가 확정해 두 곳에 쓴다.

1. 프롬프트 주입 — 대상 발언 수, 기준별 근거 상한을 미리 알려 주어
   모델이 세지 않게 한다.
2. 결과 확정 — 판정이 구조적으로 결정되는 기준은 서비스가 모델 응답을
   덮어쓴다. 실험에서 gpt-5.4-nano와 gpt-5.4-mini 모두 대상 학생이
   상대보다 먼저만 발언한 토론에서 "대응 기회가 있었는데 답하지 않았다"고
   판정했다. 대응 기회의 존재 여부는 판단 대상이 아니라 입력에서
   확정되는 사실이므로 코드가 결정한다.
"""

from __future__ import annotations

from app.schemas.evaluation import (
    EvaluationRequest,
    EvaluationTranscript,
    TeamSide,
)

# 기준 하나에 붙일 수 있는 대표 근거의 절대 상한. 스키마의 max_length와
# 같은 값이며, 실제 상한은 대상 발언 수로 한 번 더 제한된다.
MAX_CRITERION_EVIDENCE = 2


def _order_key(transcript: EvaluationTranscript) -> tuple:
    """전사문 렌더링과 동일한 정렬 기준."""

    return (
        transcript.stage_order,
        transcript.spoken_at,
        transcript.transcript_id,
    )


def target_side(
    request: EvaluationRequest,
    target_user_id: int,
) -> TeamSide:
    """대상 사용자가 속한 진영을 찾는다."""

    for team in request.teams:
        for user in team.users:
            if user.user_id == target_user_id:
                return team.side
    raise ValueError("target_user_id must exist in evaluation request")


def target_transcripts(
    request: EvaluationRequest,
    target_user_id: int,
) -> list[EvaluationTranscript]:
    """대상 사용자의 발언을 순서대로 반환한다."""

    return sorted(
        (
            transcript
            for team in request.teams
            for user in team.users
            if user.user_id == target_user_id
            for transcript in user.transcripts
        ),
        key=_order_key,
    )


def has_response_opportunity(
    request: EvaluationRequest,
    target_user_id: int,
) -> bool:
    """대상 사용자에게 상대 발언에 대응할 기회가 있었는지 판단한다.

    대상 발언 중 하나라도 상대 발언보다 뒤에 있으면 기회가 있었다고 본다.
    기회가 없었음이 확실할 때만 False를 반환하는 한 방향 판정이다.
    차례는 뒤에 있었지만 그 차례가 대응 역할이었는지 같은 미묘한 판단은
    코드가 하지 않고 모델에 맡긴다.
    """

    side = target_side(request, target_user_id)
    opponent_keys = [
        _order_key(transcript)
        for team in request.teams
        if team.side != side
        for user in team.users
        for transcript in user.transcripts
    ]
    if not opponent_keys:
        return False

    earliest_opponent = min(opponent_keys)
    return any(
        _order_key(transcript) > earliest_opponent
        for transcript in target_transcripts(request, target_user_id)
    )


def criterion_evidence_limit(transcript_count: int) -> int:
    """기준 하나에 붙일 수 있는 대표 근거 개수의 상한.

    발언이 하나뿐인데 상한을 2로 알려 주면 모델이 같은 발언을 두 번
    인용해 검증에 걸리고 재시도를 소모한다. 실험에서 gpt-5.4-mini의
    1차 응답 실패 대부분이 이 중복 인용이었다.
    """

    return min(MAX_CRITERION_EVIDENCE, max(transcript_count, 0))
