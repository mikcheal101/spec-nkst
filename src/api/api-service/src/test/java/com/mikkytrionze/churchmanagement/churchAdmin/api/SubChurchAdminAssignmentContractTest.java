package com.mikkytrionze.churchmanagement.churchAdmin.api;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.mikkytrionze.churchmanagement.TestCacheConfig;
import com.mikkytrionze.churchmanagement.churchAdmin.api.request.SubChurchAdminAssignmentRequest;
import com.mikkytrionze.churchmanagement.churchAdmin.api.response.SubChurchAdminAssignmentResponse;
import com.mikkytrionze.churchmanagement.churchAdmin.domain.service.SubChurchAdminAssignmentService;
import com.mikkytrionze.churchmanagement.shared.exception.ConflictException;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest
@AutoConfigureMockMvc
@Import(TestCacheConfig.class)
class SubChurchAdminAssignmentContractTest {

    @Autowired private MockMvc mockMvc;
    private final ObjectMapper objectMapper = new ObjectMapper().findAndRegisterModules();
    @MockitoBean private SubChurchAdminAssignmentService assignmentService;

    private SubChurchAdminAssignmentResponse response(Long id, Long churchId, Long assigneeId, String status) {
        return SubChurchAdminAssignmentResponse.builder()
                .assignmentId(id).churchId(churchId).assigneeUserId(assigneeId).assigneeMemberId(10L)
                .status(status).scopeType("SUB_CHURCH_HIERARCHY").scopeIncludesDescendants(true)
                .assignedBy(1L).createdAt(Instant.parse("2026-01-01T00:00:00Z")).updatedAt(Instant.parse("2026-01-01T00:00:00Z"))
                .build();
    }

