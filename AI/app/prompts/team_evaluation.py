"""전체 전사문 기반 팀 전략 요약 및 T1~T4 평가 프롬프트."""

from dataclasses import dataclass
from datetime import datetime

from app.prompts.evaluation_policy import COMMON_EVALUATION_POLICY
from app.schemas.evaluation import (
    EvaluationRequest,
    EvaluationTranscript,
    TeamSide,
)
from app.services.debate_structure import criterion_evidence_limit


@dataclass(frozen=True)
class TeamEvaluationPrompts:
    """provider 호출에 전달할 system/user 프롬프트."""

    system_prompt: str
    user_prompt: str


TEAM_RUBRIC = """
팀 평가 기준:
- T1 입장과 논증 구성
  strong: 입장이 분명하고 핵심 주장들이 연결되며 전체 논증이 일관된다.
  partial: 입장과 주장은 있으나 연결, 구조 또는 일관성 일부가 부족하다.
  needs_improvement: 입론 기회가 있었지만 입장이 불명확하거나 주장이 단편적·모순적이다.
  not_assessable: 입론 또는 주장 발언이 없어 입장을 확인할 수 없다.
- T2 근거의 적절한 사용
  strong: 관련성 있는 근거를 제시하고 주장과의 연결을 분명히 설명한다.
  partial: 근거는 있으나 연결, 구체성, 신뢰성 또는 적용이 일부 부족하다.
  needs_improvement: 근거 제시 기회가 있었지만 근거가 없거나 주장과 무관하다.
  not_assessable: 평가할 주장이나 근거 사용 발언이 없다.
- T3 질문·답변·반론
  strong: 상대의 구체적인 주장이나 근거를 짚고 쟁점을 실질적으로 발전시킨다.
  partial: 상대에게 대응하지만 핵심을 일부 비켜가거나 설명이 충분하지 않다.
  needs_improvement: 대응 기회가 있었지만 무관한 답변, 회피 또는 단순 부정에 그친다.
  not_assessable: 질문·답변·반론 단계나 실질적인 대응 기회가 없다.
- T4 쟁점 종합과 팀 발전
  strong: 주요 쟁점과 양측 논의를 반영하고 팀원 발언을 연결해 논증을 발전시킨다.
  partial: 일부 쟁점이나 팀 발언을 정리하지만 중요한 논의가 빠지거나 반복이 섞인다.
  needs_improvement: 종합 기회가 있었지만 초기 주장을 반복하거나 핵심 쟁점을 반영하지 못한다.
  not_assessable: 최종 정리 단계가 없거나 종합할 토론 내용이 충분하지 않다.
""".strip()


TEAM_RATING_EXAMPLES = """
팀 평가 등급 예시 (관찰해야 하는 행동의 예시이며 모범 답안이 아니다):
- T1 입장과 논증 구성
  strong 예: 입론에서 밝힌 입장을 반론과 정리 단계에서도 같은 흐름으로
    유지하고 팀원들의 주장이 서로 연결된다.
  partial 예: 입장은 분명하지만 팀원마다 주장이 흩어져 하나의 흐름으로
    이어지지 않는다.
  needs_improvement 예: 입론 기회가 있었는데 입장이 무엇인지 확인되지
    않거나 발언마다 입장이 달라진다.
  not_assessable 예: 입론이나 주장 발언 자체가 없다.
- T2 근거의 적절한 사용
  strong 예: 주장마다 관련 자료나 경험을 제시하고 그 근거가 주장을
    뒷받침하는 이유를 설명한다.
  partial 예: 근거를 제시하지만 출처나 상황 설명 없이 숫자만 말한다.
  needs_improvement 예: 근거 제시 기회가 있었는데 주장만 반복하거나
    주장과 무관한 근거를 든다.
  not_assessable 예: 평가할 주장이나 근거 발언이 없다.
- T3 질문·답변·반론
  strong 예: 상대 근거의 약점을 구체적으로 짚어 반박하고 상대 질문의
    핵심에 직접 답한다.
  partial 예: 상대에게 답하지만 질문의 일부만 다루거나 이유 설명이 짧다.
  needs_improvement 예: 대응 기회가 있었는데 무관한 답을 하거나 단순히
    "아니다"라고만 한다.
  not_assessable 예: 질문·답변·반론 단계가 없거나 대응할 기회가 없었다.
- T4 쟁점 종합과 팀 발전
  strong 예: 마지막 정리에서 양측이 다툰 쟁점을 짚고 팀원들의 발언을
    묶어 처음보다 발전된 논증으로 마무리한다.
  partial 예: 일부 쟁점은 정리하지만 상대가 제기한 중요한 지적이 빠진다.
  needs_improvement 예: 정리 기회가 있었는데 입론 내용을 그대로 반복한다.
  not_assessable 예: 최종 정리 단계가 없거나 종합할 논의가 충분하지 않다.
""".strip()


