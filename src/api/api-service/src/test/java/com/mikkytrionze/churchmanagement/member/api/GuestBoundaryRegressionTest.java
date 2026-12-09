package com.mikkytrionze.churchmanagement.member.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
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
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

/**
 * T025 security regression for guest boundaries.
 *
 * <p>Covers self-registration bypass, direct-ID identical 403, and
 * cross-church denial. Fails until Guest creation and tier guards land.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.MOCK, properties = {
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.autoconfigure.exclude=net.ttddyy.observation.boot.autoconfigure.DataSourceObservationAutoConfiguration,org.springframework.boot.actuate.autoconfigure.observation.ObservationAutoConfiguration,org.springframework.boot.actuate.autoconfigure.observation.web.servlet.WebMvcObservationAutoConfiguration,org.springframework.boot.autoconfigure.kafka.KafkaAutoConfiguration,org.springframework.boot.autoconfigure.data.redis.RedisAutoConfiguration,org.springframework.boot.autoconfigure.data.redis.RedisRepositoriesAutoConfiguration"
})
@AutoConfigureMockMvc
@Import(TestCacheConfig.class)
class GuestBoundaryRegressionTest {

    private static final String GUEST_CREATE_URL = "/api/v1/members/guests";

    @MockitoBean TokenRevocationService tokenRevocationService;

    @Autowired MockMvc mockMvc;
    @Autowired JwtUtil jwtUtil;

    @Test
    void selfRegistrationBypass_unauthenticatedGuestCreate_isRejectedFailClosed() throws Exception {
        mockMvc.perform(post(GUEST_CREATE_URL)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(MemberTierFixtures.guestCreateBody(
                                "+2348010000001", "Self", "Signup", 1L)))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("AUTH_UNAUTHORIZED"))
                .andExpect(jsonPath("$.data").doesNotExist());
    }

    @Test
    void selfRegistrationBypass_authenticatedWithoutStaffRole_isDeniedIdentical403() throws Exception {
        String guest = MemberTierFixtures.bearer(
                jwtUtil, "guest-self", MemberTierFixtures.guestClaims(1L));

        mockMvc.perform(post(GUEST_CREATE_URL)
                        .header("Authorization", guest)
                        .header("X-Correlation-ID", MemberTierFixtures.correlationId())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(MemberTierFixtures.guestCreateBody(
                                "+2348010000002", "Self", "Signup", 1L)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.status").value(403))
                .andExpect(jsonPath("$.error").value("Forbidden"))
                .andExpect(jsonPath("$.code").value("AUTHZ_FORBIDDEN"))
                .andExpect(jsonPath("$.message").value("Access denied"))
                .andExpect(jsonPath("$.details").doesNotExist())
                .andExpect(header().exists("X-Correlation-ID"));
    }

    @Test
    void directIdAccess_deniedAndNonexistentShareIdentical403() throws Exception {
        String guest = MemberTierFixtures.bearer(
                jwtUtil, "guest-a", MemberTierFixtures.guestClaims(1L));

        MvcResult denied = mockMvc.perform(get("/api/v1/contributions/c-77")
                        .header("Authorization", guest))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("AUTHZ_FORBIDDEN"))
                .andExpect(jsonPath("$.message").value("Access denied"))
                .andExpect(jsonPath("$.details").doesNotExist())
                .andReturn();

        MvcResult missing = mockMvc.perform(get("/api/v1/contributions/c-404-no-such-contribution")
                        .header("Authorization", guest))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("AUTHZ_FORBIDDEN"))
                .andExpect(jsonPath("$.message").value("Access denied"))
                .andExpect(jsonPath("$.details").doesNotExist())
                .andReturn();

        assertThat(normalize(denied.getResponse().getContentAsString()))
                .as("denied and nonexistent resources share one identical denial body")
                .isEqualTo(normalize(missing.getResponse().getContentAsString()));
        assertThat(denied.getResponse().getHeader("X-Correlation-ID")).isNotBlank();
        assertThat(missing.getResponse().getHeader("X-Correlation-ID")).isNotBlank();
    }

    @Test
    void crossChurchDenial_guestOfChurchASeesNoChurchBData() throws Exception {
        String guestA = MemberTierFixtures.bearer(
                jwtUtil, "guest-a", MemberTierFixtures.guestClaims(1L));

        String body = mockMvc.perform(get("/api/v1/contributions/c-77")
                        .header("Authorization", guestA)
                        .header("churchId", "2"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.status").value(403))
                .andExpect(jsonPath("$.error").value("Forbidden"))
                .andExpect(jsonPath("$.code").value("AUTHZ_FORBIDDEN"))
                .andExpect(jsonPath("$.message").value("Access denied"))
                .andReturn().getResponse().getContentAsString();

        assertThat(body)
                .as("cross-church denial discloses zero church B data")
                .doesNotContain("church-b-secret");
    }

    private String normalize(String json) {
        return json.replaceAll("\"timestamp\":\"[^\"]*\"", "\"timestamp\":\"\"")
                .replaceAll("\"path\":\"[^\"]*\"", "\"path\":\"\"")
                .replaceAll("\"correlationId\":\"[^\"]*\"", "\"correlationId\":\"\"");
    }
}
