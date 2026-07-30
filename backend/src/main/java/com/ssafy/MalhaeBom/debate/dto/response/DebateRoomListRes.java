package com.ssafy.MalhaeBom.debate.dto.response;

import com.ssafy.MalhaeBom.debate.domain.DebateRoom;
import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;
import java.util.stream.Collectors;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import org.springframework.data.domain.Page;

@Getter
@Builder
@AllArgsConstructor
public class DebateRoomListRes {

    @Schema(description = "토론방 목록")
    private List<DebateRoomDetailRes> debateRooms;

    @Schema(description = "현재 페이지(0부터)")
    private int page;

    @Schema(description = "페이지 크기")
    private int size;

    @Schema(description = "전체 개수")
    private long totalElements;

    @Schema(description = "전체 페이지 수")
    private int totalPages;

    @Schema(description = "다음 페이지 존재 여부")
    private boolean hasNext;

    public static DebateRoomListRes of(Page<DebateRoom> page) {

        List<DebateRoomDetailRes> details =
            page.getContent().stream()
                .map(DebateRoomDetailRes::from)
                .collect(Collectors.toList());

        return DebateRoomListRes.builder()
            .debateRooms(details)
            .page(page.getNumber())
            .size(page.getSize())
            .totalElements(page.getTotalElements())
            .totalPages(page.getTotalPages())
            .hasNext(page.hasNext())
            .build();
    }
}
