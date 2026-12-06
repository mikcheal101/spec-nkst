package com.mikkytrionze.churchmanagement.search.api;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.mikkytrionze.churchmanagement.TestCacheConfig;
import com.mikkytrionze.churchmanagement.church.api.ChurchController;
import com.mikkytrionze.churchmanagement.church.api.response.ChurchResponse;
import com.mikkytrionze.churchmanagement.church.domain.service.ChurchService;
import com.mikkytrionze.churchmanagement.deacon.api.DeaconController;
import com.mikkytrionze.churchmanagement.deacon.application.service.DeaconServiceImpl;
import com.mikkytrionze.churchmanagement.deacon.domain.service.DeaconService;
import com.mikkytrionze.churchmanagement.elder.api.ElderController;
import com.mikkytrionze.churchmanagement.elder.application.service.ElderServiceImpl;
import com.mikkytrionze.churchmanagement.elder.domain.service.ElderService;
import com.mikkytrionze.churchmanagement.member.api.MemberController;
import com.mikkytrionze.churchmanagement.member.api.response.MemberResponse;
import com.mikkytrionze.churchmanagement.member.domain.service.MemberService;
import com.mikkytrionze.churchmanagement.support.LogCapture;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

/**
 * HYG-US3-LEAK-002 negative test. Search endpoints must return {@code 200} with identical
 * matches while logging the normalized query length in code points plus result counts
 * only — never the raw query text, which routinely carries personal data.
 */
@SpringBootTest
@AutoConfigureMockMvc(addFilters = false)
@Import(TestCacheConfig.class)
@WithMockUser(authorities = {"MEMBERS:VIEW", "DEACONS:VIEW", "ELDERS:VIEW", "CHURCH:VIEW"})
class SearchDoesNotLogQueryTextTest {

    private static final String QUERY = "Grace Hopper 5550101";

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private MemberService memberService;

    @MockitoBean
    private DeaconService deaconService;

    @MockitoBean
    private ElderService elderService;

    @MockitoBean
    private ChurchService churchService;

    @MockitoBean
    private com.mikkytrionze.churchmanagement.churchAdmin.domain.service.SubChurchAdminAssignmentService
            subChurchAdminAssignmentService;

    @Test
    void memberSearchLogsLengthNotText() throws Exception {
        MemberResponse row = MemberResponse.builder().id(1L).firstName("Grace").build();
        when(memberService.searchMembers(eq(QUERY), any(PageRequest.class), isNull()))
                .thenReturn(new PageImpl<>(List.of(row), PageRequest.of(0, 20), 1));

        try (LogCapture logs = new LogCapture(MemberController.class)) {
            mockMvc.perform(get("/api/v1/members/search").param("query", QUERY))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.content[0].id").value(1))
                    .andExpect(jsonPath("$.page.totalElements").value(1));

            String logged = logs.loggedText();
            assertFalse(logged.contains(QUERY), "raw query must not appear in member search logs");
            assertTrue(logged.contains("code points"), "expected the length-only search log line");
        }

        verify(memberService, times(1)).searchMembers(eq(QUERY), any(PageRequest.class), isNull());
    }

    @Test
    void deaconSearchLogsLengthNotText() throws Exception {
        when(deaconService.searchProspectiveDeacons(eq(QUERY), any(PageRequest.class)))
                .thenReturn(new PageImpl<>(List.of(), PageRequest.of(0, 20), 0));

        try (LogCapture controllerLogs = new LogCapture(DeaconController.class);
             LogCapture serviceLogs = new LogCapture(DeaconServiceImpl.class)) {
            mockMvc.perform(get("/api/v1/deacons/search").param("query", QUERY))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.page.totalElements").value(0));

            assertFalse(controllerLogs.loggedText().contains(QUERY),
                    "raw query must not appear in deacon controller logs");
            assertFalse(serviceLogs.loggedText().contains(QUERY),
                    "raw query must not appear in deacon service logs");
        }

        verify(deaconService, times(1)).searchProspectiveDeacons(eq(QUERY), any(PageRequest.class));
    }

    @Test
    void elderSearchLogsLengthNotText() throws Exception {
        when(elderService.searchEligibleMembersForElder(eq(QUERY), any(PageRequest.class)))
                .thenReturn(new PageImpl<>(List.of(), PageRequest.of(0, 20), 0));

        try (LogCapture controllerLogs = new LogCapture(ElderController.class);
             LogCapture serviceLogs = new LogCapture(ElderServiceImpl.class)) {
            mockMvc.perform(get("/api/v1/elders/search").param("query", QUERY))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.page.totalElements").value(0));

            assertFalse(controllerLogs.loggedText().contains(QUERY),
                    "raw query must not appear in elder controller logs");
            assertFalse(serviceLogs.loggedText().contains(QUERY),
                    "raw query must not appear in elder service logs");
        }

        verify(elderService, times(1)).searchEligibleMembersForElder(eq(QUERY), any(PageRequest.class));
    }

    @Test
    void churchSearchLogsLengthNotText() throws Exception {
        ChurchResponse row = ChurchResponse.builder().id(1L).name("Grace Chapel").build();
        when(churchService.getChurches(any(PageRequest.class), eq(QUERY)))
                .thenReturn(new PageImpl<>(List.of(row), PageRequest.of(0, 20), 1));

        try (LogCapture logs = new LogCapture(ChurchController.class)) {
            mockMvc.perform(get("/api/v1/churches").param("search", QUERY))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.content[0].id").value(1));

            assertFalse(logs.loggedText().contains(QUERY),
                    "raw query must not appear in church search logs");
        }

        verify(churchService, times(1)).getChurches(any(PageRequest.class), eq(QUERY));
    }
}
