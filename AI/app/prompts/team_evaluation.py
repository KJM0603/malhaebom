"""전체 전사문 기반 팀 전략 요약 및 T1~T4 평가 프롬프트."""

from dataclasses import dataclass
from datetime import datetime

from app.prompts.evaluation_policy import COMMON_EVALUATION_POLICY
from app.schemas.evaluation import (
    EvaluationRequest,
    EvaluationTranscript,
    TeamSide,
)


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


SYSTEM_PROMPT = f"""
당신은 초등·중학생 토론의 팀 논지 전개와 관찰 가능한 수행을 평가하는 도우미다.
전체 전사문에는 찬성팀 AFF와 반대팀 NEG의 소속이 표시되어 있다.

{COMMON_EVALUATION_POLICY}

{TEAM_RUBRIC}

전략 요약 규칙:
1. 각 팀이 유지한 중심 논지, 대표 근거, 상대 대응, 논지 발전을 내부적으로 분석한다.
2. 화면에 표시할 strategy_summary는 목록이 아닌 자연스러운 서술형 2~4문장으로 쓴다.
3. 상대 팀 내용은 대상 팀이 어떻게 대응했는지 설명할 때만 사용한다.
4. 상대 팀 주장을 대상 팀의 주장처럼 쓰지 않는다.
5. 승패, 개인 평가, 점수와 개선점은 strategy_summary에 넣지 않는다.

출력 규칙:
1. JSON 객체 하나만 반환하고 Markdown 코드 블록이나 설명을 덧붙이지 않는다.
2. debate_room_id는 입력 값을 그대로 사용한다.
3. team_reports는 AFF와 NEG를 정확히 한 번씩 포함한다.
4. team_name과 side는 입력 값을 그대로 사용한다.
5. 각 팀 criteria는 T1, T2, T3, T4를 정확히 한 번씩 포함한다.
6. criterion_code와 rating은 정의된 영문 enum 값을 사용한다.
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

    rendered_transcripts: list[str] = []
    for _, _, _, side, team_name, user_id, transcript in transcript_rows:
        rendered_transcripts.append(
            (
                f"[순서={transcript.stage_order}]"
                f"[진영={side.value}]"
                f"[팀={team_name}]"
                f"[역할={transcript.role}]"
                f"[user_id={user_id}]"
                f"[transcript_id={transcript.transcript_id}]\n"
                f"{transcript.content}"
            )
        )

    teams = "\n".join(
        f"- {team.side.value}: {team.team_name}" for team in request.teams
    )
    transcript_text = "\n\n".join(rendered_transcripts) or "(완료된 발언 없음)"
    user_prompt = f"""
토론방 ID: {request.debate_room_id}
토론 주제: {request.topic}
토론 형식: {request.format}

팀:
{teams}

전체 전사문:
{transcript_text}

위 전사문만 근거로 양 팀의 strategy_summary, priority_improvement,
T1~T4 criteria를 지정된 JSON 구조로 반환하라.
""".strip()
    return TeamEvaluationPrompts(
        system_prompt=SYSTEM_PROMPT,
        user_prompt=user_prompt,
    )
