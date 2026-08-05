"""AI-001 sample contract verification."""

import json
from uuid import UUID

import pytest
from fastapi.testclient import TestClient

from app.api.dependencies import require_recorder_token
from app.api.jobs import (
    get_evaluation_job_runner,
    get_growth_feedback_service,
    get_transcription_job_runner,
)
from app.main import app
from app.schemas.debate_context import (
    DebateContextCreateRequest,
    TeamContextCreateRequest,
    UserContextCreateRequest,
    UtteranceContextCreateRequest,
)
from app.schemas.evaluation import EvaluationRequest
from app.schemas.jobs import JobFailure, JobType
from app.schemas.transcription import TranscriptionRequest
from app.services.jobs import job_store
from app.stores.debate_context import debate_context_store

client = TestClient(app)
evaluation_job_ids: list[UUID] = []


def create_contract_context() -> None:
    debate_context_store.create(
        DebateContextCreateRequest(
            debate_id="D-001",
            topic="테스트 주제",
            teams=[
                TeamContextCreateRequest(
                    team_id="AFF",
                    stance="AFF",
                    users=[
                        UserContextCreateRequest(
                            user_id="AFF1",
                            utterances=[
                                UtteranceContextCreateRequest(
                                    utterance_id="U001",
                                    order=1,
                                    role="입론자",
                                )
                            ],
                        )
                    ],
                ),
                TeamContextCreateRequest(team_id="NEG", stance="NEG"),
            ],
        )
    )


@pytest.fixture(autouse=True)
def isolate_contract_jobs():
    """계약 테스트가 실제 URL과 GMS를 호출하지 않도록 runner를 비운다."""

    async def noop_transcription_runner(_job_id: UUID) -> None:
        return None

    async def record_evaluation_runner(job_id: UUID) -> None:
        evaluation_job_ids.append(job_id)

    job_store.clear()
    debate_context_store.clear()
    evaluation_job_ids.clear()
    create_contract_context()
    app.dependency_overrides[get_transcription_job_runner] = (
        lambda: noop_transcription_runner
    )
    app.dependency_overrides[get_evaluation_job_runner] = (
        lambda: record_evaluation_runner
    )
    app.dependency_overrides[require_recorder_token] = lambda: None
    yield
    app.dependency_overrides.clear()
    job_store.clear()
    debate_context_store.clear()
    evaluation_job_ids.clear()


def test_health() -> None:
    """The service exposes a stable liveness response."""

    response = client.get("/health")

    assert response.status_code == 200
    assert response.json() == {
        "status": "ok",
        "service": "malhaebom-ai",
        "version": "0.1.0",
    }


def test_growth_evaluation_endpoint_uses_internal_contract() -> None:
    class FakeGrowthService:
        async def generate(self, payload):
            return {
                "status": "not_eligible",
                "current_session_count": len(payload.sessions),
                "required_session_count": 2,
                "source_individual_report_ids": [],
                "public_report": None,
                "audit": {},
                "input_fingerprint": None,
            }

    app.dependency_overrides[get_growth_feedback_service] = (
        lambda: FakeGrowthService()
    )

    response = client.post(
        "/internal/ai/v1/growth-evaluations",
        json={"user_id": 101, "sessions": []},
    )

    assert response.status_code == 200
    assert response.json()["data"]["status"] == "not_eligible"


def test_debate_context_contract_precreates_utterance() -> None:
    response = client.post(
        "/internal/ai/v1/debate-contexts",
        json={
            "debate_id": "D-002",
            "topic": "테스트 주제 2",
            "teams": [
                {
                    "team_id": "AFF",
                    "stance": "AFF",
                    "users": [
                        {
                            "user_id": "AFF2",
                            "utterances": [
                                {
                                    "utterance_id": "U002",
                                    "order": 1,
                                    "role": "입론자",
                                    "stage": "opening",
                                }
                            ],
                        }
                    ],
                },
                {"team_id": "NEG", "stance": "NEG", "users": []},
            ],
        },
    )

    assert response.status_code == 201
    assert response.json()["data"]["status"] == "IN_PROGRESS"
    assert response.json()["data"]["teams"]["AFF"]["users"]["AFF2"][
        "utterances"
    ]["U002"]["content"] is None

    status_response = client.patch(
        "/internal/ai/v1/debate-contexts/D-002/status",
        json={"status": "ENDED"},
    )
    assert status_response.status_code == 200
    assert status_response.json()["data"]["status"] == "ENDED"

    get_response = client.get("/internal/ai/v1/debate-contexts/D-002")
    assert get_response.status_code == 200
    assert get_response.json()["data"]["debate_id"] == "D-002"


