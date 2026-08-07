"""대상 사용자 개인 평가 프롬프트 테스트."""

from datetime import datetime, timedelta

from app.prompts.individual_evaluation import (
    build_individual_evaluation_prompts,
)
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


def test_prompt_marks_target_and_context_transcripts() -> None:
    """대상 사용자 발언과 다른 참여자의 맥락 발언을 구분한다."""

    prompts = build_individual_evaluation_prompts(_request(), 101)

    assert "[user_id=101][평가 대상][target_index=0]" in prompts.user_prompt
    assert "[user_id=201][맥락 참고]" in prompts.user_prompt
    assert prompts.user_prompt.index("[user_id=201]") < (
        prompts.user_prompt.index("[user_id=101]")
    )
    assert "다른 참여자의 행동" in prompts.system_prompt
    assert "p1, p2, p3, p4 고정 필드" in prompts.system_prompt
    assert "대상 발언 target_index: [0]" in prompts.user_prompt
    # 대상 발언이 1개이므로 상한도 1이어야 한다. 존재하는 발언 수보다 큰
    # 상한을 제시하면 모델이 같은 발언을 중복 인용하거나 빈 항목을 만든다.
    assert "주요 발언 최대 선택 수: 1" in prompts.user_prompt
    assert "모든 발언이 아니라 아래 주요 발언 선정 규칙" in (
        prompts.system_prompt
    )
    assert "충족하는 발언이 없으면 빈 배열" in prompts.user_prompt
    assert "growth_metrics는 위 9개 지표를 정확히 한 번씩" in (
        prompts.system_prompt
    )
    assert "topic_shift만 낮을수록 좋은 지표" in prompts.system_prompt
    assert '총평·관찰·요약은 "~했어요"' in prompts.system_prompt
    assert 'AFF는 "찬성팀", NEG는 "반대팀"으로 쓴다' in prompts.system_prompt
    assert "등급 판정 절차" in prompts.system_prompt
    assert "개인 평가 등급 예시" in prompts.system_prompt
    # 사람 검수로 확정한 판정 경계 2건 (candidate-rubric-v2)
    assert "조각 발언뿐이어서 판단할 자료가 없으면" in prompts.system_prompt
    assert "대상 발언이 입론뿐이면" in prompts.system_prompt
    # mini의 근거 중복 인용 실패 패턴을 겨냥한 출력 규칙
    assert "같은 target_index를 두 번" in prompts.system_prompt
    # 모델이 세지 않도록 구조 사실을 코드가 확정해 주입한다.
    assert "대상 발언 수: 1개" in prompts.user_prompt
    assert "기준별 evidence_feedbacks 최대 개수: 1개" in prompts.user_prompt
    assert "상대 발언에 대응할 기회:" in prompts.user_prompt
    assert "쟁점: 서로 의견이 다른 핵심 내용" in prompts.system_prompt
    assert '"~해 보세요"처럼 존중하는 권유형' in prompts.system_prompt
    assert "9개 growth_metrics" in prompts.user_prompt
