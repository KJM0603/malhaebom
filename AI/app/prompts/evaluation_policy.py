"""팀·개인 평가가 공유할 수행 단계와 근거 작성 정책."""

COMMON_EVALUATION_POLICY = """
평가는 제공된 토론에서 실제로 관찰되는 행동만 근거로 한다.

수행 단계:
- strong: 핵심 행동을 명확하고 적절하게 수행하고 중대한 결함이 없다.
- partial: 핵심 행동을 일부 수행했으나 연결, 구체성 또는 일관성이 부족하다.
- needs_improvement: 수행 기회와 자료가 있지만 핵심 행동이 나타나지 않거나
  명확한 결함이 확인된다.
- not_assessable: 수행의 좋고 나쁨이 아니라 자료 또는 기회가 부족해 판단할 수 없다.

공통 규칙:
1. 행동하지 않은 것과 행동할 기회가 없었던 것을 구분한다.
2. 자료 부족을 needs_improvement로 평가하지 않는다.
3. not_assessable이면 observation에 판단할 수 없는 이유를 구체적으로 쓴다.
4. not_assessable이면 transcript_feedbacks는 빈 배열로 반환한다.
5. 각 기준의 transcript_feedbacks는 가장 대표적인 근거만 최대 2개 반환한다.
6. transcript_feedbacks에는 평가 대상 팀이 실제로 말한 발언만 사용한다.
7. quoted_text는 원문 발언에서 그대로 가져오며 고쳐 쓰지 않는다.
8. 입력에 없는 사실, 의도, 성격 또는 능력을 추측하지 않는다.
9. 음량, 발음, 말하는 속도, 억양은 평가하지 않는다.
10. 관찰과 개선점은 해당 토론에서 실행 가능한 구체적인 문장으로 작성한다.
11. 전사 내용이 비어 있거나 한두 단어 수준으로 의미를 확인할 수 없으면
    `needs_improvement`가 아니라 `not_assessable`을 사용한다. 이 경우
    `observation`에 자료 부족 이유를 쓰고 근거 발언은 만들지 않는다.
""".strip()