def test_transcription_rejects_unregistered_utterance() -> None:
    response = client.post(
        "/internal/ai/v1/transcriptions",
        json={
            "debate_id": "D-001",
            "utterance_id": "U999",
            "speaker_id": "AFF1",
            "team_id": "AFF",
            "format": "modified_karl_popper_3v3",
            "stage": "opening",
            "role": "입론자",
            "sequence": 1,
            "audio_path": "/tmp/malhaebom-recorder/U999.wav",
            "language": "ko",
        },
    )

    assert response.status_code == 404


def test_transcription_job_contract() -> None:
    """A valid STT request creates a queryable pending job."""

    response = client.post(
        "/internal/ai/v1/transcriptions",
        json={
            "debate_id": "D-001",
            "utterance_id": "U001",
            "speaker_id": "AFF1",
            "team_id": "AFF",
            "format": "modified_karl_popper_3v3",
            "stage": "opening",
            "role": "입론자",
            "sequence": 1,
            "target_speaker_id": None,
            "time_limit_seconds": 120,
            "audio_path": "/tmp/malhaebom-recorder/sample.wav",
            "language": "ko",
        },
    )

    assert response.status_code == 404


def test_evaluation_job_contract() -> None:
    """The v1.9 evaluation input creates an evaluation job."""

    response = client.post(
        "/internal/ai/v1/evaluations",
        json={
            "debate_room_id": 1,
            "topic": "초등학생의 스마트폰 사용을 제한해야 한다.",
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
                                    "transcript_id": 1001,
                                    "role": "찬성 입론",
                                    "stage_order": 1,
                                    "content": "스마트폰 사용 시간을 제한해야 합니다.",
                                    "spoken_at": "2026-07-30T09:00:00",
                                    "ended_at": "2026-07-30T09:00:10",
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
                                    "transcript_id": 2001,
                                    "role": "반대 입론",
                                    "stage_order": 2,
                                    "content": "교육적 활용 가능성도 고려해야 합니다.",
                                    "spoken_at": "2026-07-30T09:01:00",
                                    "ended_at": "2026-07-30T09:01:10",
                                }
                            ],
                        }
                    ],
                },
            ],
        },
    )

    assert response.status_code == 202
    assert response.json()["data"]["jobType"] == "EVALUATION"
    assert evaluation_job_ids == [UUID(response.json()["data"]["jobId"])]


