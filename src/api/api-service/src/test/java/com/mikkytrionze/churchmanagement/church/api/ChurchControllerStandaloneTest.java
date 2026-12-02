package com.mikkytrionze.churchmanagement.church.api;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.mikkytrionze.churchmanagement.church.api.request.ChurchRequest;
import com.mikkytrionze.churchmanagement.church.api.response.ChurchResponse;
import com.mikkytrionze.churchmanagement.church.application.service.ChurchCreateAuditService;
import com.mikkytrionze.churchmanagement.church.application.service.ChurchResponseCache;
import com.mikkytrionze.churchmanagement.church.application.service.ChurchServiceImpl;
import com.mikkytrionze.churchmanagement.church.domain.repository.ChurchRepository;
import com.mikkytrionze.churchmanagement.church.domain.service.ChurchService;
import com.mikkytrionze.churchmanagement.churchAdmin.domain.service.SubChurchAdminAssignmentService;
import com.mikkytrionze.churchmanagement.member.api.response.MemberResponse;
import com.mikkytrionze.churchmanagement.member.domain.service.MemberService;
import com.mikkytrionze.churchmanagement.shared.exception.handler.GlobalExceptionHandler;
import com.mikkytrionze.churchmanagement.shared.security.SecurityUtils;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableHandlerMethodArgumentResolver;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

class ChurchControllerStandaloneTest {

    private MockMvc mockMvc;

    private final ChurchService churchService = mock(ChurchService.class);

    private final MemberService memberService = mock(MemberService.class);

    private final SubChurchAdminAssignmentService subChurchAdminAssignmentService = mock(SubChurchAdminAssignmentService.class);

    private final SecurityUtils securityUtils = mock(SecurityUtils.class);

    private final ChurchController churchController = new ChurchController(
            churchService, memberService, subChurchAdminAssignmentService, securityUtils);

