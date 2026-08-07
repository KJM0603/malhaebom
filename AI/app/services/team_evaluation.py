"""AI-009·010 팀 전략 요약과 T1~T4 평가 내부 서비스."""

from __future__ import annotations

import re

from app.clients.evaluation_llm import EvaluationLlmClient
from app.errors import EvaluationInvalidResponseError
from app.prompts.team_evaluation import build_team_evaluation_prompts
from app.schemas.evaluation import (
    EvaluationRequest,
    EvaluationTeam,
    EvaluationTranscript,
    Rating,
    TeamCriterionCode,
    TeamCriterionResult,
    TeamEvaluationBatchResult,
    TeamEvaluationResult,
    TeamSide,
    TranscriptFeedback,
)
from app.schemas.evaluation_generation import (
    GeneratedTeamReport,
    TeamEvaluationGenerationResult,
    rating_evidence_error,
)
from app.services.debate_structure import (
    ResponseOpportunity,
    side_response_opportunity,
)
from app.services.evaluation_material import has_assessable_material
from app.services.structured_llm import StructuredLlmExecutor
from app.services.student_text import (
    replace_side_codes,
    replace_side_codes_optional,
)


class TeamEvaluationError(Exception):
    """팀 평가 생성 또는 결과 검증 실패의 기본 오류."""


class TeamEvaluationResponseError(
    EvaluationInvalidResponseError,
    TeamEvaluationError,
):
    """모델 결과가 팀 평가 계약을 충족하지 못할 때 발생한다."""


def _normalize_text(value: str) -> str:
    """인용 비교를 위해 공백만 정규화하고 실제 단어는 바꾸지 않는다."""

    return re.sub(r"\s+", " ", value).strip()


def _insufficient_team_report(team: EvaluationTeam) -> TeamEvaluationResult:
    """평가 가능한 발언이 없는 팀을 추측 없이 판단 불가로 구성한다."""

    # 학생용 문장 규칙이 금지한 평가 용어("수행", "단편적")를 쓰지 않고,
    # 기준마다 무엇을 살펴볼 수 없었는지를 구분해 쓴다.
    reasons = {
        TeamCriterionCode.T1: "팀의 입장과 주장 흐름을",
        TeamCriterionCode.T2: "근거를 어떻게 사용했는지를",
        TeamCriterionCode.T3: "질문과 반론을",
        TeamCriterionCode.T4: "여러 내용을 묶어 정리했는지를",
    }
    criteria = [
        TeamCriterionResult(
            criterion_code=criterion_code,
            rating=Rating.NOT_ASSESSABLE,
            observation=(
                "팀 발언이 없거나 너무 짧아서 "
                f"{reasons[criterion_code]} 살펴보기 어려워요."
            ),
            improvement=(
                "평가 가능한 발언이 확보된 뒤 해당 기준의 개선점을 안내할 수 있어요."
            ),
            transcript_feedbacks=[],
        )
        for criterion_code in TeamCriterionCode
    ]
    return TeamEvaluationResult(
        team_name=team.team_name,
        side=team.side,
        strategy_summary=(
            "평가 가능한 팀 발언이 없어 주장 흐름을 요약하기 어려워요."
        ),
        priority_improvement=(
            "평가 자료가 충분하지 않아 우선 개선점을 제안하기 어려워요."
        ),
        criteria=criteria,
    )


def _transcripts_by_side(
    request: EvaluationRequest,
) -> dict[TeamSide, dict[int, EvaluationTranscript]]:
    """입력 발언을 진영과 transcript_id로 색인한다."""

    return {
        team.side: {
            transcript.transcript_id: transcript
            for user in team.users
            for transcript in user.transcripts
        }
        for team in request.teams
    }


