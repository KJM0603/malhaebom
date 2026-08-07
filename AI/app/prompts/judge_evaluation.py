"""LLM-as-a-Judge 실험용 프롬프트 (judge-rubric-v1).

Judge는 후보 모델의 이름을 알 수 없어야 하므로 이 빌더는 모델 정보를
받지 않는다. 후보 결과는 등급·관찰·개선점·근거 순번만 요약해 전달한다.
"""

from __future__ import annotations

from dataclasses import dataclass
from datetime import datetime
import json

from app.prompts.evaluation_policy import COMMON_EVALUATION_POLICY
from app.prompts.individual_evaluation import (
    INDIVIDUAL_RATING_EXAMPLES,
    INDIVIDUAL_RUBRIC,
)
from app.prompts.team_evaluation import TEAM_RATING_EXAMPLES, TEAM_RUBRIC
from app.schemas.evaluation import (
    EvaluationRequest,
    EvaluationTranscript,
    TeamSide,
)
from app.schemas.judge_evaluation import JUDGE_RUBRIC_VERSION


@dataclass(frozen=True)
class JudgeEvaluationPrompts:
    """Judge provider 호출에 전달할 system/user 프롬프트."""

    system_prompt: str
    user_prompt: str


JUDGE_RULES = """
Judge 규칙:
1. 후보 모델의 등급을 정답으로 간주하지 마라.
2. 먼저 전사문과 루브릭만으로 독립적인 판정(reference_rating,
   reference_evidence_indexes)을 수행하라. 그다음에 후보 결과를 평가하라.
3. 발언 수나 문장 길이만으로 수행 수준을 판단하지 마라.
4. not_assessable(기회·자료 부족)과 needs_improvement(기회가 있었지만
   핵심 행동 없음)를 구분하라. 후보가 이 둘을 바꿔 판정했으면
   not_assessable_error를 true로 표시하라.
5. 근거는 반드시 아래에 순번이 표시된 발언이어야 한다. 순번이 없는
   발언이나 다른 참여자의 발언을 근거로 쓰지 마라.

출력 규칙:
1. JSON 객체 하나만 반환하고 Markdown 코드 블록이나 설명을 덧붙이지 않는다.
2. 각 고정 필드에 해당 기준의 판정을 작성한다.
3. reference_evidence_indexes에는 아래 발언에 표시된 순번만 사용한다.
4. reference_rating이 not_assessable이면 reference_evidence_indexes를
   빈 배열로 반환한다.
5. reason은 판정 근거를 한두 문장으로 쓴다.
""".strip()


INDIVIDUAL_OWNERSHIP_RULES = """
개인 평가 소유권 규칙:
1. 대상 사용자의 발언과 다른 참여자의 발언을 엄격하게 구분한다.
2. 같은 팀원과 상대 팀 발언은 맥락 파악에만 사용한다.
3. 후보가 다른 참여자의 행동, 주장 또는 표현을 대상 사용자의 수행으로
   서술했으면 내용 오류로 판정한다.
""".strip()


TEAM_OWNERSHIP_RULES = """
팀 평가 소유권 규칙:
1. 판정 대상 팀의 발언과 상대 팀의 발언을 엄격하게 구분한다.
2. 후보가 상대 팀의 행동이나 주장을 대상 팀의 수행으로 서술했으면
   내용 오류로 판정한다.
""".strip()


# COMMON_EVALUATION_POLICY를 반드시 포함한다.  Judge가 후보와 같은 규칙으로
# 채점해야 하며, 특히 "자료 부족을 needs_improvement로 평가하지 않는다"와
# "한두 단어 수준이면 not_assessable"이 빠지면 Judge가 조각 발언을 수행
# 실패로 오판한다(judge-rubric-v1에서 실제로 발생).
INDIVIDUAL_JUDGE_SYSTEM_PROMPT = f"""
당신은 초등·중학생 토론 평가 결과를 검증하는 심사자다. 다른 평가
도우미가 작성한 개인 평가(P1~P4)가 루브릭에 맞는지 판정한다.
(judge 루브릭 버전: {JUDGE_RUBRIC_VERSION})

{COMMON_EVALUATION_POLICY}

{INDIVIDUAL_RUBRIC}

{INDIVIDUAL_RATING_EXAMPLES}

{INDIVIDUAL_OWNERSHIP_RULES}

{JUDGE_RULES}
""".strip()


TEAM_JUDGE_SYSTEM_PROMPT = f"""
당신은 초등·중학생 토론 평가 결과를 검증하는 심사자다. 다른 평가
도우미가 작성한 팀 평가(T1~T4)가 루브릭에 맞는지 판정한다.
(judge 루브릭 버전: {JUDGE_RUBRIC_VERSION})

{COMMON_EVALUATION_POLICY}

{TEAM_RUBRIC}

{TEAM_RATING_EXAMPLES}

{TEAM_OWNERSHIP_RULES}

{JUDGE_RULES}
""".strip()


def _sorted_transcripts(
    transcripts: list[EvaluationTranscript],
) -> list[EvaluationTranscript]:
    return sorted(
        transcripts,
        key=lambda transcript: (
            transcript.stage_order,
            transcript.spoken_at,
            transcript.transcript_id,
        ),
    )