    private final ObjectMapper objectMapper = new ObjectMapper();

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.standaloneSetup(churchController)
                .setCustomArgumentResolvers(new PageableHandlerMethodArgumentResolver())
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();
    }

    private MockMvc mockMvcWithRealChurchService(SecurityUtils scopedSecurityUtils,
                                                  ChurchRepository scopedChurchRepository) {
        ChurchServiceImpl realChurchService = new ChurchServiceImpl(
                scopedChurchRepository,
                scopedSecurityUtils,
                mock(ChurchCreateAuditService.class),
                mock(ChurchResponseCache.class));
        ChurchController securedController = new ChurchController(
                realChurchService, memberService, subChurchAdminAssignmentService, scopedSecurityUtils);
        return MockMvcBuilders.standaloneSetup(securedController)
                .setCustomArgumentResolvers(new PageableHandlerMethodArgumentResolver())
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();
    }

    @Test
    void shouldGetAllChurches() throws Exception {
        ChurchResponse response = ChurchResponse.builder()
                .id(1L)
                .name("Main Church")
                .address("123 Main St")
                .build();

        Page<ChurchResponse> page = new PageImpl<>(List.of(response), PageRequest.of(0, 20), 1);

        when(churchService.getChurches(any(Pageable.class), isNull())).thenReturn(page);

        mockMvc.perform(get("/api/v1/churches")
                        .contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].id").value(1))
                .andExpect(jsonPath("$.content[0].name").value("Main Church"));
    }

    @Test
    void shouldCreateChurch() throws Exception {
        ChurchRequest request = ChurchRequest.builder()
                .name("New Church")
                .address("456 Oak St")
                .build();

        ChurchResponse response = ChurchResponse.builder()
                .id(1L)
                .name("New Church")
                .address("456 Oak St")
                .build();

        when(churchService.createChurch(any(ChurchRequest.class))).thenReturn(response);

        mockMvc.perform(post("/api/v1/churches")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(1))
                .andExpect(jsonPath("$.name").value("New Church"));
    }

    @Test
    void shouldGetChurchById() throws Exception {
        ChurchResponse response = ChurchResponse.builder()
                .id(1L)
                .name("Main Church")
                .address("123 Main St")
                .build();

        when(churchService.getChurch(1L)).thenReturn(response);

        mockMvc.perform(get("/api/v1/churches/1")
                        .contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(1))
                .andExpect(jsonPath("$.name").value("Main Church"));
    }

    @Test
    void shouldUpdateChurch() throws Exception {
        ChurchRequest request = ChurchRequest.builder()
                .name("Updated Church")
                .address("321 New St")
                .build();

        ChurchResponse response = ChurchResponse.builder()
                .id(1L)
                .name("Updated Church")
                .address("321 New St")
                .build();

        when(churchService.updateChurch(eq(1L), any(ChurchRequest.class))).thenReturn(response);

        mockMvc.perform(put("/api/v1/churches/1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Updated Church"));
    }

    @Test
    void shouldDeleteChurch() throws Exception {
        mockMvc.perform(delete("/api/v1/churches/1")
                        .contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isNoContent());
    }

    @Test
    void shouldGetSubChurches() throws Exception {
        ChurchResponse response = ChurchResponse.builder()
                .id(1L)
                .name("Church I")
                .address("Church address")
                .build();

        Page<ChurchResponse> page = new PageImpl<>(List.of(response), PageRequest.of(0, 20), 1);

        when(churchService.getSubChurches(eq(1L), any(Pageable.class))).thenReturn(page);

        mockMvc.perform(get("/api/v1/churches/sub-churches/1")
                        .contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].id").value(1))
                .andExpect(jsonPath("$.content[0].name").value("Church I"));
    }

    @Test
    void shouldFetchChurchAdmins() throws Exception {
        MemberResponse member = MemberResponse.builder()
                .id(1L)
                .firstName("Jane")
                .lastName("Smith")
                .build();

        Page<MemberResponse> page = new PageImpl<>(List.of(member), PageRequest.of(0, 20), 1);

        when(memberService.fetchProspectiveAdmins(eq(1L), any(Pageable.class))).thenReturn(page);

        mockMvc.perform(get("/api/v1/churches/church-admins/1")
                        .contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].id").value(1))
                .andExpect(jsonPath("$.content[0].firstName").value("Jane"));
        verify(securityUtils).assertChurchScope(1L);
    }

    @Test
    void shouldRejectFetchChurchAdminsOutsideChurchScope() throws Exception {
        doThrow(new org.springframework.security.access.AccessDeniedException("Church scope denied"))
                .when(securityUtils).assertChurchScope(9L);

        mockMvc.perform(get("/api/v1/churches/church-admins/9")
                        .contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("AUTHZ_FORBIDDEN"));
        verify(memberService, never()).fetchProspectiveAdmins(eq(9L), any(Pageable.class));
    }

    @Test
    void shouldGetSubChurchesByParentAliasPath() throws Exception {
        ChurchResponse response = ChurchResponse.builder().id(2L).name("Child").address("Addr").build();
        Page<ChurchResponse> page = new PageImpl<>(List.of(response), PageRequest.of(0, 20), 1);
        when(churchService.getSubChurches(eq(1L), any(Pageable.class))).thenReturn(page);

        mockMvc.perform(get("/api/v1/churches/1/sub-churches").contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].id").value(2))
                .andExpect(jsonPath("$.content[0].name").value("Child"));
    }

    @Test
    void shouldDenySubChurchesPathWhenScopeIsRevokedBeforeRepositoryQuery() throws Exception {
        ChurchRepository churchRepository = mock(ChurchRepository.class);
        SecurityUtils scopedSecurityUtils = mock(SecurityUtils.class);
        MockMvc securedMockMvc = mockMvcWithRealChurchService(scopedSecurityUtils, churchRepository);
        com.mikkytrionze.churchmanagement.church.domain.model.Church child =
                com.mikkytrionze.churchmanagement.church.domain.model.Church.builder()
                        .id(2L).name("Scoped Child").build();
        when(churchRepository.findByParentChurchId(eq(10L), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(child), PageRequest.of(0, 20), 1));

        securedMockMvc.perform(get("/api/v1/churches/sub-churches/10")
                        .contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].id").value(2))
                .andExpect(jsonPath("$.content[0].name").value("Scoped Child"));

        doThrow(new org.springframework.security.access.AccessDeniedException("Church scope denied"))
                .when(scopedSecurityUtils).assertChurchScope(10L);

        securedMockMvc.perform(get("/api/v1/churches/sub-churches/10")
                        .contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("AUTHZ_FORBIDDEN"));

        verify(scopedSecurityUtils, times(2)).assertChurchScope(10L);
        verify(churchRepository, times(1)).findByParentChurchId(eq(10L), any(Pageable.class));
        verify(churchRepository, never()).findAll(any(Pageable.class));
        verify(churchRepository, never()).findById(10L);
        verify(memberService, never()).fetchProspectiveAdmins(anyLong(), any(Pageable.class));
        verify(subChurchAdminAssignmentService, never()).list(anyLong());
    }

    @Test
    void shouldDenySubChurchesByParentPathWhenScopeIsRevokedBeforeRepositoryQuery() throws Exception {
        ChurchRepository churchRepository = mock(ChurchRepository.class);
        SecurityUtils scopedSecurityUtils = mock(SecurityUtils.class);
        MockMvc securedMockMvc = mockMvcWithRealChurchService(scopedSecurityUtils, churchRepository);
        com.mikkytrionze.churchmanagement.church.domain.model.Church child =
                com.mikkytrionze.churchmanagement.church.domain.model.Church.builder()
                        .id(3L).name("Scoped Child").build();
        when(churchRepository.findByParentChurchId(eq(10L), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(child), PageRequest.of(0, 20), 1));

        securedMockMvc.perform(get("/api/v1/churches/10/sub-churches")
                        .contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].id").value(3))
                .andExpect(jsonPath("$.content[0].name").value("Scoped Child"));

        doThrow(new org.springframework.security.access.AccessDeniedException("Church scope denied"))
                .when(scopedSecurityUtils).assertChurchScope(10L);

        securedMockMvc.perform(get("/api/v1/churches/10/sub-churches")
                        .contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("AUTHZ_FORBIDDEN"));

        verify(scopedSecurityUtils, times(2)).assertChurchScope(10L);
        verify(churchRepository, times(1)).findByParentChurchId(eq(10L), any(Pageable.class));
        verify(churchRepository, never()).findAll(any(Pageable.class));
        verify(churchRepository, never()).findById(10L);
        verify(memberService, never()).fetchProspectiveAdmins(anyLong(), any(Pageable.class));
        verify(subChurchAdminAssignmentService, never()).list(anyLong());
    }

    @Test
    void subChurchAliasesReturnIdenticalScopedTotalsAndContent() throws Exception {
        ChurchRepository churchRepository = mock(ChurchRepository.class);
        SecurityUtils scopedSecurityUtils = mock(SecurityUtils.class);
        MockMvc securedMockMvc = mockMvcWithRealChurchService(scopedSecurityUtils, churchRepository);
        PageRequest pageRequest = PageRequest.of(0, 20);
        List<com.mikkytrionze.churchmanagement.church.domain.model.Church> scopedChildren = List.of(
                com.mikkytrionze.churchmanagement.church.domain.model.Church.builder()
                        .id(2L).name("Scoped Child A").build(),
                com.mikkytrionze.churchmanagement.church.domain.model.Church.builder()
                        .id(3L).name("Scoped Child B").build());
        when(churchRepository.findByParentChurchId(eq(10L), eq(pageRequest)))
                .thenReturn(new PageImpl<>(scopedChildren, pageRequest, 2));

        String canonicalBody = securedMockMvc.perform(get("/api/v1/churches/sub-churches/10")
                        .contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(2))
                .andExpect(jsonPath("$.content[0].id").value(2))
                .andExpect(jsonPath("$.content[0].name").value("Scoped Child A"))
                .andExpect(jsonPath("$.content[1].id").value(3))
                .andExpect(jsonPath("$.content[1].name").value("Scoped Child B"))
                .andReturn().getResponse().getContentAsString();

        String aliasBody = securedMockMvc.perform(get("/api/v1/churches/10/sub-churches")
                        .contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(2))
                .andExpect(jsonPath("$.content[0].id").value(2))
                .andExpect(jsonPath("$.content[0].name").value("Scoped Child A"))
                .andExpect(jsonPath("$.content[1].id").value(3))
                .andExpect(jsonPath("$.content[1].name").value("Scoped Child B"))
                .andReturn().getResponse().getContentAsString();

        assertEquals(canonicalBody, aliasBody);
        verify(scopedSecurityUtils, times(2)).assertChurchScope(10L);
        verify(churchRepository, times(2)).findByParentChurchId(eq(10L), eq(pageRequest));
        verify(churchRepository, never()).findAll(any(Pageable.class));
    }

    @Test
    void subChurchAliasesDenyOutOfScopeParentIdWithoutRepositoryQuery() throws Exception {
        ChurchRepository churchRepository = mock(ChurchRepository.class);
        SecurityUtils scopedSecurityUtils = mock(SecurityUtils.class);
        MockMvc securedMockMvc = mockMvcWithRealChurchService(scopedSecurityUtils, churchRepository);
        doThrow(new org.springframework.security.access.AccessDeniedException("Church scope denied"))
                .when(scopedSecurityUtils).assertChurchScope(99L);

        securedMockMvc.perform(get("/api/v1/churches/sub-churches/99")
                        .contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("AUTHZ_FORBIDDEN"));

        securedMockMvc.perform(get("/api/v1/churches/99/sub-churches")
                        .contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("AUTHZ_FORBIDDEN"));

        verify(scopedSecurityUtils, times(2)).assertChurchScope(99L);
        verify(churchRepository, never()).findByParentChurchId(anyLong(), any(Pageable.class));
        verify(churchRepository, never()).findAll(any(Pageable.class));
    }

    @Test
    void shouldListAssignChangeRemoveSubChurchAdminAssignments() throws Exception {
        com.mikkytrionze.churchmanagement.churchAdmin.api.response.SubChurchAdminAssignmentResponse resp =
                com.mikkytrionze.churchmanagement.churchAdmin.api.response.SubChurchAdminAssignmentResponse.builder()
                        .assignmentId(11L).churchId(5L).assigneeUserId(100L).status("ACTIVE").scopeIncludesDescendants(true).build();
        when(subChurchAdminAssignmentService.list(5L)).thenReturn(List.of(resp));
        when(subChurchAdminAssignmentService.assign(eq(5L), any())).thenReturn(resp);
        com.mikkytrionze.churchmanagement.churchAdmin.api.response.SubChurchAdminAssignmentResponse changed = com.mikkytrionze.churchmanagement.churchAdmin.api.response.SubChurchAdminAssignmentResponse.builder()
                .assignmentId(11L).churchId(5L).assigneeUserId(101L).status("ACTIVE").scopeIncludesDescendants(true).build();
        when(subChurchAdminAssignmentService.change(eq(5L), eq(11L), any())).thenReturn(changed);

        mockMvc.perform(get("/api/v1/churches/5/admin-assignments"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].assignmentId").value(11));

        mockMvc.perform(post("/api/v1/churches/5/admin-assignments")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"assigneeUserId\":100,\"reason\":\"assign\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("ACTIVE"));

        mockMvc.perform(put("/api/v1/churches/5/admin-assignments/11")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"assigneeUserId\":101,\"reason\":\"change\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.assigneeUserId").value(101));

        mockMvc.perform(delete("/api/v1/churches/5/admin-assignments/11"))
                .andExpect(status().isNoContent());
    }
}
