"""AI-016 개인 기준별 근거를 다시보기용 발언별 피드백으로 조립한다."""

from __future__ import annotations

from app.schemas.evaluation import (
    EvaluationRequest,
    IndividualEvaluationBatchResult,
)
from app.schemas.individual_result import (
    CriterionTranscriptFeedback,
    IndividualResultBundle,
    TranscriptFeedbackResult,
)
from app.services.individual_evaluation import (
    IndividualEvaluationResponseError,
    validate_individual_evaluation_result,
)


class IndividualResultError(Exception):
    """개인 결과 조립 입력이 원본 토론과 맞지 않을 때 발생한다."""


def assemble_individual_result(
    request: EvaluationRequest,
    evaluations: IndividualEvaluationBatchResult,
) -> IndividualResultBundle:
    """개인 P1~P4 근거를 transcript_id 기준으로 재배열한다."""

    if evaluations.debate_room_id != request.debate_room_id:
        raise IndividualResultError(
            "individual evaluation debate_room_id does not match request"
        )

    transcripts_by_user = {
        user.user_id: {
            transcript.transcript_id: transcript
            for transcript in user.transcripts
        }
        for team in request.teams
        for user in team.users
    }
    expected_user_ids = set(transcripts_by_user)
    actual_user_ids = {
        report.user_id for report in evaluations.individual_reports
    }
    if actual_user_ids != expected_user_ids:
        raise IndividualResultError(
            "individual evaluation users must match request participants exactly"
        )

    transcript_sort_keys = {
        transcript.transcript_id: (
            transcript.stage_order,
            transcript.spoken_at,
            transcript.transcript_id,
        )
        for team in request.teams
        for user in team.users
        for transcript in user.transcripts
    }
    feedbacks_by_transcript: dict[
        int,
        list[CriterionTranscriptFeedback],
    ] = {}

    for report in evaluations.individual_reports:
        try:
            validate_individual_evaluation_result(
                target_user_id=report.user_id,
                transcripts=transcripts_by_user[report.user_id],
                result=report,
            )
        except IndividualEvaluationResponseError as exc:
            raise IndividualResultError(str(exc)) from exc

        for criterion in report.criteria:
            for feedback in criterion.transcript_feedbacks:
                feedbacks_by_transcript.setdefault(
                    feedback.transcript_id,
                    [],
                ).append(
                    CriterionTranscriptFeedback(
                        criterion_code=criterion.criterion_code,
                        quoted_text=feedback.quoted_text,
                        observation=feedback.observation,
                        improvement=feedback.improvement,
                        suggested_phrase=feedback.suggested_phrase,
                    )
                )

    transcript_feedbacks = [
        TranscriptFeedbackResult(
            transcript_id=transcript_id,
            feedbacks=sorted(
                feedbacks,
                key=lambda feedback: feedback.criterion_code.value,
            ),
        )
        for transcript_id, feedbacks in sorted(
            feedbacks_by_transcript.items(),
            key=lambda item: transcript_sort_keys[item[0]],
        )
    ]
    return IndividualResultBundle(
        debate_room_id=request.debate_room_id,
        individual_reports=evaluations.individual_reports,
        transcript_feedbacks=transcript_feedbacks,
    )
