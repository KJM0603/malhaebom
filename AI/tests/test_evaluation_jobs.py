"""AI-013 평가 job의 원자적 완료·실패 상태 테스트."""

import asyncio
from datetime import datetime, timedelta

from app.errors import EvaluationRetryExhaustedError
from app.schemas.evaluation import (
    EvaluationRequest,
    IndividualEvaluationBatchResult,
    TeamEvaluationBatchResult,
)
from app.schemas.jobs import JobStatus, JobType
from app.services.jobs import job_store, process_evaluation_job


def _request() -> EvaluationRequest:
    start = datetime(2026, 7, 31, 10, 0, 0)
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
                                    "role": "입론",
                                    "stage_order": 1,
                                    "content": "사회적 비용을 줄여야 합니다.",
                                    "spoken_at": start,
                                    "ended_at": start + timedelta(minutes=1),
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
                                    "role": "입론",
                                    "stage_order": 2,
                                    "content": "벌점보다 교육이 먼저입니다.",
                                    "spoken_at": start + timedelta(minutes=2),
                                    "ended_at": start + timedelta(minutes=3),
                                }
                            ],
                        }
                    ],
                },
            ],
        }
    )


def _criterion(code: str) -> dict:
    return {
        "criterion_code": code,
        "rating": "partial",
        "observation": "일부 수행이 확인됩니다.",
        "improvement": "설명을 구체화해 보세요.",
        "transcript_feedbacks": [],
    }


def _team_result() -> TeamEvaluationBatchResult:
    return TeamEvaluationBatchResult.model_validate(
        {
            "debate_room_id": 17,
            "team_reports": [
                {
                    "team_name": "찬성팀",
                    "side": "AFF",
                    "strategy_summary": "사회적 비용을 중심으로 주장했습니다.",
                    "priority_improvement": "근거 연결을 보완합니다.",
                    "criteria": [
                        _criterion(f"T{number}") for number in range(1, 5)
                    ],
                },
                {
                    "team_name": "반대팀",
                    "side": "NEG",
                    "strategy_summary": "교육 우선 접근을 주장했습니다.",
                    "priority_improvement": "사례를 보완합니다.",
                    "criteria": [
                        _criterion(f"T{number}") for number in range(1, 5)
                    ],
                },
            ],
        }
    )


def _individual_result() -> IndividualEvaluationBatchResult:
    transcript_by_user = {
        101: (11, "사회적 비용을 줄여야 합니다."),
        201: (21, "벌점보다 교육이 먼저입니다."),
    }
    return IndividualEvaluationBatchResult.model_validate(
        {
            "debate_room_id": 17,
            "individual_reports": [
                {
                    "user_id": user_id,
                    "priority_improvement": "근거 연결을 보완합니다.",
                    "criteria": [
                        _criterion(f"P{number}") for number in range(1, 5)
                    ],
                    "utterance_feedbacks": [
                        {
                            "transcript_id": transcript_by_user[user_id][0],
                            "feedbacks": [
                                {
                                    "criterion_code": "P1",
                                    "quoted_text": (
                                        transcript_by_user[user_id][1]
                                    ),
                                    "observation": "주장이 확인됩니다.",
                                    "improvement": "근거를 구체화해 보세요.",
                                    "suggested_phrase": None,
                                }
                            ],
                        }
                    ],
                }
                for user_id in (101, 201)
            ],
        }
    )


class SuccessfulTeamService:
    async def evaluate(
        self,
        request: EvaluationRequest,
    ) -> TeamEvaluationBatchResult:
        return _team_result()


class SuccessfulIndividualService:
    async def evaluate_all(
        self,
        request: EvaluationRequest,
    ) -> IndividualEvaluationBatchResult:
        return _individual_result()


class FailingTeamService:
    async def evaluate(self, request: EvaluationRequest):
        raise EvaluationRetryExhaustedError(
            last_error_code="INVALID_LLM_RESPONSE"
        )


class FailingIndividualService:
    async def evaluate_all(self, request: EvaluationRequest):
        raise EvaluationRetryExhaustedError(
            last_error_code="EVALUATION_TIMEOUT"
        )


def _create_job(request: EvaluationRequest):
    return job_store.create(
        job_type=JobType.EVALUATION,
        debate_id=str(request.debate_room_id),
        evaluation_request=request,
    )


def setup_function() -> None:
    job_store.clear()


def test_evaluation_job_completes_only_after_all_results_succeed() -> None:
    """팀·개인·매핑 결과가 모두 성공해야 원자적으로 완료한다."""

    request = _request()
    accepted = _create_job(request)

    asyncio.run(
        process_evaluation_job(
            accepted.job_id,
            SuccessfulTeamService(),
            SuccessfulIndividualService(),
        )
    )

    job = job_store.get(accepted.job_id)
    assert job is not None
    assert job.status == JobStatus.COMPLETED
    assert job.failure is None
    assert job.result is not None
    assert job.result["debate_room_id"] == 17
    assert len(job.result["team_reports"]) == 2
    assert len(job.result["individual_reports"]) == 2
    assert [
        feedback["transcript_id"]
        for feedback in job.result["transcript_feedbacks"]
    ] == [11, 21]


def test_evaluation_job_does_not_store_partial_team_result() -> None:
    """개인 평가가 실패하면 먼저 성공한 팀 결과도 저장하지 않는다."""

    request = _request()
    accepted = _create_job(request)

    asyncio.run(
        process_evaluation_job(
            accepted.job_id,
            SuccessfulTeamService(),
            FailingIndividualService(),
        )
    )

    job = job_store.get(accepted.job_id)
    assert job is not None
    assert job.status == JobStatus.FAILED
    assert job.result is None
    assert job.failure is not None
    assert job.failure.code == "EVALUATION_RETRY_EXHAUSTED"


def test_evaluation_job_fails_without_calling_individual_after_team_failure() -> None:
    """팀 평가 실패 뒤 개인 평가나 부분 저장을 진행하지 않는다."""

    class UnexpectedIndividualService:
        async def evaluate_all(self, request: EvaluationRequest):
            raise AssertionError("individual service must not be called")

    request = _request()
    accepted = _create_job(request)

    asyncio.run(
        process_evaluation_job(
            accepted.job_id,
            FailingTeamService(),
            UnexpectedIndividualService(),
        )
    )

    job = job_store.get(accepted.job_id)
    assert job is not None
    assert job.status == JobStatus.FAILED
    assert job.result is None


def test_evaluation_job_fails_safely_when_request_is_missing() -> None:
    """평가 요청 원문이 없는 job은 안전한 고정 오류로 실패한다."""

    accepted = job_store.create(
        job_type=JobType.EVALUATION,
        debate_id="17",
    )

    asyncio.run(
        process_evaluation_job(
            accepted.job_id,
            SuccessfulTeamService(),
            SuccessfulIndividualService(),
        )
    )

    job = job_store.get(accepted.job_id)
    assert job is not None
    assert job.status == JobStatus.FAILED
    assert job.result is None
    assert job.failure is not None
    assert job.failure.code == "EVALUATION_REQUEST_NOT_FOUND"


def test_evaluation_request_is_kept_for_background_execution() -> None:
    """접수된 평가 요청을 provider 원문과 별개로 내부 보관한다."""

    request = _request()
    accepted = _create_job(request)

    assert job_store.get_evaluation_request(accepted.job_id) == request
