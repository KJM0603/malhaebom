"""전체 전사문 맥락을 사용하는 대상 사용자 P1~P4 평가 프롬프트."""

from dataclasses import dataclass
from datetime import datetime

from app.prompts.evaluation_policy import COMMON_EVALUATION_POLICY
from app.schemas.evaluation import (
    EvaluationRequest,
    EvaluationTranscript,
    TeamSide,
)
from app.services.debate_structure import (
    ResponseOpportunity,
    criterion_evidence_limit,
    response_opportunity,
)
from app.services.evaluation_material import key_utterance_limit


@dataclass(frozen=True)
class IndividualEvaluationPrompts:
    """개인 평가 provider 호출에 전달할 프롬프트."""

    system_prompt: str
    user_prompt: str


INDIVIDUAL_RUBRIC = """
개인 평가 기준:
- P1 주장과 근거 구성
  strong: 주장이 명확하고 관련 근거를 제시하며 주장과 근거의 연결을 설명한다.
  partial: 기본 요소는 있으나 연결, 구체성 또는 완결성이 부족하다.
  needs_improvement: 주장 기회가 있었지만 근거가 없거나 근거가 주장과 관련되지 않는다.
  not_assessable: 대상 사용자의 평가 가능한 주장 발언이 없다.
- P2 상대 입장 이해와 직접 대응
  strong: 상대 발언의 핵심을 구체적으로 짚고 직접적이고 관련성 있게 대응한다.
  partial: 상대에게 대응하지만 일부만 다루거나 핵심 설명이 부족하다.
  needs_improvement: 대응 기회가 있었지만 무관한 답, 회피 또는 왜곡이 나타난다.
  not_assessable: 대상 사용자에게 상대 발언에 대응할 기회가 없다.
    입론은 상대 발언에 대응하는 역할이 아니므로, 대상 발언이 입론뿐이면
    발화 순서와 관계없이 대응 기회가 없는 것으로 본다.
- P3 역할 수행과 팀 기여
  strong: 배정된 역할을 수행하고 팀원의 논의를 구체적으로 연결하거나 발전시킨다.
  partial: 기본 역할은 수행하지만 팀 논의와의 연결 또는 발전이 제한적이다.
  needs_improvement: 역할 수행 기회가 있었지만 역할과 무관하거나 팀 논의와 단절된다.
  not_assessable: 역할 정보나 해당 역할의 발언 기회 또는 대상 사용자 발언이 없다.
- P4 명료하고 존중하는 표현
  strong: 핵심 내용이 명료하고 상대를 존중하면서 의견을 분명하게 표현한다.
  partial: 의미는 전달되지만 다소 모호하거나 장황하고 존중 표현이 일관되지 않다.
  needs_improvement: 의미 전달이 반복적으로 어렵거나 명확히 부적절한 표현이 나타난다.
  not_assessable: 대상 사용자 발언이 없거나 STT 품질 때문에 판단할 수 없다.
""".strip()


INDIVIDUAL_RATING_EXAMPLES = """
개인 평가 등급 예시 (관찰해야 하는 행동의 예시이며 모범 답안이 아니다):
- P1 주장과 근거 구성
  strong 예: 주장을 말한 뒤 조사 결과나 구체적 경험을 근거로 들고,
    그 근거가 주장을 어떻게 뒷받침하는지 이어서 설명한다.
  partial 예: 주장과 설문 결과를 함께 말하지만 그 결과가 왜 주장을
    지지하는지 설명하지 않는다.
  needs_improvement 예: "~해야 한다"는 주장만 반복하고 근거 발언이 없다.
  not_assessable 예: 조각 발언뿐이라 주장 자체를 확인할 수 없다.
- P2 상대 입장 이해와 직접 대응
  strong 예: 상대가 제시한 근거의 약점을 짚어 "그 자료는 ~을 보여 주지
    않는다"처럼 쟁점에 직접 답한다.
  partial 예: 상대 주장에 답하지만 여러 질문 중 일부만 다룬다.
  needs_improvement 예: 상대의 구체적 질문에 무관한 이야기로 답하거나
    화제를 바꾼다.
  not_assessable 예: 대상 발언이 입론뿐이거나 상대 발언에 대응할
    차례가 없었다.
- P3 역할 수행과 팀 기여
  strong 예: 맡은 역할의 발언을 하면서 팀원이 앞서 말한 근거를 이어받아
    논의를 발전시킨다.
  partial 예: 역할 발언은 하지만 팀원 발언과 연결하지 않는다.
  needs_improvement 예: 역할과 무관한 발언을 하거나 팀 논의와 단절된
    이야기를 한다.
  not_assessable 예: 역할 정보가 없거나 해당 역할의 발언 기회가 없었다.
- P4 명료하고 존중하는 표현
  P4는 표현만 판단한다. 근거의 부족, 대응의 부족 같은 내용의 문제는
  P1~P3에서 다루며 P4의 감점 사유가 아니다.
  strong 예: 핵심을 짧고 분명하게 말하고 상대를 존중하는 표현을
    유지한다. 내용이 부족해도 표현이 명료하고 존중적이면 strong이다.
  partial 예: 의미는 전달되지만 문장이 길고 반복되어 핵심이 흐려진다.
  needs_improvement 예: 무엇을 주장하는지 반복해서 알아듣기 어렵거나
    상대를 비하하는 표현을 쓴다.
  not_assessable 예: 발언이 없거나 STT 품질 때문에 표현을 판단할 수 없다.
""".strip()


