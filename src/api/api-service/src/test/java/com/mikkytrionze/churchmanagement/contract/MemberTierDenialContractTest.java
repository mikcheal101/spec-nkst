package com.mikkytrionze.churchmanagement.contract;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.mikkytrionze.churchmanagement.TestCacheConfig;
import com.mikkytrionze.churchmanagement.member.support.MemberTierFixtures;
import com.mikkytrionze.churchmanagement.shared.security.TokenRevocationService;
import com.mikkytrionze.infrastructure.jwt.JwtUtil;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

/**
 * T033 regression: a Standard Member never sees communicant-only items.
 * Every communicant-only read returns 403 without data. Fails until the
 * communicant-only access guard lands.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.MOCK, properties = {
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.autoconfigure.exclude=net.ttddyy.observation.boot.autoconfigure.DataSourceObservationAutoConfiguration,org.springframework.boot.actuate.autoconfigure.observation.ObservationAutoConfiguration,org.springframework.boot.actuate.autoconfigure.observation.web.servlet.WebMvcObservationAutoConfiguration,org.springframework.boot.autoconfigure.kafka.KafkaAutoConfiguration,org.springframework.boot.autoconfigure.data.redis.RedisAutoConfiguration,org.springframework.boot.autoconfigure.data.redis.RedisRepositoriesAutoConfiguration"
})
@AutoConfigureMockMvc
@Import(TestCacheConfig.class)
class MemberTierDenialContractTest {

    @MockitoBean TokenRevocationService tokenRevocationService;

    @Autowired MockMvc mockMvc;
    @Autowired JwtUtil jwtUtil;

    @Test
    void standardMember_communicantOnlyAnnouncement_isDeniedWithoutData() throws Exception {
        String standard = MemberTierFixtures.bearer(
                jwtUtil, "standard-1", MemberTierFixtures.standardMemberClaims(1L));

        mockMvc.perform(get("/api/v1/announcements/a-communicant-1")
                        .header("Authorization", standard))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.status").value(403))
                .andExpect(jsonPath("$.error").value("Forbidden"))
                .andExpect(jsonPath("$.code").value("AUTHZ_FORBIDDEN"))
                .andExpect(jsonPath("$.message").value("Access denied"))
                .andExpect(jsonPath("$.details").doesNotExist())
                .andExpect(jsonPath("$.data").doesNotExist())
                .andExpect(header().exists("X-Correlation-ID"));
    }

    @Test
    void standardMember_communicantOnlyContributionAlt_isDeniedWithoutData() throws Exception {
        String standard = MemberTierFixtures.bearer(
                jwtUtil, "standard-1", MemberTierFixtures.standardMemberClaims(1L));

        mockMvc.perform(get("/api/v1/contributions/c-communicant-9")
                        .header("Authorization", standard))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("AUTHZ_FORBIDDEN"))
                .andExpect(jsonPath("$.message").value("Access denied"))
                .andExpect(jsonPath("$.data").doesNotExist())
                .andExpect(header().exists("X-Correlation-ID"));
    }

    @Test
    void standardMember_communicantOnlyContribution_isDeniedWithoutData() throws Exception {
        String standard = MemberTierFixtures.bearer(
                jwtUtil, "standard-1", MemberTierFixtures.standardMemberClaims(1L));

        mockMvc.perform(get("/api/v1/contributions/c-communicant-3")
                        .header("Authorization", standard))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("AUTHZ_FORBIDDEN"))
                .andExpect(jsonPath("$.message").value("Access denied"))
                .andExpect(jsonPath("$.data").doesNotExist())
                .andExpect(header().exists("X-Correlation-ID"));
    }

    @Test
    void guest_targetedAnnouncement_isDeniedWithoutData() throws Exception {
        String guest = MemberTierFixtures.bearer(
                jwtUtil, "guest-1", MemberTierFixtures.guestClaims(1L));

        mockMvc.perform(get("/api/v1/announcements/a-targeted-5")
                        .header("Authorization", guest))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("AUTHZ_FORBIDDEN"))
                .andExpect(jsonPath("$.message").value("Access denied"))
                .andExpect(jsonPath("$.data").doesNotExist())
                .andExpect(header().exists("X-Correlation-ID"));
    }
}
