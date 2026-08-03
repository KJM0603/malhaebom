package com.ssafy.MalhaeBom.support.controller;

import com.ssafy.MalhaeBom.support.dto.HelpRequestEnterResponse;
import com.ssafy.MalhaeBom.support.service.HelpRequestEnterService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/help-requests")
@SecurityRequirement(name = "bearerAuth")
@SecurityRequirement(name = "dummyUser")
public class HelpRequestEnterController {

  private final HelpRequestEnterService helpRequestEnterService;

  @Operation(
      summary = "호출 바로 입장",
      description =
          "교사가 호출 알림을 눌렀을 때 호출이 발생한 토론방으로 연결한다. 방 상태와 입장 가능 여부를 판정하고, "
              + "입장 가능하면 관전자 LiveKit 접속 정보를 함께 내려준다. 해당 호출 알림은 읽음 처리된다.")
  @PostMapping("/{requestId}/enter")
  public ResponseEntity<HelpRequestEnterResponse> enter(@PathVariable Long requestId) {
    return ResponseEntity.ok(helpRequestEnterService.enter(requestId));
  }
}
