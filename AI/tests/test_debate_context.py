"""토론 컨텍스트 사전 생성과 STT 결과 갱신 테스트."""

import pytest

from app.errors import DebateContextError
from app.schemas.debate_context import (
    DebateContextCreateRequest,
    DebateStatus,
    TeamContextCreateRequest,
    UserContextCreateRequest,
    UtteranceContextCreateRequest,
)
from app.schemas.transcription import TranscriptionRequest, TranscriptionResponse
from app.stores.debate_context import (
    TranscriptionStatus,
    debate_context_store,
)


def make_payload(
    *,
    debate_id: str = "D-001",
    utterance_id: str = "U001",
    speaker_id: str = "USER-1",
    team_id: str = "AFF",
    sequence: int = 1,
    role: str = "찬성 입론",
) -> TranscriptionRequest:
    return TranscriptionRequest(
        debate_id=debate_id,
        utterance_id=utterance_id,
        speaker_id=speaker_id,
        user_id=speaker_id,
        team_id=team_id,
        format="modified_karl_popper_3v3",
        stage="opening",
        role=role,
        sequence=sequence,
        audio_key=f"samples/{utterance_id}.wav",
        language="ko",
    )


def create_context() -> None:
    debate_context_store.create(
        DebateContextCreateRequest(
            debate_id="D-001",
            topic="학교 휴대폰 사용을 제한해야 한다",
            teams=[
                TeamContextCreateRequest(
                    team_id="AFF",
                    team_name="찬성팀",
                    stance="AFF",
                    users=[
                        UserContextCreateRequest(
                            user_id="USER-1",
                            utterances=[
                                UtteranceContextCreateRequest(
                                    utterance_id="U001",
                                    order=1,
                                    role="찬성 입론",
                                    stage="opening",
                                    criterion_ids=["P1"],
                                    startTime=0,
                                    endTime=120,
                                )
                            ],
                        )
                    ],
                ),
                TeamContextCreateRequest(
                    team_id="NEG",
                    team_name="반대팀",
                    stance="NEG",
                    users=[],
                ),
            ],
        )
    )


def test_create_prepopulates_metadata_and_empty_content() -> None:
    debate_context_store.clear()
    create_context()

    session = debate_context_store.get("D-001")
    assert session is not None
    assert session.status == DebateStatus.IN_PROGRESS
    assert session.topic == "학교 휴대폰 사용을 제한해야 한다"
    assert set(session.teams) == {"AFF", "NEG"}
    utterance = session.teams["AFF"].users["USER-1"].utterances["U001"]
    assert utterance.content is None
    assert utterance.transcription_status == TranscriptionStatus.PENDING
    assert utterance.order == 1
    assert utterance.role == "찬성 입론"
    assert utterance.start_time == 0
    assert utterance.end_time == 120
    assert utterance.criterion_ids == ["P1"]
    assert [criterion.criterion_id for criterion in session.teams["AFF"].team_reports.criteria] == [
        "T1",
        "T2",
        "T3",
        "T4",
    ]
    assert [
        criterion.criterion_id
        for criterion in session.teams["AFF"].users["USER-1"].individual_reports.criteria
    ] == ["P1", "P2", "P3", "P4"]


def test_record_transcription_updates_only_existing_content() -> None:
    debate_context_store.clear()
    create_context()

    debate_context_store.record_transcription(
        make_payload(),
        TranscriptionResponse(text="전사된 내용", language="ko", model="whisper-1"),
    )

    utterance = debate_context_store.require("D-001").teams["AFF"].users["USER-1"].utterances[
        "U001"
    ]
    assert utterance.content == "전사된 내용"
    assert utterance.transcription_status == TranscriptionStatus.COMPLETED
    assert utterance.order == 1
    assert utterance.role == "찬성 입론"
    assert utterance.start_time == 0
    assert utterance.end_time == 120
    assert utterance.criterion_ids == ["P1"]


def test_record_transcription_does_not_create_missing_target() -> None:
    debate_context_store.clear()
    create_context()

    with pytest.raises(DebateContextError) as error:
        debate_context_store.record_transcription(
            make_payload(utterance_id="MISSING"),
            TranscriptionResponse(text="전사", language="ko", model="whisper-1"),
        )

    assert error.value.code == "UTTERANCE_NOT_FOUND"
    assert "MISSING" not in debate_context_store.require("D-001").teams["AFF"].users[
        "USER-1"
    ].utterances


def test_transcription_target_requires_existing_context_and_in_progress_status() -> None:
    debate_context_store.clear()

    with pytest.raises(DebateContextError) as missing:
        debate_context_store.validate_transcription_target(make_payload())
    assert missing.value.code == "DEBATE_CONTEXT_NOT_FOUND"

    create_context()
    debate_context_store.transition_status("D-001", DebateStatus.ENDED)
    with pytest.raises(DebateContextError) as ended:
        debate_context_store.validate_transcription_target(make_payload())
    assert ended.value.code == "DEBATE_NOT_IN_PROGRESS"


def test_status_transition_rejects_reopening_ended_debate() -> None:
    debate_context_store.clear()
    debate_context_store.create(
        DebateContextCreateRequest(
            debate_id="D-002",
            topic="주제",
            teams=[
                TeamContextCreateRequest(team_id="AFF", stance="AFF"),
                TeamContextCreateRequest(team_id="NEG", stance="NEG"),
            ],
        )
    )

    session = debate_context_store.transition_status("D-002", DebateStatus.ENDED)
    assert session.status == DebateStatus.ENDED

    with pytest.raises(DebateContextError) as error:
        debate_context_store.transition_status("D-002", DebateStatus.IN_PROGRESS)
    assert error.value.code == "INVALID_DEBATE_STATUS_TRANSITION"
