package com.ssafy.MalhaeBom.debate.service;

import com.ssafy.MalhaeBom.debate.domain.DebateRoom;
import com.ssafy.MalhaeBom.debate.repository.DebateRoomRepository;
import com.ssafy.MalhaeBom.group.domain.GroupMemberId;
import com.ssafy.MalhaeBom.group.repository.GroupMemberRepository;
import com.ssafy.MalhaeBom.group.repository.LearningGroupRepository;
import com.ssafy.MalhaeBom.user.domain.User;
import com.ssafy.MalhaeBom.user.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/** 토론방 실시간 채널을 구독하거나 메시지를 보낼 수 있는 사용자인지 확인한다. */
@Service
@RequiredArgsConstructor
public class DebateRoomAccessService {

  private final DebateRoomRepository roomRepository;
  private final GroupMemberRepository groupMemberRepository;
  private final LearningGroupRepository learningGroupRepository;
  private final UserRepository userRepository;

  public boolean canAccess(Long debateRoomId, Long userId) {
    User user = userRepository.findById(userId).orElse(null);
    if (user == null || user.isWithdrawn()) {
      return false;
    }
    DebateRoom room = roomRepository.findById(debateRoomId).orElse(null);
    if (room == null || room.getDeletedAt() != null) {
      return false;
    }
    return learningGroupRepository.existsByGroupIdAndOwnerUserId(room.getGroupId(), userId)
        || groupMemberRepository.existsById(new GroupMemberId(userId, room.getGroupId()));
  }
}