    @Test
    @WithMockUser(authorities = {"CAN_READ_CHURCH", "CAN_UPDATE_CHURCH"})
    void assignmentLifecycle_contractPaths() throws Exception {
        when(assignmentService.list(5L)).thenReturn(List.of(response(1L,5L,100L,"ACTIVE")));
        when(assignmentService.assign(eq(5L), any())).thenReturn(response(1L,5L,100L,"ACTIVE"));
        when(assignmentService.change(eq(5L), eq(1L), any())).thenReturn(response(2L,5L,101L,"ACTIVE"));

        mockMvc.perform(get("/api/v1/churches/5/admin-assignments"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].assignmentId").value(1))
                .andExpect(jsonPath("$[0].churchId").value(5))
                .andExpect(jsonPath("$[0].assigneeUserId").value(100))
                .andExpect(jsonPath("$[0].status").value("ACTIVE"));

        mockMvc.perform(post("/api/v1/churches/5/admin-assignments")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new SubChurchAdminAssignmentRequest(100L, "assign"))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.assignmentId").value(1))
                .andExpect(jsonPath("$.scopeIncludesDescendants").value(true));

        mockMvc.perform(put("/api/v1/churches/5/admin-assignments/1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new SubChurchAdminAssignmentRequest(101L, "reassign"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.assigneeUserId").value(101));

        mockMvc.perform(delete("/api/v1/churches/5/admin-assignments/1"))
                .andExpect(status().isNoContent());
    }

    @Test
    @WithMockUser(authorities = {"CAN_UPDATE_CHURCH"})
    void assign_duplicate_conflict_contract() throws Exception {
        when(assignmentService.assign(eq(5L), any())).thenThrow(new ConflictException("ASSIGNMENT_DUPLICATE", "Administrator assignment already exists for this user and church scope."));
        mockMvc.perform(post("/api/v1/churches/5/admin-assignments")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new SubChurchAdminAssignmentRequest(100L, "dup"))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ASSIGNMENT_DUPLICATE"))
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.error").value("Conflict"))
                .andExpect(jsonPath("$.path").value("/api/v1/churches/5/admin-assignments"))
                .andExpect(jsonPath("$.correlationId").isNotEmpty())
                .andExpect(jsonPath("$.timestamp").isNotEmpty());
    }

    @Test
    void assign_unauthenticated_contract() throws Exception {
        mockMvc.perform(post("/api/v1/churches/5/admin-assignments")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new SubChurchAdminAssignmentRequest(100L, "x"))))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401))
                .andExpect(jsonPath("$.code").exists())
                .andExpect(jsonPath("$.path").value("/api/v1/churches/5/admin-assignments"));
    }

    @Test
    @WithMockUser(authorities = {"CAN_UPDATE_CHURCH"})
    void assign_validation_contract() throws Exception {
        mockMvc.perform(post("/api/v1/churches/5/admin-assignments")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.details.fieldErrors").isArray());
    }

    @Test
    @WithMockUser(authorities = {"CAN_UPDATE_CHURCH"})
    void assign_forbidden_staleScope_contract() throws Exception {
        doThrow(new org.springframework.security.access.AccessDeniedException("stale scope")).when(assignmentService).assign(eq(5L), any());
        mockMvc.perform(post("/api/v1/churches/5/admin-assignments")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new SubChurchAdminAssignmentRequest(100L, "x"))))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("AUTHZ_FORBIDDEN"))
                .andExpect(jsonPath("$.status").value(403))
                .andExpect(jsonPath("$.correlationId").isNotEmpty());
    }

    @Test
    @WithMockUser(authorities = {"CAN_UPDATE_CHURCH"})
    void change_notFound_contract() throws Exception {
        when(assignmentService.change(eq(5L), eq(99L), any())).thenThrow(new com.mikkytrionze.churchmanagement.shared.exception.ResourceNotFoundException("Assignment not found: 99"));
        mockMvc.perform(put("/api/v1/churches/5/admin-assignments/99")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new SubChurchAdminAssignmentRequest(101L, "r"))))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"))
                .andExpect(jsonPath("$.status").value(404));
    }

    @Test
    @WithMockUser(authorities = {"CAN_READ_CHURCH"})
    void list_forbidden_staleScope_contract() throws Exception {
        when(assignmentService.list(5L)).thenThrow(new org.springframework.security.access.AccessDeniedException("stale scope"));
        mockMvc.perform(get("/api/v1/churches/5/admin-assignments"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("AUTHZ_FORBIDDEN"))
                .andExpect(jsonPath("$.status").value(403));
    }

    @Test
    @WithMockUser(authorities = {"CAN_UPDATE_CHURCH"})
    void remove_notFound_contract() throws Exception {
        doThrow(new com.mikkytrionze.churchmanagement.shared.exception.ResourceNotFoundException("Assignment not found: 99")).when(assignmentService).remove(eq(5L), eq(99L));
        mockMvc.perform(delete("/api/v1/churches/5/admin-assignments/99"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"))
                .andExpect(jsonPath("$.status").value(404));
    }

    @Test
    @WithMockUser(authorities = {"CAN_UPDATE_CHURCH"})
    void assign_forbidden_managedParentExcluded_contract() throws Exception {
        doThrow(new org.springframework.security.access.AccessDeniedException("Managed parent church cannot be assigned through this feature"))
                .when(assignmentService).assign(eq(5L), any());
        mockMvc.perform(post("/api/v1/churches/5/admin-assignments")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new SubChurchAdminAssignmentRequest(100L, "parent"))))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("AUTHZ_FORBIDDEN"))
                .andExpect(jsonPath("$.status").value(403));
    }

    @Test
    @WithMockUser(authorities = {"CAN_UPDATE_CHURCH"})
    void remove_forbidden_staleScope_contract() throws Exception {
        doThrow(new org.springframework.security.access.AccessDeniedException("stale scope")).when(assignmentService).remove(eq(5L), eq(1L));
        mockMvc.perform(delete("/api/v1/churches/5/admin-assignments/1"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("AUTHZ_FORBIDDEN"))
                .andExpect(jsonPath("$.status").value(403));
    }

    @Test
    @WithMockUser(authorities = {"CAN_UPDATE_CHURCH"})
    void assign_rateLimited_contract() throws Exception {
        when(assignmentService.assign(eq(5L), any())).thenThrow(new com.mikkytrionze.churchmanagement.shared.exception.RateLimitException("Too many requests", 30));
        mockMvc.perform(post("/api/v1/churches/5/admin-assignments")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new SubChurchAdminAssignmentRequest(100L, "x"))))
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.code").value("RATE_LIMITED"))
                .andExpect(jsonPath("$.status").value(429))
                .andExpect(jsonPath("$.details.retryAfterSeconds").value(30));
    }
}
