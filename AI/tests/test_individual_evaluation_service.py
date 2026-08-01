"""Mock-client tests for individual evaluation ownership and coverage."""

import asyncio
from datetime import datetime, timedelta
import json

import pytest

from app.errors import EvaluationRetryExhaustedError
from app.schemas.evaluation import EvaluationRequest
from app.services.individual_evaluation import IndividualEvaluationService
from app.services.structured_llm import StructuredLlmExecutor


class MockIndividualEvaluationClient:
    def __init__(self, responses: list[str]) -> None:
        self.responses = list(responses)
        self.calls: list[tuple[str, str]] = []

    async def generate_individual_evaluation(
        self, *, system_prompt: str, user_prompt: str
    ) -> str:
        self.calls.append((system_prompt, user_prompt))
        return self.responses.pop(0)


def _service(
    client: MockIndividualEvaluationClient, *, max_attempts: int = 1
) -> IndividualEvaluationService:
    executor = StructuredLlmExecutor(
        attempt_timeout_seconds=1,
        total_timeout_seconds=5,
        max_attempts=max_attempts,
        retry_base_delay_seconds=0,
    )
    return IndividualEvaluationService(client, executor)


def _request(*, empty_user_id: int | None = None) -> EvaluationRequest:
    start = datetime(2026, 7, 30, 10, 0, 0)

    def transcripts(user_id: int, transcript_id: int, content: str) -> list[dict]:
        if user_id == empty_user_id:
            return []
        return [{
            "transcript_id": transcript_id,
            "role": "opening",
            "stage_order": transcript_id,
            "content": content,
            "spoken_at": start + timedelta(minutes=transcript_id),
            "ended_at": start + timedelta(minutes=transcript_id + 1),
        }]

    return EvaluationRequest.model_validate({
        "debate_room_id": 17,
        "topic": "Should single-use products be restricted?",
        "format": "modified_karl_popper_3v3",
        "teams": [
            {"side": "AFF", "team_name": "Affirmative", "users": [
                {"user_id": 101, "transcripts": transcripts(
                    101, 11, "Restrictions reduce social costs."
                )},
                {"user_id": 102, "transcripts": transcripts(
                    102, 12, "Waste generation can be reduced."
                )},
            ]},
            {"side": "NEG", "team_name": "Negative", "users": [
                {"user_id": 201, "transcripts": transcripts(
                    201, 21, "Education should precede penalties."
                )},
            ]},
        ],
    })


OWNED = {
    101: (11, "Restrictions reduce social costs."),
    102: (12, "Waste generation can be reduced."),
    201: (21, "Education should precede penalties."),
}


def _report(user_id: int, transcript_id: int, quote: str) -> dict:
    feedback = {
        "transcript_id": transcript_id,
        "quoted_text": quote,
        "observation": "A representative behavior is present.",
        "improvement": "Explain the connection in one more sentence.",
        "suggested_phrase": None,
    }
    return {
        "user_id": user_id,
        "priority_improvement": "Connect the claim and evidence more clearly.",
        "criteria": [{
            "criterion_code": f"P{number}",
            "rating": "partial",
            "observation": "The core behavior was partly demonstrated.",
            "improvement": "Make the connection more specific.",
            "transcript_feedbacks": [feedback],
        } for number in range(1, 5)],
        "utterance_feedbacks": [{
            "transcript_id": transcript_id,
            "feedbacks": [{
                "criterion_code": "P1",
                "quoted_text": quote,
                "observation": "The claim is identifiable.",
                "improvement": "Add a link to the evidence.",
                "suggested_phrase": "This matters because...",
            }],
        }],
    }


def test_service_evaluates_each_user_independently() -> None:
    client = MockIndividualEvaluationClient([
        json.dumps(_report(user_id, *OWNED[user_id]))
        for user_id in (101, 102, 201)
    ])
    result = asyncio.run(_service(client).evaluate_all(_request()))
    assert [report.user_id for report in result.individual_reports] == [101, 102, 201]
    assert len(client.calls) == 3


@pytest.mark.parametrize("foreign_id", [12, 21])
def test_service_rejects_representative_feedback_owned_by_other_user(
    foreign_id: int,
) -> None:
    quote = next(value[1] for value in OWNED.values() if value[0] == foreign_id)
    client = MockIndividualEvaluationClient([
        json.dumps(_report(101, foreign_id, quote))
    ])
    with pytest.raises(EvaluationRetryExhaustedError):
        asyncio.run(_service(client).evaluate_user(_request(), 101))


def test_service_rejects_user_id_mismatch() -> None:
    client = MockIndividualEvaluationClient([json.dumps(_report(102, *OWNED[102]))])
    with pytest.raises(EvaluationRetryExhaustedError):
        asyncio.run(_service(client).evaluate_user(_request(), 101))


def test_service_rejects_quote_not_found_in_transcript() -> None:
    client = MockIndividualEvaluationClient([
        json.dumps(_report(101, 11, "A quote absent from the transcript."))
    ])
    with pytest.raises(EvaluationRetryExhaustedError):
        asyncio.run(_service(client).evaluate_user(_request(), 101))


def test_service_skips_client_for_user_without_transcript() -> None:
    client = MockIndividualEvaluationClient([])
    result = asyncio.run(
        _service(client).evaluate_user(_request(empty_user_id=101), 101)
    )
    assert client.calls == []
    assert all(item.rating == "not_assessable" for item in result.criteria)
    assert result.utterance_feedbacks == []


def test_service_rejects_invalid_json() -> None:
    with pytest.raises(EvaluationRetryExhaustedError):
        asyncio.run(
            _service(MockIndividualEvaluationClient(["not-json"]))
            .evaluate_user(_request(), 101)
        )


def test_service_rejects_missing_utterance_feedback() -> None:
    payload = _report(101, *OWNED[101])
    payload["utterance_feedbacks"] = []
    client = MockIndividualEvaluationClient([json.dumps(payload)])
    with pytest.raises(EvaluationRetryExhaustedError):
        asyncio.run(_service(client).evaluate_user(_request(), 101))


def test_service_rejects_foreign_utterance_feedback() -> None:
    payload = _report(101, *OWNED[101])
    payload["utterance_feedbacks"][0]["transcript_id"] = 21
    client = MockIndividualEvaluationClient([json.dumps(payload)])
    with pytest.raises(EvaluationRetryExhaustedError):
        asyncio.run(_service(client).evaluate_user(_request(), 101))


def test_service_rejects_utterance_quote_not_found() -> None:
    payload = _report(101, *OWNED[101])
    payload["utterance_feedbacks"][0]["feedbacks"][0]["quoted_text"] = "absent"
    client = MockIndividualEvaluationClient([json.dumps(payload)])
    with pytest.raises(EvaluationRetryExhaustedError):
        asyncio.run(_service(client).evaluate_user(_request(), 101))


def test_service_retries_foreign_feedback_then_succeeds() -> None:
    client = MockIndividualEvaluationClient([
        json.dumps(_report(101, *OWNED[102])),
        json.dumps(_report(101, *OWNED[101])),
    ])
    result = asyncio.run(
        _service(client, max_attempts=2).evaluate_user(_request(), 101)
    )
    assert result.user_id == 101
    assert len(client.calls) == 2
