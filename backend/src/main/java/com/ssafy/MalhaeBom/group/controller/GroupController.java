package com.ssafy.MalhaeBom.group.controller;

import com.ssafy.MalhaeBom.group.dto.CreateGroupRequest;
import com.ssafy.MalhaeBom.group.dto.CreateGroupResponse;
import com.ssafy.MalhaeBom.group.dto.JoinGroupRequest;
import com.ssafy.MalhaeBom.group.dto.JoinGroupResponse;
import com.ssafy.MalhaeBom.group.dto.GroupStudentResponse;
import com.ssafy.MalhaeBom.group.dto.GroupSummaryResponse;
import com.ssafy.MalhaeBom.group.service.GroupService;
import com.ssafy.MalhaeBom.common.response.PageResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import java.util.List;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/groups")
@SecurityRequirement(name = "bearerAuth")
@SecurityRequirement(name = "dummyUser")
public class GroupController {

  private final GroupService groupService;

  @PostMapping
  public ResponseEntity<CreateGroupResponse> create(
      @Valid @RequestBody CreateGroupRequest request) {
    return ResponseEntity.status(HttpStatus.CREATED).body(groupService.create(request));
  }

  @PostMapping("/join")
  public ResponseEntity<JoinGroupResponse> join(@Valid @RequestBody JoinGroupRequest request) {
    return ResponseEntity.ok(groupService.join(request));
  }

  @GetMapping("/managed")
  public ResponseEntity<List<GroupSummaryResponse>> managedGroups() {
    return ResponseEntity.ok(groupService.getManagedGroups());
  }

  @GetMapping("/participating")
  public ResponseEntity<List<GroupSummaryResponse>> participatingGroups() {
    return ResponseEntity.ok(groupService.getParticipatingGroups());
  }

  @GetMapping("/{groupId}/students")
  public ResponseEntity<PageResponse<GroupStudentResponse>> students(
      @PathVariable Long groupId,
      @RequestParam(required = false, defaultValue = "") String keyword,
      @RequestParam(defaultValue = "0") int page,
      @RequestParam(defaultValue = "10") int size) {
    return ResponseEntity.ok(groupService.getStudents(groupId, keyword, page, size));
  }

  @GetMapping("/{groupId}/students/{studentId}")
  public ResponseEntity<GroupStudentResponse> student(
      @PathVariable Long groupId, @PathVariable Long studentId) {
    return ResponseEntity.ok(groupService.getStudent(groupId, studentId));
  }
}
