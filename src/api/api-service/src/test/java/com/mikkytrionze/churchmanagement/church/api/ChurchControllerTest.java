package com.mikkytrionze.churchmanagement.church.api;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.mikkytrionze.churchmanagement.TestCacheConfig;
import com.mikkytrionze.churchmanagement.church.api.request.ChurchRequest;
import com.mikkytrionze.churchmanagement.church.api.response.ChurchResponse;
import com.mikkytrionze.churchmanagement.church.application.service.ChurchCreateAuditService;
import com.mikkytrionze.churchmanagement.church.application.service.ChurchResponseCache;
import com.mikkytrionze.churchmanagement.church.application.service.ChurchServiceImpl;
import com.mikkytrionze.churchmanagement.church.domain.model.Church;
import com.mikkytrionze.churchmanagement.church.domain.repository.ChurchRepository;
import com.mikkytrionze.churchmanagement.church.domain.service.ChurchService;
import com.mikkytrionze.churchmanagement.member.domain.service.MemberService;
import com.mikkytrionze.churchmanagement.shared.exception.handler.GlobalExceptionHandler;
import com.mikkytrionze.churchmanagement.shared.security.SecurityUtils;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.MediaType;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

@SpringBootTest
@AutoConfigureMockMvc(addFilters = false)
@Import(TestCacheConfig.class)
@WithMockUser(authorities = {"can_view_church", "can_create_church", "can_update_church", "can_read_church", "can_delete_church"})
class ChurchControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private ChurchService churchService;

    @MockitoBean
    private com.mikkytrionze.churchmanagement.churchAdmin.domain.service.SubChurchAdminAssignmentService subChurchAdminAssignmentService;

    private ObjectMapper objectMapper;

    @BeforeEach
    void setUp() {
        objectMapper = new ObjectMapper();
    }

    @Test
    void shouldGetAllChurches() throws Exception {
        ChurchResponse response = ChurchResponse.builder()
                .id(1L)
                .name("Main Church")
                .address("123 Main St")
                .build();

        Page<ChurchResponse> page = new PageImpl<>(List.of(response));

        when(churchService.getChurches(any(PageRequest.class), isNull())).thenReturn(page);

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
        doNothing().when(churchService).deleteChurch(1L);

        mockMvc.perform(delete("/api/v1/churches/1")
                        .contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isNoContent());
    }

    @Test
    void shouldGetSubChurches() throws Exception {
        PageRequest pageRequest = PageRequest.of(0, 20);

        ChurchResponse churchResponse = ChurchResponse.builder()
                .id(1L)
                .name("Church I")
                .address("Church address")
                .emailAddress("church@mail.com")
                .build();

        Page<ChurchResponse> page = new PageImpl<>(List.of(churchResponse));

        when(churchService.getSubChurches(1L, pageRequest)).thenReturn(page);

        mockMvc.perform(get("/api/v1/churches/sub-churches/1")
                .contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].id").value(1))
                .andExpect(jsonPath("$.content[0].name").value("Church I"));
    }

    @Test
    void shouldGetSubChurchesByParentAlias() throws Exception {
        PageRequest pageRequest = PageRequest.of(0, 20);
        ChurchResponse churchResponse = ChurchResponse.builder().id(2L).name("Sub").address("A").build();
        Page<ChurchResponse> page = new PageImpl<>(List.of(churchResponse));
        when(churchService.getSubChurches(10L, pageRequest)).thenReturn(page);

        mockMvc.perform(get("/api/v1/churches/10/sub-churches").contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].id").value(2))
                .andExpect(jsonPath("$.content[0].name").value("Sub"));
    }

    @Test
    void shouldReturnIdenticalScopedSubChurchResultsForBothAliasPaths() throws Exception {
        PageRequest pageRequest = PageRequest.of(0, 20);
        List<ChurchResponse> scopedChildren = List.of(
                ChurchResponse.builder().id(2L).name("Scoped Child A").build(),
                ChurchResponse.builder().id(3L).name("Scoped Child B").build());
        Page<ChurchResponse> page = new PageImpl<>(scopedChildren, pageRequest, 2);
        when(churchService.getSubChurches(eq(10L), eq(pageRequest))).thenReturn(page);

        String canonicalBody = mockMvc.perform(get("/api/v1/churches/sub-churches/10")
                        .contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.page.totalElements").value(2))
                .andExpect(jsonPath("$.content[0].id").value(2))
                .andExpect(jsonPath("$.content[0].name").value("Scoped Child A"))
                .andExpect(jsonPath("$.content[1].id").value(3))
                .andExpect(jsonPath("$.content[1].name").value("Scoped Child B"))
                .andReturn().getResponse().getContentAsString();

        String aliasBody = mockMvc.perform(get("/api/v1/churches/10/sub-churches")
                        .contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.page.totalElements").value(2))
                .andExpect(jsonPath("$.content[0].id").value(2))
                .andExpect(jsonPath("$.content[0].name").value("Scoped Child A"))
                .andExpect(jsonPath("$.content[1].id").value(3))
                .andExpect(jsonPath("$.content[1].name").value("Scoped Child B"))
                .andReturn().getResponse().getContentAsString();

        assertEquals(canonicalBody, aliasBody);
        verify(churchService, times(2)).getSubChurches(eq(10L), eq(pageRequest));
        verify(churchService, never()).getSubChurches(eq(99L), any(PageRequest.class));
    }

    @Test
    void shouldDenyBothSubChurchAliasPathsForOutOfScopeParent() throws Exception {
        PageRequest pageRequest = PageRequest.of(0, 20);
        when(churchService.getSubChurches(eq(99L), eq(pageRequest)))
                .thenThrow(new AccessDeniedException("Church scope denied"));

        mockMvc.perform(get("/api/v1/churches/sub-churches/99")
                        .contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("AUTHZ_FORBIDDEN"));

        mockMvc.perform(get("/api/v1/churches/99/sub-churches")
                        .contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("AUTHZ_FORBIDDEN"));

        verify(churchService, times(2)).getSubChurches(eq(99L), eq(pageRequest));
        verify(churchService, never()).getSubChurches(eq(10L), any(PageRequest.class));
    }

    // --- T036: authorization-scoped church search consumed by the member selector ---

    private static final class SearchHarness {
        private final MockMvc mvc;
        private final ChurchRepository repository;

        private SearchHarness(MockMvc mvc, ChurchRepository repository) {
            this.mvc = mvc;
            this.repository = repository;
        }
    }

    /**
     * Builds a controller over the real {@link ChurchServiceImpl} so the controller's
     * search validation and the service's scope selection are exercised together.
     */
    private SearchHarness scopedSearchHarness(SecurityUtils securityUtils, ChurchRepository repository) {
        ChurchServiceImpl realService = new ChurchServiceImpl(
                repository,
                securityUtils,
                mock(ChurchCreateAuditService.class),
                mock(ChurchResponseCache.class));
        MockMvc standalone = MockMvcBuilders
                .standaloneSetup(new ChurchController(
                        realService,
                        mock(MemberService.class),
                        mock(com.mikkytrionze.churchmanagement.churchAdmin.domain.service.SubChurchAdminAssignmentService.class),
                        securityUtils))
                .setCustomArgumentResolvers(new org.springframework.data.web.PageableHandlerMethodArgumentResolver())
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();
        return new SearchHarness(standalone, repository);
    }

    private Church church(long id, String name, String address, Church parent) {
        return Church.builder()
                .id(id)
                .name(name)
                .address(address)
                .parentChurch(parent)
                .status("ACTIVE")
                .churchType(parent == null ? "PARENT" : "SUB_CHURCH")
                .build();
    }

    @Test
    void scopedSearchReportsOnlyAuthorizedTotalsAcrossPages() throws Exception {
        SecurityUtils securityUtils = mock(SecurityUtils.class);
        when(securityUtils.isSuperAdmin()).thenReturn(false);
        when(securityUtils.getScopedChurchIds()).thenReturn(Set.of(10L, 11L, 12L));

        ChurchRepository repository = mock(ChurchRepository.class);
        Church parent = church(20L, "Unauthorized Parent", "9 Elsewhere", null);
        Church authorizedOne = church(10L, "Grace One", "1 Main", null);
        Church authorizedTwo = church(11L, "Grace Two", "2 Main", null);
        Church authorizedThree = church(12L, "Grace Three", "3 Main", null);

        when(repository.searchByIdIn(eq(Set.of(10L, 11L, 12L)), eq("grace"), any()))
                .thenReturn(new PageImpl<>(List.of(authorizedOne, authorizedTwo), PageRequest.of(0, 2), 3))
                .thenReturn(new PageImpl<>(List.of(authorizedThree), PageRequest.of(1, 2), 3));

        SearchHarness harness = scopedSearchHarness(securityUtils, repository);

        harness.mvc.perform(get("/api/v1/churches")
                        .param("search", "grace")
                        .param("page", "0")
                        .param("size", "2"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(3))
                .andExpect(jsonPath("$.totalPages").value(2))
                .andExpect(jsonPath("$.number").value(0))
                .andExpect(jsonPath("$.content[*].id").value(org.hamcrest.Matchers.contains(10, 11)));

        harness.mvc.perform(get("/api/v1/churches")
                        .param("search", "grace")
                        .param("page", "1")
                        .param("size", "2"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(3))
                .andExpect(jsonPath("$.number").value(1))
                .andExpect(jsonPath("$.content[*].id").value(org.hamcrest.Matchers.contains(12)))
                .andExpect(jsonPath("$.content[*].id").value(org.hamcrest.Matchers.not(
                        org.hamcrest.Matchers.hasItem((int) (long) parent.getId()))));

        verify(repository, times(2)).searchByIdIn(eq(Set.of(10L, 11L, 12L)), eq("grace"), any());
        verify(repository, never()).searchAll(any(), any());
    }

    @Test
    void searchMatchesNameAddressAndParentNameAndExposesParentContext() throws Exception {
        SecurityUtils securityUtils = mock(SecurityUtils.class);
        when(securityUtils.isSuperAdmin()).thenReturn(false);
        when(securityUtils.getScopedChurchIds()).thenReturn(Set.of(10L, 11L));

        ChurchRepository repository = mock(ChurchRepository.class);
        Church parent = church(20L, "Diocese North", "9 Cathedral Way", null);
        Church child = church(11L, "Hope Chapel", "2 Hope Road", parent);
        when(repository.searchByIdIn(eq(Set.of(10L, 11L)), any(), any()))
                .thenReturn(new PageImpl<>(List.of(child), PageRequest.of(0, 20), 1));

        SearchHarness harness = scopedSearchHarness(securityUtils, repository);

        harness.mvc.perform(get("/api/v1/churches").param("search", "Grace Chapel"))
                .andExpect(status().isOk());
        harness.mvc.perform(get("/api/v1/churches").param("search", "2 Hope Road"))
                .andExpect(status().isOk());
        harness.mvc.perform(get("/api/v1/churches").param("search", "Diocese North"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].name").value("Hope Chapel"))
                .andExpect(jsonPath("$.content[0].parentChurch.name").value("Diocese North"));

        verify(repository).searchByIdIn(eq(Set.of(10L, 11L)), eq("Grace Chapel"), any());
        verify(repository).searchByIdIn(eq(Set.of(10L, 11L)), eq("2 Hope Road"), any());
        verify(repository).searchByIdIn(eq(Set.of(10L, 11L)), eq("Diocese North"), any());
    }

    @Test
    void overlongSearchIsRejectedAfterTrimmingWithoutQuerying() throws Exception {
        SecurityUtils securityUtils = mock(SecurityUtils.class);
        ChurchRepository repository = mock(ChurchRepository.class);
        SearchHarness harness = scopedSearchHarness(securityUtils, repository);

        harness.mvc.perform(get("/api/v1/churches")
                        .param("search", "  " + "x".repeat(101) + "  "))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("BAD_REQUEST"))
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("100")));

        verifyNoInteractions(repository);
    }

    @Test
    void hundredCharacterSearchIsAcceptedAndUnsafeCharactersStayBoundedParameters() throws Exception {
        SecurityUtils securityUtils = mock(SecurityUtils.class);
        when(securityUtils.isSuperAdmin()).thenReturn(false);
        when(securityUtils.getScopedChurchIds()).thenReturn(Set.of(10L));

        ChurchRepository repository = mock(ChurchRepository.class);
        when(repository.searchByIdIn(eq(Set.of(10L)), any(), any()))
                .thenReturn(new PageImpl<>(List.of(), PageRequest.of(0, 20), 0));

        SearchHarness harness = scopedSearchHarness(securityUtils, repository);

        harness.mvc.perform(get("/api/v1/churches").param("search", "a".repeat(100)))
                .andExpect(status().isOk());

        String unsafe = "50%_off's <script> --";
        harness.mvc.perform(get("/api/v1/churches").param("search", unsafe))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(0));

        verify(repository).searchByIdIn(eq(Set.of(10L)), eq("a".repeat(100)), any());
        verify(repository).searchByIdIn(eq(Set.of(10L)), eq(unsafe), any());
    }
}
