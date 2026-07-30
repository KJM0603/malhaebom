package com.ssafy.MalhaeBom.debate.repository;

import com.ssafy.MalhaeBom.debate.domain.DebateRoom;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

/** 토론방 목록 조회용 QueryDSL 커스텀 리포지토리. */
public interface DebateRoomQueryRepository {

    Page<DebateRoom> searchByGroup(Long groupId, Pageable pageable);
}
