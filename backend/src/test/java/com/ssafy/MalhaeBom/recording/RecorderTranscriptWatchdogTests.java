package com.ssafy.MalhaeBom.recording;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.ssafy.MalhaeBom.debate.domain.DebateRoomRole;
import com.ssafy.MalhaeBom.debate.domain.DebateRoomSession;
import com.ssafy.MalhaeBom.debate.domain.DebateTranscript;
import com.ssafy.MalhaeBom.debate.domain.DebateTranscriptStatus;
import com.ssafy.MalhaeBom.debate.repository.DebateRoomSessionRepository;
import com.ssafy.MalhaeBom.debate.repository.DebateTranscriptRepository;
import com.ssafy.MalhaeBom.debate.service.DebateRoomLockRegistry;
import java.time.LocalDateTime;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class RecorderTranscriptWatchdogTests {

  private final DebateTranscriptRepository repository = mock(DebateTranscriptRepository.class);
  private final DebateRoomSessionRepository sessionRepository = mock(
      DebateRoomSessionRepository.class);
  private final RecorderTranscriptWatchdog watchdog = new RecorderTranscriptWatchdog(
      repository, sessionRepository, new DebateRoomLockRegistry());

  @Test
  void doesNotFailExpiredTranscriptWhileRoomIsPaused() {
    DebateTranscript candidate = candidate(10L);
    DebateRoomSession session = activeSession();
    session.pause(System.currentTimeMillis());
    when(repository.findAllByStatusInAndRecordingDeadlineBefore(
        org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any()))
        .thenReturn(List.of(candidate));
    when(sessionRepository.findById(10L)).thenReturn(Optional.of(session));

    watchdog.failExpired();

    verify(repository, never()).findByIdForUpdate(7L);
  }

  @Test
  void locksAndFailsStillExpiredTranscriptAfterCheckingRoomPauseState() {
    DebateTranscript candidate = candidate(10L);
    DebateTranscript locked = DebateTranscript.create(
        1L, LocalDateTime.now().minusMinutes(2), LocalDateTime.now().minusMinutes(1));
    locked.assignRecording("recording-locked", LocalDateTime.now().minusMinutes(1));
    when(repository.findAllByStatusInAndRecordingDeadlineBefore(
        org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any()))
        .thenReturn(List.of(candidate));
    when(sessionRepository.findById(10L)).thenReturn(Optional.of(activeSession()));
    when(repository.findByIdForUpdate(7L)).thenReturn(Optional.of(locked));

    watchdog.failExpired();

    assertThat(locked.getStatus()).isEqualTo(DebateTranscriptStatus.FAILED);
    assertThat(locked.getFailureCode()).isEqualTo("RECORDER_RESULT_TIMEOUT");
    verify(repository).findByIdForUpdate(7L);
  }

  private DebateTranscript candidate(Long debateRoomId) {
    DebateTranscript candidate = mock(DebateTranscript.class);
    DebateRoomRole roomRole = mock(DebateRoomRole.class);
    when(candidate.getId()).thenReturn(7L);
    when(candidate.getDebateRoomRole()).thenReturn(roomRole);
    when(roomRole.getDebateRoomId()).thenReturn(debateRoomId);
    return candidate;
  }

  private DebateRoomSession activeSession() {
    DebateRoomSession session = DebateRoomSession.builder()
        .debateRoomId(10L)
        .status(DebateRoomSession.STATUS_IN_PROGRESS)
        .steps(List.of(
            DebateRoomSession.Step.builder().order(1).side("pro").label("speaker").seconds(60L)
                .build()))
        .build();
    session.beginSpeech(60, 0L);
    return session;
  }
}
