package com.mikkytrionze.churchmanagement.church.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.mikkytrionze.churchmanagement.TestCacheConfig;
import com.mikkytrionze.churchmanagement.church.api.response.ChurchResponse;
import com.mikkytrionze.churchmanagement.church.domain.service.ChurchService;
import com.mikkytrionze.churchmanagement.churchAdmin.domain.service.SubChurchAdminAssignmentService;
import com.mikkytrionze.churchmanagement.shared.exception.BadRequestException;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;

/** T025 - contract for the optional {@code search} parameter on {@code GET /api/v1/churches}. */
@SpringBootTest
@AutoConfigureMockMvc(addFilters = false)
@Import(TestCacheConfig.class)
@WithMockUser(authorities = {"can_view_church", "can_create_church", "can_update_church", "can_read_church", "can_delete_church"})
class ChurchListSearchContractTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private ChurchService churchService;

    @MockitoBean
    private SubChurchAdminAssignmentService subChurchAdminAssignmentService;

    private Page<ChurchResponse> page() {
        return new PageImpl<>(List.of(ChurchResponse.builder()
                .id(1L).name("Grace Church").address("1 Grace Way").build()),
                PageRequest.of(0, 10), 1);
    }

    @Test
    void searchParameterIsForwarded() throws Exception {
        when(churchService.getChurches(any(Pageable.class), eq("grace"))).thenReturn(page());

        mockMvc.perform(get("/api/v1/churches").param("search", "grace"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].name").value("Grace Church"));

        verify(churchService).getChurches(any(Pageable.class), eq("grace"));
    }

    @Test
    void absentSearchIsForwardedAsNull() throws Exception {
        when(churchService.getChurches(any(Pageable.class), isNull())).thenReturn(page());

        mockMvc.perform(get("/api/v1/churches")).andExpect(status().isOk());

        verify(churchService).getChurches(any(Pageable.class), isNull());
    }

    @Test
    void blankSearchIsPassedThroughForTheServiceToTreatAsAbsent() throws Exception {
        when(churchService.getChurches(any(Pageable.class), eq(""))).thenReturn(page());

        mockMvc.perform(get("/api/v1/churches").param("search", "")).andExpect(status().isOk());

        verify(churchService).getChurches(any(Pageable.class), eq(""));
    }

    @Test
    void overlongSearchIsRejectedAsBadRequest() throws Exception {
        when(churchService.getChurches(any(Pageable.class), any()))
                .thenThrow(new BadRequestException("Search term must be 200 characters or fewer"));

        mockMvc.perform(get("/api/v1/churches").param("search", "x".repeat(201)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("BAD_REQUEST"));
    }

    @Test
    void listEndpointStillRequiresChurchViewPermission() throws Exception {
        PreAuthorize annotation = ChurchController.class
                .getMethod("getChurches", String.class, Pageable.class)
                .getAnnotation(PreAuthorize.class);

        assertThat(annotation).isNotNull();
        assertThat(annotation.value()).contains("'CHURCH', 'VIEW'");
    }
}
