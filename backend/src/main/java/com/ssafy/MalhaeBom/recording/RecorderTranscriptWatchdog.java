package com.ssafy.MalhaeBom.recording;

import com.ssafy.MalhaeBom.debate.domain.DebateTranscript;
import com.ssafy.MalhaeBom.debate.domain.DebateTranscriptStatus;
import com.ssafy.MalhaeBom.debate.domain.DebateRoomSession;
import com.ssafy.MalhaeBom.debate.repository.DebateTranscriptRepository;
import com.ssafy.MalhaeBom.debate.repository.DebateRoomSessionRepository;
import com.ssafy.MalhaeBom.debate.service.DebateRoomLockRegistry;
import java.time.LocalDateTime;
import java.util.EnumSet;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
@RequiredArgsConstructor
public class RecorderTranscriptWatchdog {
  private static final Set<DebateTranscriptStatus> EXPIRABLE_STATUSES =
      EnumSet.of(DebateTranscriptStatus.PENDING, DebateTranscriptStatus.RECORDING,
          DebateTranscriptStatus.TRANSCRIBING);

  private final DebateTranscriptRepository repository;
  private final DebateRoomSessionRepository sessionRepository;
  private final DebateRoomLockRegistry roomLockRegistry;

  @Scheduled(fixedDelayString = "${RECORDER_WATCHDOG_DELAY_MS:5000}")
  @Transactional
  public void failExpired() {
    LocalDateTime now = LocalDateTime.now();
    for (DebateTranscript candidate : repository
        .findAllByStatusInAndRecordingDeadlineBefore(EXPIRABLE_STATUSES, now)) {
      Long debateRoomId = candidate.getDebateRoomRole().getDebateRoomId();
      roomLockRegistry.withLock(debateRoomId, () -> failIfStillExpired(
          candidate.getId(), debateRoomId, now));
    }
  }

  private void failIfStillExpired(Long transcriptId, Long debateRoomId, LocalDateTime now) {
    DebateRoomSession session = sessionRepository.findById(debateRoomId).orElse(null);
    if (session != null && session.isPaused()) {
      return;
    }

    repository.findByIdForUpdate(transcriptId).ifPresent(transcript -> {
      if (EXPIRABLE_STATUSES.contains(transcript.getStatus())
          && transcript.getRecordingDeadline() != null
          && transcript.getRecordingDeadline().isBefore(now)) {
        transcript.markFailed("RECORDER_RESULT_TIMEOUT");
      }
    });
  }
}
