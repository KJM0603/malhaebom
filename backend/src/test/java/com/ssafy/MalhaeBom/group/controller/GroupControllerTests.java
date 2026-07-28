package com.ssafy.MalhaeBom.group.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ssafy.MalhaeBom.auth.CurrentUserIdProvider;
import com.ssafy.MalhaeBom.group.dto.CreateGroupResponse;
import com.ssafy.MalhaeBom.group.dto.JoinGroupResponse;
import com.ssafy.MalhaeBom.group.service.GroupService;
import com.ssafy.MalhaeBom.onboarding.service.OnboardingService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

@WebMvcTest(GroupController.class)
@AutoConfigureMockMvc(addFilters = false)
class GroupControllerTests {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private GroupService groupService;

    @MockitoBean
    private CurrentUserIdProvider currentUserIdProvider;

    @MockitoBean
    private OnboardingService onboardingService;

    @org.junit.jupiter.api.BeforeEach
    void setUp() {
        when(currentUserIdProvider.currentUserId()).thenReturn(1L);
        when(onboardingService.isCompleted(1L)).thenReturn(true);
    }

    @Test
    void createsGroupWithApiResponse() throws Exception {
        when(groupService.create(any())).thenReturn(
                new CreateGroupResponse(1L, "우리 반", "AB12"));

        mockMvc.perform(post("/api/groups")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"groupName\":\"우리 반\",\"groupDescription\":\"설명\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.groupId").value(1))
                .andExpect(jsonPath("$.data.inviteCode").value("AB12"));
    }

    @Test
    void rejectsInvalidCreateRequest() throws Exception {
        mockMvc.perform(post("/api/groups")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"groupName\":\"\",\"groupDescription\":\"설명\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false));
    }

    @Test
    void joinsGroupWithApiResponse() throws Exception {
        when(groupService.join(any())).thenReturn(
                new JoinGroupResponse(1L, "우리 반"));

        mockMvc.perform(post("/api/groups/join")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"inviteCode\":\"ab12\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.memberCount").value(1));
    }
}
