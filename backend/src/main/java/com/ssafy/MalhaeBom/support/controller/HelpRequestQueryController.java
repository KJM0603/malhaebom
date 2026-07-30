package com.ssafy.MalhaeBom.support.controller;

import com.ssafy.MalhaeBom.common.response.PageResponse;
import com.ssafy.MalhaeBom.support.dto.HelpRequestLogResponse;
import com.ssafy.MalhaeBom.support.service.HelpRequestQueryService;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/groups/{groupId}/help-requests")
@SecurityRequirement(name = "bearerAuth")
@SecurityRequirement(name = "dummyUser")
public class HelpRequestQueryController {

  private final HelpRequestQueryService helpRequestQueryService;

  @GetMapping
  public ResponseEntity<PageResponse<HelpRequestLogResponse>> helpRequests(
      @PathVariable Long groupId,
      @RequestParam(defaultValue = "0") int page,
      @RequestParam(defaultValue = "10") int size) {
    return ResponseEntity.ok(helpRequestQueryService.getGroupHelpRequests(groupId, page, size));
  }
}
