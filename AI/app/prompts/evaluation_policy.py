"""팀·개인 평가가 공유할 수행 단계와 학생용 문장 작성 정책."""

# 실험용 루브릭 식별자. 성장 리포트의 individual-rubric-v1과는 별개다.
EVALUATION_RUBRIC_VERSION = "candidate-rubric-v1"

RATING_DECISION_CHECKLIST = """
등급 판정 절차 (모든 기준 공통, 순서대로 적용한다):
1. 이 기준의 핵심 행동을 보여 줄 기회와 자료가 있었는지 확인한다.
   기회나 자료가 없으면 not_assessable이다.
2. 기회가 있었다면 핵심 행동이 실제로 나타났는지 확인한다.
   나타나지 않았거나 명확한 결함만 보이면 needs_improvement이다.
3. 핵심 행동이 나타났다면 연결, 구체성, 일관성이 부족한 부분이 있는지
   확인한다. 일부가 부족하면 partial이다.
4. 핵심 행동이 명확하고 중대한 결함이 없으면 strong이다.
5. 아래 등급 예시는 관찰해야 하는 행동의 예시다. 학생이 예시와 같은
   문장을 말해야 하는 것이 아니며, 예시 문구와의 유사성으로 판정하지
   않는다.
""".strip()

STUDENT_FACING_WRITING_POLICY = """
학생에게 보여 주는 문장 규칙:
1. strategy_summary, priority_improvement, observation, improvement와
   suggested_phrase 설명은 초등·중학생이 한 번에 이해할 수 있는 한국어로 쓴다.
2. 총평·관찰·요약은 "~했어요", "~보여요", "~어려워요"처럼 부드러운
   존댓말로 끝낸다. "~했다", "~함", "~이다" 같은 반말·보고서체를 쓰지 않는다.
3. 개선점과 다음 행동은 "~해 보세요"처럼 존중하는 권유형으로 쓴다.
4. 한 문장에는 한 가지 핵심 내용만 담고, 길어지면 짧은 두 문장으로 나눈다.
5. 평가 전문 용어를 학생에게 그대로 쓰지 않는다. 다음처럼 풀어 쓴다.
   - 논증: 주장과 근거가 이어지는 흐름
   - 쟁점: 서로 의견이 다른 핵심 내용
   - 맥락: 앞뒤 내용
   - 구체성: 자세한 설명
   - 일관성: 처음부터 끝까지 같은 흐름
   - 수행: 토론에서 보여 준 행동
   - 종합: 여러 내용을 묶어 정리
6. JSON 필드명, 영문 rating, 내부 지표 이름은 사용자용 문장에 노출하지 않는다.
7. 팀을 지칭할 때 AFF, NEG 같은 내부 진영 코드를 쓰지 않는다.
   AFF는 "찬성팀", NEG는 "반대팀"으로 쓴다.
8. quoted_text는 실제 발언 원문이므로 문체나 어휘를 고쳐 쓰지 않는다.
""".strip()

COMMON_EVALUATION_POLICY = f"""
평가는 제공된 토론에서 실제로 관찰되는 행동만 근거로 한다.

수행 단계:
- strong: 핵심 행동을 명확하고 적절하게 수행하고 중대한 결함이 없다.
- partial: 핵심 행동을 일부 수행했으나 연결, 구체성 또는 일관성이 부족하다.
- needs_improvement: 수행 기회와 자료가 있지만 핵심 행동이 나타나지 않거나
  명확한 결함이 확인된다.
- not_assessable: 수행의 좋고 나쁨이 아니라 자료 또는 기회가 부족해 판단할 수 없다.

{RATING_DECISION_CHECKLIST}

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
12. 각 기준은 observation과 improvement를 먼저 작성해 관찰된 행동을 정리한
    뒤에 rating을 결정한다. rating을 먼저 정하고 관찰을 그 판정에 맞추어
    쓰지 않는다.

{STUDENT_FACING_WRITING_POLICY}
""".strip()
