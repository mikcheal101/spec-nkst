package com.mikkytrionze.churchmanagement.search.api;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.mikkytrionze.churchmanagement.TestCacheConfig;
import com.mikkytrionze.churchmanagement.search.application.service.SearchQueryService;
import com.mikkytrionze.churchmanagement.search.application.service.SearchServiceResult;
import com.mikkytrionze.churchmanagement.search.domain.exception.SearchErrorCode;
import com.mikkytrionze.churchmanagement.search.domain.exception.SearchException;
import com.mikkytrionze.churchmanagement.search.domain.model.SearchEntityType;
import com.mikkytrionze.churchmanagement.search.domain.model.SearchGroup;
import com.mikkytrionze.churchmanagement.search.domain.model.SearchQuery;
import com.mikkytrionze.churchmanagement.search.domain.model.SearchResult;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

/** T039 - contract for {@code GET /api/v1/search}. */
@SpringBootTest
@AutoConfigureMockMvc(addFilters = false)
@Import(TestCacheConfig.class)
@WithMockUser(authorities = {"can_view_church", "can_view_members"})
class SearchControllerContractTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private SearchQueryService searchQueryService;

    private SearchServiceResult result(SearchQuery query, List<SearchGroup> groups, String backend, boolean degraded) {
        return new SearchServiceResult(query, backend, degraded, 12, groups);
    }

    private SearchQuery query(Set<SearchEntityType> types, boolean includeEmpty) {
        return new SearchQuery("grace", "grace", "grace", types, 5, 0, includeEmpty);
    }

    @Test
    void returnsGroupedResults() throws Exception {
        SearchGroup churchGroup = new SearchGroup(SearchEntityType.CHURCH, "Churches", 1, false,
                List.of(new SearchResult(SearchEntityType.CHURCH, 42L, "Gracious Church", "1 Way",
                        null, "/churches/42", List.of("PARENT"))));
        when(searchQueryService.search(eq("grace"), any(), anyInt(), anyInt(), anyBoolean()))
                .thenReturn(result(query(Set.of(SearchEntityType.CHURCH), false),
                        List.of(churchGroup), "ELASTICSEARCH", false));

        mockMvc.perform(get("/api/v1/search").param("q", "grace").param("types", "CHURCH"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.query").value("grace"))
                .andExpect(jsonPath("$.normalizedQuery").value("grace"))
                .andExpect(jsonPath("$.backend").value("ELASTICSEARCH"))
                .andExpect(jsonPath("$.degraded").value(false))
                .andExpect(jsonPath("$.groups[0].type").value("CHURCH"))
                .andExpect(jsonPath("$.groups[0].total").value(1))
                .andExpect(jsonPath("$.groups[0].results[0].targetPath").value("/churches/42"));
    }

    @Test
    void includeEmptyReturnsAnEmptyGroup() throws Exception {
        SearchGroup empty = new SearchGroup(SearchEntityType.MEMBER, "People", 0, false, List.of());
        when(searchQueryService.search(any(), any(), anyInt(), anyInt(), eq(true)))
                .thenReturn(result(query(Set.of(SearchEntityType.MEMBER), true), List.of(empty), "ELASTICSEARCH", false));

        mockMvc.perform(get("/api/v1/search").param("q", "grace").param("includeEmpty", "true"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.groups[0].results").isEmpty());
    }

    @Test
    void invalidQueryMapsTo400() throws Exception {
        when(searchQueryService.search(any(), any(), anyInt(), anyInt(), anyBoolean()))
                .thenThrow(new SearchException(SearchErrorCode.INVALID_QUERY));

        mockMvc.perform(get("/api/v1/search").param("q", " "))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_QUERY"));
    }

    @Test
    void unavailableSearchMapsTo503() throws Exception {
        when(searchQueryService.search(any(), any(), anyInt(), anyInt(), anyBoolean()))
                .thenThrow(new SearchException(SearchErrorCode.SEARCH_UNAVAILABLE));

        mockMvc.perform(get("/api/v1/search").param("q", "grace"))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.code").value("SEARCH_UNAVAILABLE"));
    }

    @Test
    void forbiddenSearchMapsTo403() throws Exception {
        when(searchQueryService.search(any(), any(), anyInt(), anyInt(), anyBoolean()))
                .thenThrow(new SearchException(SearchErrorCode.AUTHZ_FORBIDDEN));

        mockMvc.perform(get("/api/v1/search").param("q", "grace"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("AUTHZ_FORBIDDEN"));
    }
}
