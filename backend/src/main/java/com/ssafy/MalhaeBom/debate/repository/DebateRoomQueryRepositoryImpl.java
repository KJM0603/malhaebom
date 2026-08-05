package com.ssafy.MalhaeBom.debate.repository;

import com.querydsl.jpa.impl.JPAQueryFactory;
import com.ssafy.MalhaeBom.debate.domain.DebateRoom;
import com.ssafy.MalhaeBom.debate.domain.QDebateRoom;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;

@RequiredArgsConstructor
public class DebateRoomQueryRepositoryImpl implements DebateRoomQueryRepository {

    private final JPAQueryFactory queryFactory;

    @Override
    public Page<DebateRoom> searchByGroup(Long groupId, Pageable pageable) {

        QDebateRoom debateRoom = QDebateRoom.debateRoom;

        List<DebateRoom> content =
            queryFactory
                .selectFrom(debateRoom)
                .where(debateRoom.groupId.eq(groupId), debateRoom.deletedAt.isNull())
                .orderBy(debateRoom.createdAt.desc(), debateRoom.id.desc())
                .offset(pageable.getOffset())
                .limit(pageable.getPageSize())
                .fetch();

        Long total =
            queryFactory
                .select(debateRoom.count())
                .from(debateRoom)
                .where(debateRoom.groupId.eq(groupId), debateRoom.deletedAt.isNull())
                .fetchOne();

        return new PageImpl<>(content, pageable, total == null ? 0L : total);
    }
}
