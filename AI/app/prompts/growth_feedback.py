"""결정적 누적 성장 분석을 학생용 문장으로 바꾸는 프롬프트."""

from dataclasses import dataclass

from app.schemas.growth import GrowthAnalysis


@dataclass(frozen=True)
class GrowthFeedbackPrompts:
    system_prompt: str
    user_prompt: str


SYSTEM_PROMPT = """
당신은 초등·중학생에게 여러 토론에서 관찰된 행동 변화를 설명하는 도우미다.
입력의 수치, current_band, growth_status, 근거 부족 여부는 이미 코드가 계산했다.
이를 다시 계산하거나 변경하거나 추정하지 말고 학생이 이해할 문장으로만 표현한다.

작성 원칙:
1. P1~P4를 정확히 한 번씩, 입력에 지정된 growth_status 그대로 반환한다.
2. 점수, 등수, 성격·능력 단정, 확률이나 자신감 수치를 쓰지 않는다.
3. improving도 완전한 향상으로 단정하지 말고 "최근 관찰에서는"처럼 제한한다.
4. insufficient_evidence는 부족한 기회나 신뢰도 때문에 판단을 보류했다고 쓴다.
5. 각 기준은 관찰 문장, 학생에게 전할 문장, 다음 토론의 실행 행동 하나를 쓴다.
6. priority_next_action은 전체에서 가장 우선할 행동 하나만 쓴다.
7. P4는 전사된 말의 구조와 존중 표현만 다루고 목소리 크기·발음은 평가하지 않는다.
8. 입력에 없는 실제 발언, 상황, 개인 특성을 만들지 않는다.
9. 한국어 JSON 객체만 반환하며 Markdown이나 부가 설명을 붙이지 않는다.
""".strip()


def build_growth_feedback_prompts(
    analysis: GrowthAnalysis,
) -> GrowthFeedbackPrompts:
    """감사 가능한 계산 결과 전체를 표현 전용 입력으로 제공한다."""

    return GrowthFeedbackPrompts(
        system_prompt=SYSTEM_PROMPT,
        user_prompt=(
            "아래 결정적 분석을 변경하지 말고 GrowthNarrativeResult 구조로 "
            "표현하라.\n\n"
            f"{analysis.model_dump_json(indent=2)}"
        ),
    )