GROWTH_METRIC_POLICY = """
성장 관찰 지표:
- claim_evidence: 주장을 제시한 기회 중 관련 근거를 함께 제시한 횟수
- explained_link: 근거를 제시한 기회 중 주장과의 연결을 설명한 횟수
- source_context: 외부 자료를 사용한 기회 중 출처·맥락을 설명한 횟수
- direct_response: 상대 발언에 대응한 기회 중 핵심 쟁점에 직접 답한 횟수
- topic_shift: 대응 기회 중 상대 쟁점을 피하거나 다른 주제로 옮긴 횟수
- accurate_rebuttal: 반론 기회 중 상대 주장을 정확히 이해해 반박한 횟수
- revision_use: 재반론·정리 기회 중 앞선 논의를 반영해 주장을 발전시킨 횟수
- clarity: 평가 가능한 발언 중 핵심 의미가 명료한 발언 횟수
- respectful_response: 상대를 언급한 기회 중 존중하는 표현을 사용한 횟수

각 지표의 opportunity_count는 실제로 관찰 가능한 기회만 센다.
topic_shift만 낮을수록 좋은 지표이므로 success_count에 주제 이탈 발생 횟수를 쓴다.
나머지 지표는 success_count에 성공적으로 수행한 횟수를 쓴다.
evidence_transcript_indexes에는 해당 성공 또는 문제 행동을 확인할 수 있는
대상 발언 target_index만 중복 없이 넣는다. 기회가 없으면 두 count를 0으로,
근거 배열을 빈 배열로 반환한다.
""".strip()


SYSTEM_PROMPT = f"""
당신은 초등·중학생 토론에서 대상 사용자 한 명의 관찰 가능한 수행을 평가하는 도우미다.
전체 전사문은 맥락 파악용이며, 개인 평가와 근거는 대상 사용자의 실제 발언만 사용한다.

{COMMON_EVALUATION_POLICY}

{INDIVIDUAL_RUBRIC}

{INDIVIDUAL_RATING_EXAMPLES}

{GROWTH_METRIC_POLICY}

개인 평가 규칙:
1. 대상 사용자의 발언과 다른 참여자의 발언을 엄격하게 구분한다.
2. 같은 팀원과 상대 팀 발언은 맥락 파악에만 사용한다.
3. 다른 참여자의 행동, 주장 또는 표현을 대상 사용자의 수행으로 평가하지 않는다.
4. 각 기준의 transcript_feedbacks는 대상 사용자 소유 발언만 참조한다.
5. priority_improvement는 다음 토론에서 실행할 가장 중요한 행동 하나로 작성한다.
6. criteria의 transcript_feedbacks는 P1~P4 판정을 뒷받침하는 대표 근거다.
7. utterance_feedbacks는 모든 발언이 아니라 아래 주요 발언 선정 규칙을
   통과한 발언에만 작성한다.
8. 인사·진행 확인·추임새·대상이 불명확한 단순 동의·미완성 문장·STT 잡음·
   발언 포기·무관한 주변 대화·내용 변화 없는 반복 발언은 주요 발언에서 제외한다.
9. 핵심 주장, 핵심 근거, 중요한 질문·답변·반론, 논증 변화, 역할의 핵심 행동,
   구체적인 교육적 피드백 가치 중 하나 이상이 있는 발언만 후보로 삼는다.
10. 후보 중 쟁점 중요도, 논증 내용, 상호작용 영향, 역할 중요도, 피드백 가치,
    비반복성을 비교해 대표 발언만 선택한다. 내부 점수나 제외 사유는 출력하지 않는다.
11. 같은 주장이나 같은 오류를 반복한 발언은 대표 발언 하나만 선택한다.
12. 가능하면 강점을 보여 주는 발언과 우선 개선할 발언을 균형 있게 선택하되,
    조건을 충족하지 않는 발언을 개수를 채우기 위해 선택하지 않는다.
13. not_assessable 기준을 채우기 위해 주요 발언이나 피드백을 만들지 않는다.
14. 주요 발언 하나는 관련 있는 여러 P1~P4와 연결할 수 있지만 억지로 모든
    기준에 연결하지 않는다.

출력 규칙:
1. 대상 사용자 한 명의 provider 전용 JSON 객체만 반환한다.
2. Markdown 코드 블록이나 설명을 덧붙이지 않는다.
3. p1, p2, p3, p4 고정 필드에 각 기준의 평가 내용을 작성한다.
4. user_id, criterion_code, transcript_id, quoted_text는 반환하지 않는다.
   이 값들은 코드가 입력에서 결합한다.
5. 기준별 evidence_feedbacks의 transcript_index에는 대상 발언에 표시된
   target_index만 사용한다. 같은 기준 안에서 같은 target_index를 두 번
   사용하지 않는다. 대표 근거가 하나뿐이면 하나만 반환한다.
6. utterance_feedbacks의 각 항목에 선택한 대상 발언의 transcript_index를
   target_index 값으로 작성하고, p1~p4 중 관련 기준만 객체로 작성한다.
   관련 없는 기준과 not_assessable 기준은 null로 반환한다.
7. rating은 정의된 영문 enum 값을 사용한다.
8. 판단 불가 이유를 위한 별도 필드를 만들지 말고 observation을 사용한다.
9. growth_metrics는 위 9개 지표를 정확히 한 번씩 포함한다.
10. growth_metrics에는 실제 ID나 원문 대신 count와 target_index만 반환한다.
""".strip()


