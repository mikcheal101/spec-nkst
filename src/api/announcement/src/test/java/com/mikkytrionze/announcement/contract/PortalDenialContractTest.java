package com.mikkytrionze.announcement.contract;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.mikkytrionze.announcement.TestInfraConfig;
import com.mikkytrionze.announcement.domain.service.AnnouncementService;
import com.mikkytrionze.announcement.support.RolePrincipals;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.Page;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

/**
 * Portal gate: a member account reaches the scoped list read (the service
 * owns church scope, tier, audience, and per-item roles), while a non-member
 * without an announcement grant stays 403 with zero state change and zero
 * data leak. The count read keeps its permission gate.
 */
@SpringBootTest(properties = {
        "spring.autoconfigure.exclude=net.ttddyy.observation.boot.autoconfigure.DataSourceObservationAutoConfiguration,"
                + "org.springframework.boot.autoconfigure.data.redis.RedisAutoConfiguration,"
                + "org.springframework.boot.autoconfigure.data.redis.RedisRepositoriesAutoConfiguration,"
                + "org.springframework.boot.autoconfigure.kafka.KafkaAutoConfiguration,"
                + "org.springframework.boot.actuate.autoconfigure.observation.ObservationAutoConfiguration,"
                + "org.springframework.boot.actuate.autoconfigure.observation.web.servlet.WebMvcObservationAutoConfiguration"
})
@AutoConfigureMockMvc(addFilters = false)
@Import(TestInfraConfig.class)
class PortalDenialContractTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private AnnouncementService announcementService;

    @Test
    void plainBaptisedListIsAllowedForMemberRead() throws Exception {
        assertListAllowed(RolePrincipals.plainBaptised());
    }

    @Test
    void plainNonBaptisedListIsAllowedForMemberRead() throws Exception {
        assertListAllowed(RolePrincipals.plainNonBaptised());
    }

    private void assertListAllowed(Authentication principal) throws Exception {
        when(announcementService.fetchAnnouncements(any(), any())).thenReturn(Page.empty());
        SecurityContextHolder.getContext().setAuthentication(principal);
        try {
            mockMvc.perform(get("/api/v1/announcements"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.content").isArray());
        } finally {
            SecurityContextHolder.clearContext();
        }
        verify(announcementService).fetchAnnouncements(any(), any());
    }

    @Test
    void nonMemberWithoutGrantIsForbiddenWithoutSideEffects() throws Exception {
        Authentication principal = new UsernamePasswordAuthenticationToken("treasurer", "n",
                List.of(new SimpleGrantedAuthority("ROLE_TREASURER")));
        SecurityContextHolder.getContext().setAuthentication(principal);
        try {
            mockMvc.perform(get("/api/v1/announcements"))
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.code").value("AUTHZ_FORBIDDEN"))
                    .andExpect(jsonPath("$.message").value("Access denied"))
                    .andExpect(jsonPath("$.details").doesNotExist())
                    .andExpect(jsonPath("$.content").doesNotExist());
        } finally {
            SecurityContextHolder.clearContext();
        }
        verify(announcementService, never()).fetchAnnouncements(any(), any());
    }

    @Test
    void plainMemberCountReadStaysForbidden() throws Exception {
        SecurityContextHolder.getContext().setAuthentication(RolePrincipals.plainBaptised());
        try {
            mockMvc.perform(get("/api/v1/announcements/count"))
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.code").value("AUTHZ_FORBIDDEN"));
        } finally {
            SecurityContextHolder.clearContext();
        }
        verify(announcementService, never()).countVisible(any());
    }
}
