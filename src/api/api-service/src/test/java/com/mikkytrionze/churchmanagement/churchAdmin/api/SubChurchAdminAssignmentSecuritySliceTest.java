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
class SubChurchAdminAssignmentSecuritySliceTest {

    @Autowired private MockMvc mockMvc;
    private final ObjectMapper objectMapper = new ObjectMapper().findAndRegisterModules();
    @MockitoBean private SubChurchAdminAssignmentService assignmentService;

    @Test
    void list_unauthenticated_returns401ErrorResponseBody() throws Exception {
        mockMvc.perform(get("/api/v1/churches/5/admin-assignments"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401))
                .andExpect(jsonPath("$.error").value("Unauthorized"))
                .andExpect(jsonPath("$.code").value("AUTH_UNAUTHORIZED"))
                .andExpect(jsonPath("$.message").value("Authentication required"))
                .andExpect(jsonPath("$.path").value("/api/v1/churches/5/admin-assignments"))
                .andExpect(jsonPath("$.correlationId").isNotEmpty())
                .andExpect(jsonPath("$.timestamp").isNotEmpty());
    }

    @Test
    void create_unauthenticated_returns401ErrorResponseBody() throws Exception {
        mockMvc.perform(post("/api/v1/churches/5/admin-assignments")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new SubChurchAdminAssignmentRequest(100L, "x"))))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401))
                .andExpect(jsonPath("$.code").value("AUTH_UNAUTHORIZED"))
                .andExpect(jsonPath("$.message").value("Authentication required"))
                .andExpect(jsonPath("$.path").value("/api/v1/churches/5/admin-assignments"))
                .andExpect(jsonPath("$.correlationId").isNotEmpty());
    }

    @Test
    void change_unauthenticated_returns401ErrorResponseBody() throws Exception {
        mockMvc.perform(put("/api/v1/churches/5/admin-assignments/1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new SubChurchAdminAssignmentRequest(100L, "x"))))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401))
                .andExpect(jsonPath("$.code").value("AUTH_UNAUTHORIZED"))
                .andExpect(jsonPath("$.path").value("/api/v1/churches/5/admin-assignments/1"));
    }

    @Test
    void remove_unauthenticated_returns401ErrorResponseBody() throws Exception {
        mockMvc.perform(delete("/api/v1/churches/5/admin-assignments/1"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401))
                .andExpect(jsonPath("$.code").value("AUTH_UNAUTHORIZED"))
                .andExpect(jsonPath("$.path").value("/api/v1/churches/5/admin-assignments/1"));
    }

    @Test
    @WithMockUser(authorities = {"CAN_UPDATE_CHURCH"})
    void staleScope_removedAfterPageLoad_mutationReturns403_noPartialWrite() throws Exception {
        doThrow(new org.springframework.security.access.AccessDeniedException("Church scope denied"))
                .when(assignmentService).assign(eq(5L), any());

        mockMvc.perform(post("/api/v1/churches/5/admin-assignments")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new SubChurchAdminAssignmentRequest(100L, "stale"))))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.status").value(403))
                .andExpect(jsonPath("$.code").value("AUTHZ_FORBIDDEN"))
                .andExpect(jsonPath("$.path").value("/api/v1/churches/5/admin-assignments"))
                .andExpect(jsonPath("$.correlationId").isNotEmpty());
    }

    @Test
    @WithMockUser(authorities = {"CAN_READ_CHURCH"})
    void staleScope_removedAfterPageLoad_listReturns403() throws Exception {
        when(assignmentService.list(5L)).thenThrow(new org.springframework.security.access.AccessDeniedException("Church scope denied"));
        mockMvc.perform(get("/api/v1/churches/5/admin-assignments"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.status").value(403))
                .andExpect(jsonPath("$.code").value("AUTHZ_FORBIDDEN"))
                .andExpect(jsonPath("$.message").isNotEmpty());
    }
}
