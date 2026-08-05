package com.ssafy.MalhaeBom.support.controller;

import com.ssafy.MalhaeBom.support.dto.CreateHelpRequest;
import com.ssafy.MalhaeBom.support.dto.CreateHelpRequestResponse;
import com.ssafy.MalhaeBom.support.service.HelpRequestService;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/debate-rooms/{debateRoomId}/help-requests")
@SecurityRequirement(name = "bearerAuth")
@SecurityRequirement(name = "dummyUser")
public class HelpRequestController {

  private final HelpRequestService helpRequestService;

  @PostMapping
  public ResponseEntity<CreateHelpRequestResponse> create(
      @PathVariable Long debateRoomId, @Valid @RequestBody CreateHelpRequest request) {
    return ResponseEntity.status(HttpStatus.CREATED)
        .body(helpRequestService.create(debateRoomId, request));
  }
}
