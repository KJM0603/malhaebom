"""토론 컨텍스트 사전 생성과 STT 결과 갱신 테스트."""

import pytest
import time
from datetime import datetime, timezone

from app.errors import DebateContextError
from app.schemas.debate_context import (
    DebateContextCreateRequest,
    DebateStatus,
    TeamContextCreateRequest,
    UserContextCreateRequest,
    UtteranceContextCreateRequest,
)
from app.schemas.transcription import TranscriptionRequest, TranscriptionResponse
from app.schemas.recorder import ActivateRequest, TurnManifest
from app.stores.debate_context import (
    DebateContextStore,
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
        audio_path=f"/tmp/malhaebom-recorder/{utterance_id}.wav",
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


def recorder_activation(
    *,
    event_id: str = "activate-1",
    session_id: str = "session-1",
    first_recording_id: str = "session-1:101:1",
    topic: str = "학교 휴대폰 사용을 제한해야 한다",
) -> ActivateRequest:
    return ActivateRequest(
        eventId=event_id,
        sessionId=session_id,
        debateRoomId=10,
        topic=topic,
        format="minsa",
        armedStateVersion=1,
        turns=[
            TurnManifest(
                transcriptId=101,
                recordingId=first_recording_id,
                userId=1,
                participantIdentity="user-1",
                stageOrder=1,
                team="pro",
                role="찬성 입론",
            ),
            TurnManifest(
                transcriptId=102,
                recordingId="session-1:102:1",
                userId=2,
                participantIdentity="user-2",
                stageOrder=2,
                team="con",
                role="반대 입론",
            ),
        ],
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


def test_manual_transcription_cannot_mutate_recorder_managed_utterance() -> None:
    store = DebateContextStore()
    store.ensure_from_recorder_manifest(recorder_activation())
    payload = make_payload(
        debate_id="10",
        utterance_id="101",
        speaker_id="1",
        team_id="AFF",
        role="찬성 입론",
    )

    for operation in (
        lambda: store.validate_transcription_target(payload),
        lambda: store.mark_transcription_processing(payload),
        lambda: store.record_transcription(
            payload,
            TranscriptionResponse(text="덮어쓰기", language="ko", model="whisper-1"),
        ),
        lambda: store.mark_transcription_failed(payload),
        lambda: store.reset_transcription(payload),
    ):
        with pytest.raises(DebateContextError) as blocked:
            operation()
        assert blocked.value.code == "DEBATE_CONTEXT_RECORDER_MANAGED"

    utterance = store.require("10").teams["AFF"].users["1"].utterances["101"]
    assert utterance.transcription_status == TranscriptionStatus.PENDING
    assert utterance.content is None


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


def test_recorder_manifest_idempotently_prepopulates_store_projection() -> None:
    store = DebateContextStore()
    request = recorder_activation()

    first = store.ensure_from_recorder_manifest(request)
    replay = store.ensure_from_recorder_manifest(request)

    assert replay is first
    assert first.debate_id == "10"
    assert first.topic == "학교 휴대폰 사용을 제한해야 한다"
    assert first.format == "minsa"
    assert set(first.teams) == {"AFF", "NEG"}
    affirmative = first.teams["AFF"].users["1"].utterances["101"]
    negative = first.teams["NEG"].users["2"].utterances["102"]
    assert affirmative.transcript_id == 101
    assert affirmative.recording_id == "session-1:101:1"
    assert affirmative.order == 1
    assert affirmative.role == "찬성 입론"
    assert affirmative.transcription_status == TranscriptionStatus.PENDING
    assert negative.transcript_id == 102
    assert first.teams["AFF"].team_name == "찬성"
    assert first.teams["NEG"].team_name == "반대"


def test_recorder_manifest_retry_refreshes_only_pending_recording_ids() -> None:
    store = DebateContextStore()
    store.ensure_from_recorder_manifest(recorder_activation())

    retry = recorder_activation(
        event_id="activate-2", first_recording_id="session-2:101:1"
    )
    context = store.ensure_from_recorder_manifest(retry)

    utterance = context.teams["AFF"].users["1"].utterances["101"]
    assert utterance.recording_id == "session-2:101:1"

    store.mark_processing_by_transcript("10", "101", "session-2:101:1")
    store.record_completed_by_transcript(
        "10",
        "101",
        "session-2:101:1",
        text="전사 결과",
        language="ko",
        model="whisper-1",
    )
    with pytest.raises(DebateContextError) as conflict:
        store.ensure_from_recorder_manifest(
            recorder_activation(
                event_id="activate-3", first_recording_id="session-3:101:1"
            )
        )
    assert conflict.value.code == "DEBATE_CONTEXT_RECORDING_CONFLICT"
    assert utterance.content == "전사 결과"


def test_old_recorder_cancel_cannot_discard_new_pending_retry() -> None:
    store = DebateContextStore()
    store.ensure_from_recorder_manifest(recorder_activation())
    retry = recorder_activation(
        event_id="activate-2", session_id="session-2", first_recording_id="session-2:101:1"
    )
    store.ensure_from_recorder_manifest(retry)

    assert store.discard_pending_debate("10", "session-1") is False
    assert store.get("10") is not None
    assert store.discard_pending_debate("10", "session-2") is True


def test_pending_retry_replaces_projection_only_when_semantics_match() -> None:
    store = DebateContextStore()
    store.ensure_from_recorder_manifest(recorder_activation())
    retry = recorder_activation(
        event_id="activate-2", session_id="session-2", first_recording_id="session-2:101:1"
    )
    context = store.ensure_from_recorder_manifest(retry)
    assert context.teams["AFF"].users["1"].utterances["101"].recording_id == "session-2:101:1"

    changed = recorder_activation(
        event_id="activate-3",
        session_id="session-3",
        first_recording_id="session-3:101:1",
        topic="다른 주제",
    )
    with pytest.raises(DebateContextError) as conflict:
        store.ensure_from_recorder_manifest(changed)
    assert conflict.value.code == "DEBATE_CONTEXT_CONFLICT"


def test_recorder_manifest_rejects_semantic_conflict() -> None:
    store = DebateContextStore()
    store.ensure_from_recorder_manifest(recorder_activation())

    with pytest.raises(DebateContextError) as conflict:
        store.ensure_from_recorder_manifest(
            recorder_activation(event_id="activate-2", topic="다른 주제")
        )

    assert conflict.value.code == "DEBATE_CONTEXT_CONFLICT"


def test_late_terminal_result_is_saved_after_debate_ended() -> None:
    store = DebateContextStore()
    store.ensure_from_recorder_manifest(recorder_activation())
    started_at = datetime(2026, 1, 1, 0, 0, tzinfo=timezone.utc)
    ended_at = datetime(2026, 1, 1, 0, 1, tzinfo=timezone.utc)

    store.apply_turn_transition(
        "10",
        ended_transcript_ids=[],
        started_transcript_ids=["101"],
        effective_at=started_at,
        finished=False,
    )
    context = store.apply_turn_transition(
        "10",
        ended_transcript_ids=["101"],
        started_transcript_ids=[],
        effective_at=ended_at,
        finished=True,
    )
    store.mark_processing_by_transcript("10", "101", "session-1:101:1")
    store.record_completed_by_transcript(
        "10",
        "101",
        "session-1:101:1",
        text="토론 종료 후 도착한 전사",
        language="ko",
        model="whisper-1",
    )

    utterance = context.teams["AFF"].users["1"].utterances["101"]
    assert context.status == DebateStatus.ENDED
    assert utterance.start_time == started_at.timestamp()
    assert utterance.end_time == ended_at.timestamp()
    assert utterance.content == "토론 종료 후 도착한 전사"
    assert utterance.language == "ko"
    assert utterance.model == "whisper-1"
    assert utterance.transcription_status == TranscriptionStatus.COMPLETED


def test_start_failed_discards_pending_recorder_projection() -> None:
    store = DebateContextStore()
    store.ensure_from_recorder_manifest(recorder_activation())

    assert store.discard_pending_debate("10") is True
    assert store.get("10") is None


def test_worker_shutdown_marks_orphaned_recorder_projection_terminal() -> None:
    store = DebateContextStore()
    store.ensure_from_recorder_manifest(recorder_activation())

    assert store.abort_recorder_context(
        "10", "session-1", failure_code="WORKER_SHUTDOWN"
    ) is True
    context = store.require("10")
    assert context.status == DebateStatus.ENDED
    assert context.projection_degraded is True
    assert all(
        utterance.transcription_status == TranscriptionStatus.FAILED
        for team in context.teams.values()
        for user in team.users.values()
        for utterance in user.utterances.values()
    )


def test_idle_orphaned_recorder_context_is_closed_after_ttl() -> None:
    store = DebateContextStore(context_ttl_seconds=1)
    store.ensure_from_recorder_manifest(recorder_activation())
    store._last_activity["10"] = time.monotonic() - 2

    assert store.prune_orphaned_recorder_contexts(set()) == 1
    context = store.require("10")
    assert context.status == DebateStatus.ENDED
    assert context.projection_degraded is True


def test_ended_context_is_evicted_only_after_terminal_results_and_ttl() -> None:
    store = DebateContextStore(context_ttl_seconds=1)
    store.ensure_from_recorder_manifest(recorder_activation())
    store.record_failed_by_transcript("10", "101", "session-1:101:1", failure_code="TEST")
    store.record_failed_by_transcript("10", "102", "session-1:102:1", failure_code="TEST")
    store.transition_status("10", DebateStatus.ENDED)
    store._last_activity["10"] = time.monotonic() - 2

    assert store.get("10") is None
