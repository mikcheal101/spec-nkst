package com.mikkytrionze.churchmanagement.church.api;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.mikkytrionze.churchmanagement.TestCacheConfig;
import com.mikkytrionze.churchmanagement.church.api.request.ChurchRequest;
import com.mikkytrionze.churchmanagement.church.api.response.ChurchResponse;
import com.mikkytrionze.churchmanagement.church.domain.service.ChurchService;
import com.mikkytrionze.churchmanagement.churchAdmin.api.request.SubChurchAdminAssignmentRequest;
import com.mikkytrionze.churchmanagement.churchAdmin.api.response.SubChurchAdminAssignmentResponse;
import com.mikkytrionze.churchmanagement.churchAdmin.domain.service.SubChurchAdminAssignmentService;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.MediaType;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

/** T157: a church-admin role opens scoped church gates without becoming a delete bypass. */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestCacheConfig.class)
@WithMockUser(roles = "CHURCH_ADMIN")
class ChurchAdminRolePermissionGateTest {

    @Autowired private MockMvc mockMvc;

    @MockitoBean private ChurchService churchService;

    @MockitoBean private SubChurchAdminAssignmentService assignmentService;

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Test
    void churchAdminRolePassesViewReadUpdateAndCreateGates() throws Exception {
        when(churchService.getSubChurches(eq(5L), any()))
                .thenReturn(new PageImpl<>(List.of(), PageRequest.of(0, 20), 0));
        when(churchService.updateChurch(eq(5L), any())).thenReturn(churchResponse());
        when(churchService.createChurch(any())).thenReturn(churchResponse());
        when(assignmentService.list(5L)).thenReturn(List.of());

        mockMvc.perform(get("/api/v1/churches/sub-churches/5"))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/v1/churches/5/admin-assignments"))
                .andExpect(status().isOk());
        mockMvc.perform(put("/api/v1/churches/5")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(churchRequest())))
                .andExpect(status().isOk());
        mockMvc.perform(post("/api/v1/churches")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(churchRequest())))
                .andExpect(status().isCreated());
    }

    @Test
    void churchAdminRolePassesAssignmentMutationGates() throws Exception {
        when(assignmentService.assign(eq(5L), any()))
                .thenReturn(assignmentResponse(1L, 100L, "ACTIVE"));
        when(assignmentService.change(eq(5L), eq(1L), any()))
                .thenReturn(assignmentResponse(2L, 101L, "ACTIVE"));

        mockMvc.perform(post("/api/v1/churches/5/admin-assignments")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new SubChurchAdminAssignmentRequest(100L, "assign"))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.assignmentId").value(1));

        mockMvc.perform(put("/api/v1/churches/5/admin-assignments/1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new SubChurchAdminAssignmentRequest(101L, "reassign"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.assigneeUserId").value(101));

        mockMvc.perform(delete("/api/v1/churches/5/admin-assignments/1"))
                .andExpect(status().isNoContent());

        verify(assignmentService).assign(eq(5L), any());
        verify(assignmentService).change(eq(5L), eq(1L), any());
        verify(assignmentService).remove(5L, 1L);
    }

    @Test
    void churchAdminRoleStillHonoursAssignmentServiceScopeDenials() throws Exception {
        AccessDeniedException denied = new AccessDeniedException("Church scope denied");
        doThrow(denied).when(assignmentService).assign(eq(5L), any());
        doThrow(denied).when(assignmentService).change(eq(5L), eq(1L), any());
        doThrow(denied).when(assignmentService).remove(5L, 1L);

        mockMvc.perform(post("/api/v1/churches/5/admin-assignments")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new SubChurchAdminAssignmentRequest(100L, "assign"))))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("AUTHZ_FORBIDDEN"));

        mockMvc.perform(put("/api/v1/churches/5/admin-assignments/1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new SubChurchAdminAssignmentRequest(101L, "reassign"))))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("AUTHZ_FORBIDDEN"));

        mockMvc.perform(delete("/api/v1/churches/5/admin-assignments/1"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("AUTHZ_FORBIDDEN"));

        verify(assignmentService).assign(eq(5L), any());
        verify(assignmentService).change(eq(5L), eq(1L), any());
        verify(assignmentService).remove(5L, 1L);
    }

    @Test
    void churchAdminRoleStillFailsChurchDeleteGate() throws Exception {
        mockMvc.perform(delete("/api/v1/churches/5"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("AUTHZ_FORBIDDEN"));

        verify(churchService, never()).deleteChurch(anyLong());
    }

    @Test
    void churchAdminRoleDoesNotBypassServiceLevelChurchScopeDenial() throws Exception {
        doThrow(new AccessDeniedException("Church scope denied"))
                .when(churchService).getChurch(5L);

        mockMvc.perform(get("/api/v1/churches/5"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("AUTHZ_FORBIDDEN"));

        verify(churchService).getChurch(5L);
    }

    @Test
    void churchAdminRoleStillHonoursChurchCreateScopeDenial() throws Exception {
        doThrow(new AccessDeniedException("Parent church scope denied"))
                .when(churchService).createChurch(any());

        mockMvc.perform(post("/api/v1/churches")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(churchRequest())))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("AUTHZ_FORBIDDEN"));

        verify(churchService).createChurch(any());
    }

    private ChurchRequest churchRequest() {
        return ChurchRequest.builder().name("Scoped Child").address("1 Church Road").build();
    }

    private ChurchResponse churchResponse() {
        return ChurchResponse.builder().id(5L).name("Scoped Child").address("1 Church Road").build();
    }

    private SubChurchAdminAssignmentResponse assignmentResponse(
            Long assignmentId, Long assigneeUserId, String status) {
        return SubChurchAdminAssignmentResponse.builder()
                .assignmentId(assignmentId)
                .churchId(5L)
                .assigneeUserId(assigneeUserId)
                .assigneeMemberId(10L)
                .status(status)
                .scopeType("SUB_CHURCH_HIERARCHY")
                .scopeIncludesDescendants(true)
                .assignedBy(1L)
                .createdAt(Instant.parse("2026-01-01T00:00:00Z"))
                .updatedAt(Instant.parse("2026-01-01T00:00:00Z"))
                .build();
    }
}
