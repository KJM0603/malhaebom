"""팀 평가 전체 전사문 프롬프트 테스트."""

from datetime import datetime, timedelta

from app.prompts.team_evaluation import build_team_evaluation_prompts
from app.schemas.evaluation import EvaluationRequest


def _request() -> EvaluationRequest:
    start = datetime(2026, 7, 30, 10, 0, 0)
    return EvaluationRequest.model_validate(
        {
            "debate_room_id": 17,
            "topic": "교실에서 일회용품 사용을 제한해야 하는가",
            "format": "modified_karl_popper_3v3",
            "teams": [
                {
                    "side": "AFF",
                    "team_name": "찬성팀",
                    "users": [
                        {
                            "user_id": 101,
                            "transcripts": [
                                {
                                    "transcript_id": 11,
                                    "role": "찬성 반론",
                                    "stage_order": 2,
                                    "content": "벌점은 습관을 바꾸는 보조 수단입니다.",
                                    "spoken_at": start + timedelta(minutes=2),
                                    "ended_at": start + timedelta(minutes=3),
                                }
                            ],
                        }
                    ],
                },
                {
                    "side": "NEG",
                    "team_name": "반대팀",
                    "users": [
                        {
                            "user_id": 201,
                            "transcripts": [
                                {
                                    "transcript_id": 21,
                                    "role": "반대 입론",
                                    "stage_order": 1,
                                    "content": "벌점보다 교육이 먼저입니다.",
                                    "spoken_at": start,
                                    "ended_at": start + timedelta(minutes=1),
                                }
                            ],
                        }
                    ],
                },
            ],
        }
    )


def test_prompt_renders_transcripts_in_stage_order_with_ownership() -> None:
    """전체 발언을 순서대로 배치하고 소속·역할·식별자를 표시한다."""

    prompts = build_team_evaluation_prompts(_request())

    neg_position = prompts.user_prompt.index(
        "[진영=NEG][팀=반대팀][역할=반대 입론]"
    )
    aff_position = prompts.user_prompt.index(
        "[진영=AFF][팀=찬성팀][역할=찬성 반론]"
    )
    assert neg_position < aff_position
    assert "[진영=AFF][팀=찬성팀][역할=찬성 반론][근거순번=0]" in (
        prompts.user_prompt
    )
    assert "[진영=NEG][팀=반대팀][역할=반대 입론][근거순번=0]" in (
        prompts.user_prompt
    )
    assert "가장 대표적인 근거만 최대 2개" in prompts.system_prompt
    assert "상대 팀 주장을 대상 팀의 주장처럼 쓰지 않는다" in (
        prompts.system_prompt
    )
    assert '총평·관찰·요약은 "~했어요"' in prompts.system_prompt
    assert 'AFF는 "찬성팀", NEG는 "반대팀"으로 쓴다' in prompts.system_prompt
    assert "등급 판정 절차" in prompts.system_prompt
    assert "팀 평가 등급 예시" in prompts.system_prompt
    assert "조각 발언뿐이어서 판단할 자료가 없으면" in prompts.system_prompt
    assert "같은 근거순번을 두 번" in prompts.system_prompt
    assert "논증: 주장과 근거가 이어지는 흐름" in prompts.system_prompt
    assert "개선점과 다음 행동" in prompts.system_prompt
    assert "AFF 근거순번: [0] (발언 1개, 기준별 최대 1개)" in prompts.user_prompt
    assert "NEG 근거순번: [0] (발언 1개, 기준별 최대 1개)" in prompts.user_prompt
