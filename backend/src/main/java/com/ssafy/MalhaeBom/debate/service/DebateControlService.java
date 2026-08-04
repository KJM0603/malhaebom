package com.ssafy.MalhaeBom.debate.service;

import com.ssafy.MalhaeBom.auth.CurrentUserIdProvider;
import com.ssafy.MalhaeBom.common.exception.BusinessException;
import com.ssafy.MalhaeBom.common.exception.ErrorCode;
import com.ssafy.MalhaeBom.debate.domain.DebateRoom;
import com.ssafy.MalhaeBom.debate.domain.DebateRoomSession;
import com.ssafy.MalhaeBom.debate.dto.request.MediaControlReq;
import com.ssafy.MalhaeBom.debate.dto.response.DebateRoomStateEventType;
import com.ssafy.MalhaeBom.debate.dto.response.WaitingRoomStateRes;
import com.ssafy.MalhaeBom.debate.repository.DebateRoomRepository;
import com.ssafy.MalhaeBom.debate.repository.DebateRoomSessionRepository;
import com.ssafy.MalhaeBom.group.repository.LearningGroupRepository;
import com.ssafy.MalhaeBom.livekit.LiveKitControlService;
import com.ssafy.MalhaeBom.recording.RecorderTransitionDispatcher;
import com.ssafy.MalhaeBom.recording.RecorderDeadlineService;
import com.ssafy.MalhaeBom.user.domain.User;
import com.ssafy.MalhaeBom.user.domain.UserRole;
import com.ssafy.MalhaeBom.user.repository.UserRepository;
import java.time.Instant;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/** Teacher-only controls that affect the debate clock, recorder, or one participant's media. */
@Service
@RequiredArgsConstructor
public class DebateControlService {

  private final CurrentUserIdProvider currentUserIdProvider;
  private final UserRepository userRepository;
  private final DebateRoomRepository roomRepository;
  private final DebateRoomSessionRepository sessionRepository;
  private final DebateStageDeadlineSynchronizer stageDeadlineSynchronizer;
  private final LearningGroupRepository learningGroupRepository;
  private final DebateRoomLockRegistry roomLockRegistry;
  private final DebateRoomStatePublisher statePublisher;
  private final RecorderTransitionDispatcher recorderDispatcher;
  private final RecorderDeadlineService recorderDeadlineService;
  private final LiveKitControlService liveKitControlService;
  private final DebateControlExecutor controlExecutor;

  public WaitingRoomStateRes pause(Long debateRoomId) {
    return changePause(debateRoomId, true);
  }

  public WaitingRoomStateRes resume(Long debateRoomId) {
    return changePause(debateRoomId, false);
  }

  public WaitingRoomStateRes setParticipantMedia(
      Long debateRoomId, Long targetUserId, MediaControlReq request) {
    User controller = getCurrentUser();
    return roomLockRegistry.withLock(
        debateRoomId,
        () -> {
          requireTeacherController(debateRoomId, controller);
          DebateRoomSession session = findSession(debateRoomId);
          requireActiveDebate(session);
          requirePaused(session);
          requireParticipant(session, targetUserId);

          boolean audio = "audio".equals(request.mediaType());
          session.setMediaOverride(targetUserId, audio, request.enabled());
          if (!liveKitControlService.applyParticipantTrackPolicy(session, targetUserId, audio)) {
            throw new BusinessException(ErrorCode.DEBATE_MEDIA_CONTROL_FAILED);
          }

          session.advanceStateVersion();
          sessionRepository.save(session);
          WaitingRoomStateRes state = WaitingRoomStateRes.of(session);
          statePublisher.publish(DebateRoomStateEventType.WAITING_ROOM_UPDATED, state);
          return state;
        });
  }

