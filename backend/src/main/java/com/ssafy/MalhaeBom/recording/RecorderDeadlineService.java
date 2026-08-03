package com.ssafy.MalhaeBom.recording;

import com.ssafy.MalhaeBom.debate.domain.DebateTranscript;
import com.ssafy.MalhaeBom.debate.repository.DebateTranscriptRepository;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Keeps recorder result deadlines aligned with time excluded by a debate pause. */
@Service
@RequiredArgsConstructor
public class RecorderDeadlineService {

  private final DebateTranscriptRepository transcriptRepository;

  @Transactional
  public void extendNonTerminalDeadlines(Long debateRoomId, long pauseDurationMillis) {
    if (pauseDurationMillis <= 0) {
      return;
    }

    List<DebateTranscript> transcripts =
        transcriptRepository.findAllByDebateRoomId(debateRoomId);
    transcripts.forEach(transcript -> transcript.extendRecordingDeadlineBy(pauseDurationMillis));
    transcriptRepository.saveAll(transcripts);
  }
}
