"""AI-001 sample contract verification."""

from fastapi.testclient import TestClient

from app.main import app

client = TestClient(app)


def test_health() -> None:
    """The service exposes a stable liveness response."""

    response = client.get("/health")

    assert response.status_code == 200
    assert response.json() == {
        "status": "ok",
        "service": "malhaebom-ai",
        "version": "0.1.0",
    }


def test_transcription_job_contract() -> None:
    """A valid STT request creates a queryable pending job."""

    response = client.post(
        "/internal/ai/v1/transcriptions",
        json={
            "roomId": 101,
            "transcriptId": 1001,
            "speakerId": 12,
            "team": "PRO",
            "stage": "OPENING",
            "sequence": 1,
            "audioUrl": "https://example.com/audio/sample.wav",
            "language": "ko",
        },
    )

    assert response.status_code == 202
    body = response.json()
    assert body["success"] is True
    assert body["data"]["jobType"] == "TRANSCRIPTION"
    assert body["data"]["status"] == "PENDING"
    assert body["data"]["roomId"] == 101
    assert body["data"]["transcriptId"] == 1001

    job_response = client.get(
        f"/internal/ai/v1/jobs/{body['data']['jobId']}",
    )
    assert job_response.status_code == 200
    assert job_response.json()["data"]["status"] == "PENDING"


def test_evaluation_job_contract() -> None:
    """A valid transcript collection creates an evaluation job."""

    response = client.post(
        "/internal/ai/v1/evaluations",
        json={
            "roomId": 101,
            "topic": "학교 내 휴대전화 사용을 허용해야 한다.",
            "transcripts": [
                {
                    "transcriptId": 1001,
                    "speakerId": 12,
                    "team": "PRO",
                    "stage": "OPENING",
                    "sequence": 1,
                    "originalText": "학생들이 휴대전화를 사용할 수 있어야 합니다.",
                    "refinedText": "학생들이 휴대전화를 사용할 수 있어야 합니다.",
                    "confidence": 0.92,
                }
            ],
        },
    )

    assert response.status_code == 202
    assert response.json()["data"]["jobType"] == "EVALUATION"


def test_validation_error_contract() -> None:
    """Invalid requests use the common error envelope."""

    response = client.post(
        "/internal/ai/v1/transcriptions",
        json={"roomId": 0},
        headers={"X-Request-ID": "sample-request-id"},
    )

    assert response.status_code == 422
    assert response.json()["success"] is False
    assert response.json()["error"]["code"] == "VALIDATION_ERROR"
    assert response.json()["requestId"] == "sample-request-id"


def test_missing_job_error_contract() -> None:
    """Unknown job identifiers return a structured 404."""

    response = client.get(
        "/internal/ai/v1/jobs/019fa1f9-5070-7c91-9d57-afbb74648d40"
    )

    assert response.status_code == 404
    assert response.json()["error"]["code"] == "JOB_NOT_FOUND"