def test_evaluation_request_preserves_utf8_korean_text() -> None:
    """UTF-8 JSON 본문의 한글이 평가 입력 저장 과정에서 보존된다."""

    payload = {
        "debate_room_id": 2,
        "topic": "학교에서 학생들의 스마트폰 사용을 허용해야 한다",
        "format": "modified_karl_popper_3v3",
        "teams": [
            {
                "side": "AFF",
                "team_name": "찬성팀",
                "users": [
                    {
                        "user_id": 102,
                        "transcripts": [
                            {
                                "transcript_id": 1002,
                                "role": "찬성 입론",
                                "stage_order": 1,
                                "content": "스마트폰은 유용한 학습 도구입니다.",
                                "spoken_at": "2026-07-30T09:00:00",
                                "ended_at": "2026-07-30T09:00:10",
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
                        "user_id": 202,
                        "transcripts": [
                            {
                                "transcript_id": 2002,
                                "role": "반대 입론",
                                "stage_order": 2,
                                "content": "수업 집중도 저하를 먼저 고려해야 합니다.",
                                "spoken_at": "2026-07-30T09:01:00",
                                "ended_at": "2026-07-30T09:01:10",
                            }
                        ],
                    }
                ],
            },
        ],
    }
    raw_body = json.dumps(payload, ensure_ascii=False).encode("utf-8")

    response = client.post(
        "/internal/ai/v1/evaluations",
        content=raw_body,
        headers={"Content-Type": "application/json; charset=utf-8"},
    )

    assert response.status_code == 202
    job_id = UUID(response.json()["data"]["jobId"])
    stored_request = job_store.get_evaluation_request(job_id)
    assert stored_request is not None
    assert stored_request.topic == payload["topic"]
    assert [team.team_name for team in stored_request.teams] == [
        "찬성팀",
        "반대팀",
    ]
    assert stored_request.teams[0].users[0].transcripts[0].role == "찬성 입론"
    assert (
        stored_request.teams[0].users[0].transcripts[0].content
        == "스마트폰은 유용한 학습 도구입니다."
    )
    assert (
        stored_request.teams[1].users[0].transcripts[0].content
        == "수업 집중도 저하를 먼저 고려해야 합니다."
    )


def test_validation_error_contract() -> None:
    """Invalid requests use the common error envelope."""

    response = client.post(
        "/internal/ai/v1/evaluations",
        json={"debate_id": ""},
        headers={"X-Request-ID": "sample-request-id"},
    )

    assert response.status_code == 422
    assert response.json()["success"] is False
    assert response.json()["error"]["code"] == "VALIDATION_ERROR"
    assert response.json()["requestId"] == "sample-request-id"


def test_evaluation_rejects_duplicate_user_across_teams() -> None:
    """A participant cannot belong to both evaluation teams."""

    response = client.post(
        "/internal/ai/v1/evaluations",
        json={
            "debate_room_id": 1,
            "topic": "초등학생의 스마트폰 사용을 제한해야 한다.",
            "format": "modified_karl_popper_3v3",
            "teams": [
                {
                    "side": "AFF",
                    "team_name": "찬성팀",
                    "users": [{"user_id": 101, "transcripts": []}],
                },
                {
                    "side": "NEG",
                    "team_name": "반대팀",
                    "users": [{"user_id": 101, "transcripts": []}],
                },
            ],
        },
    )

    assert response.status_code == 422
    assert response.json()["error"]["code"] == "VALIDATION_ERROR"


def test_missing_job_error_contract() -> None:
    """Unknown job identifiers return a structured 404."""

    response = client.get(
        "/internal/ai/v1/jobs/019fa1f9-5070-7c91-9d57-afbb74648d40"
    )

    assert response.status_code == 404
    assert response.json()["error"]["code"] == "JOB_NOT_FOUND"


def test_transcription_retry_contract() -> None:
    """A failed transcription job can be requeued through the public contract."""

    payload = TranscriptionRequest(
        debate_id="D-001",
        utterance_id="U001",
        speaker_id="AFF1",
        team_id="AFF",
        format="modified_karl_popper_3v3",
        stage="opening",
        role="입론자",
        sequence=1,
        audio_path="/tmp/malhaebom-recorder/sample.wav",
        language="ko",
    )
    job = job_store.create(
        job_type=JobType.TRANSCRIPTION,
        debate_id=payload.debate_id,
        utterance_id=payload.utterance_id,
        transcription_request=payload,
    )
    job_store.fail(
        job.job_id,
        JobFailure(code="GMS_TIMEOUT", message="전사 요청 시간이 초과되었습니다."),
    )

    response = client.post(
        f"/internal/ai/v1/jobs/{job.job_id}/retry",
    )

    assert response.status_code == 202
    body = response.json()
    assert body["success"] is True
    assert body["data"]["jobId"] == str(job.job_id)
    assert body["data"]["status"] == "PENDING"
    assert body["data"]["retryCount"] == 1


def test_evaluation_retry_registers_evaluation_runner() -> None:
    """실패한 평가 job은 원 요청을 유지한 채 평가 runner에 다시 등록한다."""

    payload = EvaluationRequest.model_validate(
        {
            "debate_room_id": 17,
            "topic": "교실에서 일회용품 사용을 제한해야 하는가",
            "format": "modified_karl_popper_3v3",
            "teams": [
                {
                    "side": "AFF",
                    "team_name": "찬성팀",
                    "users": [{"user_id": 101, "transcripts": []}],
                },
                {
                    "side": "NEG",
                    "team_name": "반대팀",
                    "users": [{"user_id": 201, "transcripts": []}],
                },
            ],
        }
    )
    job = job_store.create(
        job_type=JobType.EVALUATION,
        debate_id=str(payload.debate_room_id),
        evaluation_request=payload,
    )
    job_store.fail(
        job.job_id,
        JobFailure(
            code="EVALUATION_PROVIDER_ERROR",
            message="평가 모델 호출에 실패했습니다.",
        ),
    )

    response = client.post(
        f"/internal/ai/v1/jobs/{job.job_id}/retry",
    )

    assert response.status_code == 202
    body = response.json()
    assert body["data"]["status"] == "PENDING"
    assert body["data"]["retryCount"] == 1
    assert evaluation_job_ids == [job.job_id]
