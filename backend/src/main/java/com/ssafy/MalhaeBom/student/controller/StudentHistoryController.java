package com.ssafy.MalhaeBom.student.controller;

import com.ssafy.MalhaeBom.student.dto.StudentDebateDetailResponse;
import com.ssafy.MalhaeBom.student.dto.StudentProfileResponse;
import com.ssafy.MalhaeBom.student.service.StudentHistoryService;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api")
@SecurityRequirement(name = "bearerAuth")
@SecurityRequirement(name = "dummyUser")
public class StudentHistoryController {

  private final StudentHistoryService studentHistoryService;

  @GetMapping("/users/me/student-profile")
  public ResponseEntity<StudentProfileResponse> myProfile() {
    return ResponseEntity.ok(studentHistoryService.getMyProfile());
  }

  @GetMapping("/users/me/debates/{debateRoomId}")
  public ResponseEntity<StudentDebateDetailResponse> myDebate(@PathVariable Long debateRoomId) {
    return ResponseEntity.ok(studentHistoryService.getMyDebate(debateRoomId));
  }

  @GetMapping("/groups/{groupId}/students/{studentId}/profile")
  public ResponseEntity<StudentProfileResponse> studentProfile(
      @PathVariable Long groupId, @PathVariable Long studentId) {
    return ResponseEntity.ok(studentHistoryService.getStudentProfile(groupId, studentId));
  }

  @GetMapping("/groups/{groupId}/students/{studentId}/debates/{debateRoomId}")
  public ResponseEntity<StudentDebateDetailResponse> studentDebate(
      @PathVariable Long groupId,
      @PathVariable Long studentId,
      @PathVariable Long debateRoomId) {
    return ResponseEntity.ok(
        studentHistoryService.getStudentDebate(groupId, studentId, debateRoomId));
  }
}
