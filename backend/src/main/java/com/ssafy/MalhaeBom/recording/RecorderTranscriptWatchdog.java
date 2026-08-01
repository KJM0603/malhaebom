package com.ssafy.MalhaeBom.recording;

import com.ssafy.MalhaeBom.debate.domain.DebateTranscript;
import com.ssafy.MalhaeBom.debate.domain.DebateTranscriptStatus;
import com.ssafy.MalhaeBom.debate.repository.DebateTranscriptRepository;
import java.time.LocalDateTime;
import java.util.EnumSet;
import lombok.RequiredArgsConstructor;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
@RequiredArgsConstructor
public class RecorderTranscriptWatchdog {
  private final DebateTranscriptRepository repository;

  @Scheduled(fixedDelayString = "${RECORDER_WATCHDOG_DELAY_MS:5000}")
  @Transactional
  public void failExpired() {
    for (DebateTranscript transcript : repository.findAllByStatusInAndRecordingDeadlineBefore(
        EnumSet.of(DebateTranscriptStatus.PENDING, DebateTranscriptStatus.RECORDING,
            DebateTranscriptStatus.TRANSCRIBING), LocalDateTime.now())) {
      transcript.markFailed("RECORDER_RESULT_TIMEOUT");
    }
  }
}