def _render_candidate_summary(candidate_summary: dict[str, dict]) -> str:
    return json.dumps(candidate_summary, ensure_ascii=False, indent=2)


def build_individual_judge_prompts(
    request: EvaluationRequest,
    target_user_id: int,
    candidate_summary: dict[str, dict],
) -> JudgeEvaluationPrompts:
    """대상 사용자 발언에 순번을 표시하고 후보 개인 평가를 요약해 전달한다."""

    transcript_rows: list[
        tuple[int, datetime, int, TeamSide, str, int, EvaluationTranscript]
    ] = []
    target_transcripts: list[EvaluationTranscript] = []
    for team in request.teams:
        for user in team.users:
            if user.user_id == target_user_id:
                target_transcripts.extend(user.transcripts)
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
    if not target_transcripts and target_user_id not in {
        user.user_id for team in request.teams for user in team.users
    }:
        raise ValueError("target_user_id must exist in evaluation request")

    transcript_rows.sort(key=lambda row: (row[0], row[1], row[2]))
    target_indexes = {
        transcript.transcript_id: index
        for index, transcript in enumerate(
            _sorted_transcripts(target_transcripts)
        )
    }

    rendered: list[str] = []
    for _, _, _, side, team_name, user_id, transcript in transcript_rows:
        relation = (
            f"평가 대상][index={target_indexes[transcript.transcript_id]}"
            if user_id == target_user_id
            else "맥락 참고"
        )
        rendered.append(
            (
                f"[순서={transcript.stage_order}]"
                f"[진영={side.value}]"
                f"[팀={team_name}]"
                f"[역할={transcript.role}]"
                f"[{relation}]\n"
                f"{transcript.content}"
            )
        )
    transcript_text = "\n\n".join(rendered) or "(완료된 발언 없음)"

    user_prompt = f"""
토론 주제: {request.topic}
토론 형식: {request.format}

판정 대상 사용자의 발언 순번: {list(range(len(target_transcripts)))}

전체 전사문 (index가 표시된 발언만 판정 대상 사용자의 발언이다):
{transcript_text}

후보 평가 결과 (검증 대상):
{_render_candidate_summary(candidate_summary)}

먼저 전사문과 루브릭만으로 P1~P4를 독립 판정한 뒤, 후보 결과의 등급
적절성·근거 관련성·판단불가 오류·피드백 품질을 지정된 JSON 구조로
반환하라.
""".strip()
    return JudgeEvaluationPrompts(
        system_prompt=INDIVIDUAL_JUDGE_SYSTEM_PROMPT,
        user_prompt=user_prompt,
    )


def build_team_judge_prompts(
    request: EvaluationRequest,
    side: TeamSide,
    candidate_summary: dict[str, dict],
) -> JudgeEvaluationPrompts:
    """판정 대상 팀 발언에 순번을 표시하고 후보 팀 평가를 요약해 전달한다."""

    target_team = next(
        (team for team in request.teams if team.side == side),
        None,
    )
    if target_team is None:
        raise ValueError("side must exist in evaluation request")

    side_transcripts = _sorted_transcripts(
        [
            transcript
            for user in target_team.users
            for transcript in user.transcripts
        ]
    )
    side_indexes = {
        transcript.transcript_id: index
        for index, transcript in enumerate(side_transcripts)
    }

    transcript_rows: list[
        tuple[int, datetime, int, TeamSide, str, EvaluationTranscript]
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
                        transcript,
                    )
                )
    transcript_rows.sort(key=lambda row: (row[0], row[1], row[2]))

    rendered: list[str] = []
    for _, _, _, row_side, team_name, transcript in transcript_rows:
        relation = (
            f"판정 대상 팀][index={side_indexes[transcript.transcript_id]}"
            if row_side == side
            else "상대 팀"
        )
        rendered.append(
            (
                f"[순서={transcript.stage_order}]"
                f"[진영={row_side.value}]"
                f"[팀={team_name}]"
                f"[역할={transcript.role}]"
                f"[{relation}]\n"
                f"{transcript.content}"
            )
        )
    transcript_text = "\n\n".join(rendered) or "(완료된 발언 없음)"

    user_prompt = f"""
토론 주제: {request.topic}
토론 형식: {request.format}

판정 대상 팀: {side.value} ({target_team.team_name})
판정 대상 팀의 발언 순번: {list(range(len(side_transcripts)))}

전체 전사문 (index가 표시된 발언만 판정 대상 팀의 발언이다):
{transcript_text}

후보 평가 결과 (검증 대상):
{_render_candidate_summary(candidate_summary)}

먼저 전사문과 루브릭만으로 T1~T4를 독립 판정한 뒤, 후보 결과의 등급
적절성·근거 관련성·판단불가 오류·피드백 품질을 지정된 JSON 구조로
반환하라.
""".strip()
    return JudgeEvaluationPrompts(
        system_prompt=TEAM_JUDGE_SYSTEM_PROMPT,
        user_prompt=user_prompt,
    )