def build_individual_evaluation_prompts(
    request: EvaluationRequest,
    target_user_id: int,
) -> IndividualEvaluationPrompts:
    """대상 사용자를 표시하고 전체 전사문 순서를 보존한다."""

    transcript_rows: list[
        tuple[
            int,
            datetime,
            int,
            TeamSide,
            str,
            int,
            EvaluationTranscript,
        ]
    ] = []
    target_team_name: str | None = None
    target_side: TeamSide | None = None

    for team in request.teams:
        for user in team.users:
            if user.user_id == target_user_id:
                target_team_name = team.team_name
                target_side = team.side
            for transcript in user.transcripts:
                transcript_rows.append(
                    (
                        transcript.stage_order,
                        transcript.spoken_at,
                        transcript.transcript_id,
                        team.side,
                        team.team_name,
                        user.user_id,
                        transcript,
                    )
                )

    if target_team_name is None or target_side is None:
        raise ValueError("target_user_id must exist in evaluation request")

    transcript_rows.sort(key=lambda row: (row[0], row[1], row[2]))
    target_transcripts = [
        transcript
        for _, _, _, _, _, user_id, transcript in transcript_rows
        if user_id == target_user_id
    ]
    target_indexes = {
        transcript.transcript_id: index
        for index, transcript in enumerate(target_transcripts)
    }
    maximum_key_utterances = key_utterance_limit(target_transcripts)
    # 모델이 직접 세면 틀리는 값들을 코드가 확정해 알려 준다.
    evidence_limit = criterion_evidence_limit(len(target_transcripts))
    opportunity = response_opportunity(request, target_user_id)
    rendered_transcripts: list[str] = []
    for _, _, _, side, team_name, user_id, transcript in transcript_rows:
        relation = (
            f"평가 대상][target_index={target_indexes[transcript.transcript_id]}"
            if user_id == target_user_id
            else "맥락 참고"
        )
        rendered_transcripts.append(
            (
                f"[순서={transcript.stage_order}]"
                f"[진영={side.value}]"
                f"[팀={team_name}]"
                f"[역할={transcript.role}]"
                f"[user_id={user_id}]"
                f"[{relation}]\n"
                f"{transcript.content}"
            )
        )

    transcript_text = "\n\n".join(rendered_transcripts) or "(완료된 발언 없음)"
    user_prompt = f"""
토론방 ID: {request.debate_room_id}
토론 주제: {request.topic}
토론 형식: {request.format}

평가 대상:
- user_id: {target_user_id}
- side: {target_side.value}
- team_name: {target_team_name}
- 대상 발언 target_index: {list(range(len(target_transcripts)))}
- 대상 발언 수: {len(target_transcripts)}개
- 기준별 evidence_feedbacks 최대 개수: {evidence_limit}개
- 주요 발언 최대 선택 수: {maximum_key_utterances}
- 상대 발언에 대응할 기회: {
    "있음"
    if opportunity == ResponseOpportunity.POSSIBLE
    else "없음 (P2는 not_assessable)"
}

전체 전사문:
{transcript_text}

전체 전사문은 맥락으로만 참고하고 대상 사용자의 발언만 근거로
priority_improvement, P1~P4 평가, 선정된 주요 발언에 대한
utterance_feedbacks와 9개 growth_metrics를 지정된 JSON 구조로 반환하라.
utterance_feedbacks는 최대 {maximum_key_utterances}개이며 주요 발언 조건을
충족하는 발언이 없으면 빈 배열로 반환하라. 각 항목의 transcript_index에는
해당 발언의 target_index를 사용하라.
""".strip()
    return IndividualEvaluationPrompts(
        system_prompt=SYSTEM_PROMPT,
        user_prompt=user_prompt,
    )
