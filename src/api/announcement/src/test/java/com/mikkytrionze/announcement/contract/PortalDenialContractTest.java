package com.mikkytrionze.announcement.contract;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.mikkytrionze.announcement.TestInfraConfig;
import com.mikkytrionze.announcement.domain.service.AnnouncementService;
import com.mikkytrionze.announcement.support.RolePrincipals;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

/** Portal gate: plain members receive 403 on list with zero state change and zero data leak. */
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
    void plainBaptisedListIsForbiddenWithoutSideEffects() throws Exception {
        assertListDenied(RolePrincipals.plainBaptised());
    }

    @Test
    void plainNonBaptisedListIsForbiddenWithoutSideEffects() throws Exception {
        assertListDenied(RolePrincipals.plainNonBaptised());
    }

    private void assertListDenied(Authentication principal) throws Exception {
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
}
