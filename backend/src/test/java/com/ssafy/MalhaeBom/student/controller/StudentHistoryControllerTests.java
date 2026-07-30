package com.ssafy.MalhaeBom.student.controller;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ssafy.MalhaeBom.auth.CurrentUserIdProvider;
import com.ssafy.MalhaeBom.onboarding.service.OnboardingService;
import com.ssafy.MalhaeBom.student.dto.StudentProfileResponse;
import com.ssafy.MalhaeBom.student.service.StudentHistoryService;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(StudentHistoryController.class)
@AutoConfigureMockMvc(addFilters = false)
class StudentHistoryControllerTests {

  @Autowired private MockMvc mockMvc;
  @MockitoBean private StudentHistoryService studentHistoryService;
  @MockitoBean private CurrentUserIdProvider currentUserIdProvider;
  @MockitoBean private OnboardingService onboardingService;

  @BeforeEach
  void setUp() {
    when(currentUserIdProvider.currentUserId()).thenReturn(20L);
    when(onboardingService.isCompleted(20L)).thenReturn(true);
  }

  @Test
  void returnsStudentMyPageProfile() throws Exception {
    when(studentHistoryService.getMyProfile())
        .thenReturn(new StudentProfileResponse(20L, "김학생", 2, null, List.of()));

    mockMvc
        .perform(get("/api/users/me/student-profile"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.success").value(true))
        .andExpect(jsonPath("$.data.studentId").value(20))
        .andExpect(jsonPath("$.data.realName").value("김학생"));
  }

  @Test
  void returnsTeacherStudentProfile() throws Exception {
    when(studentHistoryService.getStudentProfile(1L, 20L))
        .thenReturn(new StudentProfileResponse(20L, "김학생", 2, null, List.of()));

    mockMvc
        .perform(get("/api/groups/1/students/20/profile"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.studentId").value(20));
  }
}