SYSTEM_PROMPT = f"""
당신은 초등·중학생 토론의 팀 논지 전개와 관찰 가능한 수행을 평가하는 도우미다.
전체 전사문에는 찬성팀 AFF와 반대팀 NEG의 소속이 표시되어 있다.

{COMMON_EVALUATION_POLICY}

{TEAM_RUBRIC}

{TEAM_RATING_EXAMPLES}

전략 요약 규칙:
1. 각 팀이 유지한 중심 논지, 대표 근거, 상대 대응, 논지 발전을 내부적으로 분석한다.
2. 화면에 표시할 strategy_summary는 목록이 아닌 자연스러운 서술형 2~4문장으로 쓴다.
3. 상대 팀 내용은 대상 팀이 어떻게 대응했는지 설명할 때만 사용한다.
4. 상대 팀 주장을 대상 팀의 주장처럼 쓰지 않는다.
5. 승패, 개인 평가, 점수와 개선점은 strategy_summary에 넣지 않는다.

팀 평가 판정 경계:
1. T3는 해당 팀이 상대 발언 뒤에 실제로 말한 차례가 있을 때만 평가
   가능하다. 그런 차례가 없으면 not_assessable이다.
2. T4는 앞선 논의를 정리하는 성격의 발언이 전사문에 있을 때만 평가
   가능하다. 입론·반론만 있고 정리 발언이 없으면 종합할 기회가 없던
   것이므로 not_assessable이다.
3. 어떤 기준이든 근거로 인용할 그 팀의 발언을 하나도 고를 수 없으면
   needs_improvement가 아니라 not_assessable이다.

출력 규칙:
1. JSON 객체 하나만 반환하고 Markdown 코드 블록이나 설명을 덧붙이지 않는다.
2. 최상위 aff에는 찬성팀, neg에는 반대팀 평가 내용만 작성한다.
3. 각 팀의 t1, t2, t3, t4에 해당 기준의 평가 내용을 작성한다.
4. debate_room_id, team_name, side, criterion_code, transcript_id,
   quoted_text는 반환하지 않는다. 이 값들은 코드가 입력에서 결합한다.
5. evidence_feedbacks의 transcript_index는 해당 팀 발언에 표시된
   근거순번만 사용한다. 같은 기준 안에서 같은 근거순번을 두 번 사용하지
   않는다. 대표 근거가 하나뿐이면 하나만 반환한다.
6. rating은 정의된 영문 enum 값을 사용한다.
""".strip()


def build_team_evaluation_prompts(
    request: EvaluationRequest,
) -> TeamEvaluationPrompts:
    """소속과 순서를 보존한 전체 전사문 프롬프트를 만든다."""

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
    for team in request.teams:
        for user in team.users:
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
    transcript_rows.sort(key=lambda row: (row[0], row[1], row[2]))
    side_transcripts = {
        team.side: sorted(
            (
                transcript
                for user in team.users
                for transcript in user.transcripts
            ),
            key=lambda transcript: (
                transcript.stage_order,
                transcript.spoken_at,
                transcript.transcript_id,
            ),
        )
        for team in request.teams
    }
    evidence_indexes = {
        (side, transcript.transcript_id): index
        for side, transcripts in side_transcripts.items()
        for index, transcript in enumerate(transcripts)
    }

    rendered_transcripts: list[str] = []
    for _, _, _, side, team_name, user_id, transcript in transcript_rows:
        rendered_transcripts.append(
            (
                f"[순서={transcript.stage_order}]"
                f"[진영={side.value}]"
                f"[팀={team_name}]"
                f"[역할={transcript.role}]"
                f"[근거순번={evidence_indexes[(side, transcript.transcript_id)]}]"
                f"[화자순번={user_id}]\n"
                f"{transcript.content}"
            )
        )

    teams = "\n".join(
        f"- {team.side.value}: {team.team_name}" for team in request.teams
    )
    allowed_transcript_ids = "\n".join(
        (
            f"- {team.side.value} 근거순번: "
            f"{list(range(len(side_transcripts[team.side])))}"
            f" (발언 {len(side_transcripts[team.side])}개, "
            f"기준별 최대 "
            f"{criterion_evidence_limit(len(side_transcripts[team.side]))}개)"
        )
        for team in request.teams
    )
    transcript_text = "\n\n".join(rendered_transcripts) or "(완료된 발언 없음)"
    user_prompt = f"""
토론방 ID: {request.debate_room_id}
토론 주제: {request.topic}
토론 형식: {request.format}

팀:
{teams}

팀별 대표 근거에 사용할 수 있는 근거순번:
{allowed_transcript_ids}

전체 전사문:
{transcript_text}

위 전사문만 근거로 양 팀의 strategy_summary, priority_improvement,
고정 필드 t1~t4를 지정된 JSON 구조로 반환하라.
evidence_feedbacks에는 위에서 허용한 해당 팀 근거순번만 사용하라.
""".strip()
    return TeamEvaluationPrompts(
        system_prompt=SYSTEM_PROMPT,
        user_prompt=user_prompt,
    )