def _ordered_transcripts_by_side(
    request: EvaluationRequest,
) -> dict[TeamSide, list[EvaluationTranscript]]:
    return {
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


def _validate_generated_team_result(
    generated: TeamEvaluationGenerationResult,
    transcripts_by_side: dict[TeamSide, list[EvaluationTranscript]],
    ignored_sides: set[TeamSide],
    overridden_criteria: set[tuple[TeamSide, str]] = frozenset(),
) -> None:
    """모델 응답의 참조 관계를 검사한다.

    `overridden_criteria`의 (진영, 기준) 조합은 서비스가 결과를 통째로
    덮어쓰므로 등급-근거 정합성 검사에서 제외한다. 버려질 내용 때문에
    재시도를 소모하고 팀 평가 전체가 실패하면 안 된다.
    """

    generated_by_side = {
        TeamSide.AFF: generated.aff,
        TeamSide.NEG: generated.neg,
    }
    for side, report in generated_by_side.items():
        if side in ignored_sides:
            continue
        transcript_count = len(transcripts_by_side[side])
        for field_name in ("t1", "t2", "t3", "t4"):
            criterion = getattr(report, field_name)
            if any(
                evidence.transcript_index >= transcript_count
                for evidence in criterion.evidence_feedbacks
            ):
                raise TeamEvaluationResponseError(
                    "team evidence index is outside the input transcript list"
                )
            if (side, field_name) in overridden_criteria:
                continue
            evidence_error = rating_evidence_error(criterion)
            if evidence_error is not None:
                raise TeamEvaluationResponseError(evidence_error)


# 대응 기회 자체가 없던 팀의 T3 문구. 수행이 나빴다는 뜻이 아니라
# 판단할 기회가 없었다는 뜻이 드러나야 하고, 사유별로 사실이 다르다.
_NO_TEAM_RESPONSE_OBSERVATIONS = {
    ResponseOpportunity.NO_OPPONENT_MATERIAL: (
        "상대 팀에서 답할 만한 발언이 확인되지 않아, 질문과 반론을 "
        "살펴보기 어려워요."
    ),
    ResponseOpportunity.ONLY_BEFORE_OPPONENT: (
        "상대 팀보다 먼저 말하는 차례만 있어서, 질문과 반론을 확인할 "
        "기회가 없었어요."
    ),
}
_NO_TEAM_RESPONSE_IMPROVEMENT = (
    "다음 토론에서 질문이나 반론 차례가 생기면 상대 의견에 직접 답해 보세요."
)


def _forced_t3_result(opportunity: ResponseOpportunity) -> TeamCriterionResult:
    """대응 기회가 없는 팀의 T3를 판단 불가로 확정한다."""

    return TeamCriterionResult(
        criterion_code=TeamCriterionCode.T3,
        rating=Rating.NOT_ASSESSABLE,
        observation=_NO_TEAM_RESPONSE_OBSERVATIONS[opportunity],
        improvement=_NO_TEAM_RESPONSE_IMPROVEMENT,
        transcript_feedbacks=[],
    )


def _assemble_generated_team_report(
    *,
    team: EvaluationTeam,
    generated: GeneratedTeamReport,
    transcripts: list[EvaluationTranscript],
    t3_opportunity: ResponseOpportunity,
) -> TeamEvaluationResult:
    criteria = []
    for criterion_code, field_name in (
        (TeamCriterionCode.T1, "t1"),
        (TeamCriterionCode.T2, "t2"),
        (TeamCriterionCode.T3, "t3"),
        (TeamCriterionCode.T4, "t4"),
    ):
        generated_criterion = getattr(generated, field_name)
        feedbacks = [
            TranscriptFeedback(
                transcript_id=transcripts[item.transcript_index].transcript_id,
                quoted_text=transcripts[item.transcript_index].content,
                observation=replace_side_codes(item.observation),
                improvement=replace_side_codes(item.improvement),
                suggested_phrase=replace_side_codes_optional(
                    item.suggested_phrase
                ),
            )
            for item in generated_criterion.evidence_feedbacks
        ]
        # 대응 기회의 존재는 판단 대상이 아니라 입력에서 확정되는 사실이다.
        # 기회가 없으면 모델의 T3 판정을 버리고 코드가 확정한다.
        if (
            criterion_code == TeamCriterionCode.T3
            and t3_opportunity != ResponseOpportunity.POSSIBLE
        ):
            criteria.append(_forced_t3_result(t3_opportunity))
            continue
        criteria.append(
            TeamCriterionResult(
                criterion_code=criterion_code,
                rating=generated_criterion.rating,
                observation=replace_side_codes(generated_criterion.observation),
                improvement=replace_side_codes(generated_criterion.improvement),
                transcript_feedbacks=feedbacks,
            )
        )
    return TeamEvaluationResult(
        team_name=team.team_name,
        side=team.side,
        strategy_summary=replace_side_codes(generated.strategy_summary),
        priority_improvement=replace_side_codes(
            generated.priority_improvement
        ),
        criteria=criteria,
    )


def validate_team_evaluation_result(
    request: EvaluationRequest,
    result: TeamEvaluationBatchResult,
    *,
    ignored_sides: set[TeamSide] | None = None,
) -> None:
    """입력과 팀 결과의 진영·팀명·근거 발언·인용 관계를 검증한다."""

    if result.debate_room_id != request.debate_room_id:
        raise TeamEvaluationResponseError(
            "team evaluation debate_room_id does not match request"
        )

    input_teams = {team.side: team for team in request.teams}
    transcripts = _transcripts_by_side(request)
    ignored_sides = ignored_sides or set()

    for report in result.team_reports:
        if report.side in ignored_sides:
            continue
        input_team = input_teams[report.side]
        if report.team_name != input_team.team_name:
            raise TeamEvaluationResponseError(
                f"{report.side.value} team_name does not match request"
            )

        side_transcripts = transcripts[report.side]
        for criterion in report.criteria:
            for feedback in criterion.transcript_feedbacks:
                transcript = side_transcripts.get(feedback.transcript_id)
                if transcript is None:
                    raise TeamEvaluationResponseError(
                        "team criterion feedback must reference a transcript "
                        "owned by the evaluated team"
                    )

                quoted_text = _normalize_text(feedback.quoted_text)
                transcript_text = _normalize_text(transcript.content)
                if quoted_text not in transcript_text:
                    raise TeamEvaluationResponseError(
                        "quoted_text must appear in the referenced transcript"
                    )


class TeamEvaluationService:
    """전체 전사문을 한 번 분석해 양 팀 요약과 평가를 생성한다."""

    def __init__(
        self,
        client: EvaluationLlmClient,
        executor: StructuredLlmExecutor,
    ) -> None:
        self._client = client
        self._executor = executor

    async def evaluate(
        self,
        request: EvaluationRequest,
    ) -> TeamEvaluationBatchResult:
        """모델 결과를 고정 스키마로 파싱하고 입력 참조 관계를 검증한다."""

        teams_by_side = {team.side: team for team in request.teams}
        sides_without_assessable_material = {
            team.side
            for team in request.teams
            if not has_assessable_material(
                transcript
                for user in team.users
                for transcript in user.transcripts
            )
        }

        if len(sides_without_assessable_material) == len(request.teams):
            result = TeamEvaluationBatchResult(
                debate_room_id=request.debate_room_id,
                team_reports=[
                    _insufficient_team_report(team) for team in request.teams
                ],
            )
            validate_team_evaluation_result(request, result)
            return result

        prompts = build_team_evaluation_prompts(request)
        transcripts_by_side = _ordered_transcripts_by_side(request)
        # 대응 기회가 없는 진영의 T3는 모델 응답과 무관하게 확정된다.
        # 버려질 T3 때문에 재시도가 소모되지 않도록 검증에서 먼저 제외한다.
        t3_opportunities = {
            team.side: side_response_opportunity(request, team.side)
            for team in request.teams
        }
        overridden_criteria = {
            (side, "t3")
            for side, opportunity in t3_opportunities.items()
            if opportunity != ResponseOpportunity.POSSIBLE
        }
        generated = await self._executor.execute(
            operation=lambda: self._client.generate_team_evaluation(
                system_prompt=prompts.system_prompt,
                user_prompt=prompts.user_prompt,
            ),
            result_schema=TeamEvaluationGenerationResult,
            semantic_validator=lambda value: _validate_generated_team_result(
                value,
                transcripts_by_side,
                sides_without_assessable_material,
                overridden_criteria,
            ),
            operation_name="team_evaluation",
        )

        generated_by_side = {
            TeamSide.AFF: generated.aff,
            TeamSide.NEG: generated.neg,
        }
        result = TeamEvaluationBatchResult(
            debate_room_id=request.debate_room_id,
            team_reports=[
                (
                    _insufficient_team_report(teams_by_side[side])
                    if side in sides_without_assessable_material
                    else _assemble_generated_team_report(
                        team=teams_by_side[side],
                        generated=generated_by_side[side],
                        transcripts=transcripts_by_side[side],
                        t3_opportunity=t3_opportunities[side],
                    )
                )
                for side in TeamSide
            ],
        )

        validate_team_evaluation_result(request, result)
        return result