  private WaitingRoomStateRes changePause(Long debateRoomId, boolean pause) {
    User controller = getCurrentUser();
    return roomLockRegistry.withLock(
        debateRoomId,
        () -> {
          requireTeacherController(debateRoomId, controller);
          DebateRoomSession session = findSession(debateRoomId);
          if (pause == session.isPaused()) {
            return WaitingRoomStateRes.of(session);
          }

          DebateRoomSession previous = session.copy();
          Instant now = Instant.now();
          Long pausedAtEpochMillis = pause ? null : session.getPausedAtEpochMillis();
          if (pause) {
            session.pause(now.toEpochMilli());
          } else {
            session.resume(now.toEpochMilli());
            session.clearAudioOverrides();
          }

          long nextStateVersion = session.getStateVersion() + 1;
          boolean recorderUpdated = pause
              ? recorderDispatcher.pause(
                  debateRoomId, session.getRecorderSessionId(), nextStateVersion, now)
              : recorderDispatcher.resume(
                  debateRoomId, session.getRecorderSessionId(), nextStateVersion, now);
          if (!recorderUpdated) {
            throw new BusinessException(ErrorCode.DEBATE_MEDIA_CONTROL_FAILED);
          }

          if (!pause && pausedAtEpochMillis != null) {
            long pauseDurationMillis = Math.max(0L,
                now.toEpochMilli() - pausedAtEpochMillis);
            recorderDeadlineService.extendNonTerminalDeadlines(
                debateRoomId, pauseDurationMillis);
          }

          if (!controlExecutor.apply(session, previous)) {
            controlExecutor.compensate(previous, session);
            throw new BusinessException(ErrorCode.DEBATE_MEDIA_CONTROL_FAILED);
          }

          session.advanceStateVersion();
          sessionRepository.save(session);
          stageDeadlineSynchronizer.synchronize(session);
          WaitingRoomStateRes state = WaitingRoomStateRes.of(session);
          statePublisher.publish(
              pause ? DebateRoomStateEventType.DEBATE_PAUSED : DebateRoomStateEventType.DEBATE_RESUMED,
              state);
          return state;
        });
  }

  private void requireTeacherController(Long debateRoomId, User user) {
    if (user.getRole() != UserRole.ROLE_TEACHER) {
      throw new BusinessException(ErrorCode.FORBIDDEN);
    }
    DebateRoom room = roomRepository.findById(debateRoomId)
        .orElseThrow(() -> new BusinessException(ErrorCode.DEBATE_ROOM_NOT_FOUND));
    if (!learningGroupRepository.existsByGroupIdAndOwnerUserId(room.getGroupId(), user.getId())) {
      throw new BusinessException(ErrorCode.FORBIDDEN);
    }
  }

  private void requireActiveDebate(DebateRoomSession session) {
    if (!DebateRoomSession.STATUS_PREPARING.equals(session.getStatus())
        && !DebateRoomSession.STATUS_IN_PROGRESS.equals(session.getStatus())) {
      throw new BusinessException(ErrorCode.DEBATE_NOT_IN_PROGRESS);
    }
  }

  private void requirePaused(DebateRoomSession session) {
    if (!session.isPaused()) {
      throw new BusinessException(ErrorCode.DEBATE_MEDIA_CONTROL_REQUIRES_PAUSE);
    }
  }

  private void requireParticipant(DebateRoomSession session, Long userId) {
    boolean participant = session.getMembers().stream()
        .anyMatch(member -> userId.equals(member.getUserId())
            && DebateRoomSession.ROLE_PARTICIPANT.equals(member.getRole()));
    if (!participant) {
      throw new BusinessException(ErrorCode.DEBATE_NOT_PARTICIPANT);
    }
  }

  private DebateRoomSession findSession(Long debateRoomId) {
    return sessionRepository.findById(debateRoomId)
        .orElseThrow(() -> new BusinessException(ErrorCode.DEBATE_ROOM_SESSION_NOT_FOUND));
  }

  private User getCurrentUser() {
    return userRepository.findById(currentUserIdProvider.currentUserId())
        .filter(user -> !user.isWithdrawn())
        .orElseThrow(() -> new BusinessException(ErrorCode.UNAUTHORIZED));
  }
}
