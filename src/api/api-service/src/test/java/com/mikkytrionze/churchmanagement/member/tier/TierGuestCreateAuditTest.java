package com.mikkytrionze.churchmanagement.member.tier;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.mikkytrionze.churchmanagement.TestCacheConfig;
import com.mikkytrionze.churchmanagement.member.support.MemberTierFixtures;
import com.mikkytrionze.churchmanagement.shared.audit.AuditLogEntity;
import com.mikkytrionze.churchmanagement.shared.audit.AuditLogRepository;
import com.mikkytrionze.churchmanagement.shared.security.TokenRevocationService;
import com.mikkytrionze.infrastructure.jwt.JwtUtil;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

/**
 * T072 emission: each Guest creation writes exactly one audit event with
 * resourceType MEMBER_TIER and action GUEST_CREATED. Fails until the
 * Guest-creation audit emission lands.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.MOCK, properties = {
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.autoconfigure.exclude=net.ttddyy.observation.boot.autoconfigure.DataSourceObservationAutoConfiguration,org.springframework.boot.actuate.autoconfigure.observation.ObservationAutoConfiguration,org.springframework.boot.actuate.autoconfigure.observation.web.servlet.WebMvcObservationAutoConfiguration,org.springframework.boot.autoconfigure.kafka.KafkaAutoConfiguration,org.springframework.boot.autoconfigure.data.redis.RedisAutoConfiguration,org.springframework.boot.autoconfigure.data.redis.RedisRepositoriesAutoConfiguration",
        "tier.fixtures.isolation=020"
})
@AutoConfigureMockMvc
@Import(TestCacheConfig.class)
class TierGuestCreateAuditTest {

    private static final String GUEST_CREATE_URL = "/api/v1/members/guests";

    @MockitoBean TokenRevocationService tokenRevocationService;

    @Autowired MockMvc mockMvc;
    @Autowired JwtUtil jwtUtil;
    @Autowired AuditLogRepository auditLogRepository;
    @Autowired JdbcTemplate jdbcTemplate;

    @BeforeEach
    void seedTierRows() {
        MemberTierFixtures.seedTierData(jdbcTemplate);
    }

    @Test
    void guestCreate_writesExactlyOneGuestCreatedAuditEvent() throws Exception {
        String admin = MemberTierFixtures.bearer(
                jwtUtil, "admin-gc", MemberTierFixtures.adminClaims(1L));
        String correlationId = "gc-" + UUID.randomUUID();
        String tel = "+234809" + UUID.randomUUID().toString().substring(0, 8).replace("-", "0")
                .replaceAll("[a-f]", "2");

        mockMvc.perform(post(GUEST_CREATE_URL)
                        .header("Authorization", admin)
                        .header("X-Correlation-ID", correlationId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(MemberTierFixtures.guestCreateBody(tel, "Guest", "SevenTwo", 1L)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.tier").value("GUEST"))
                .andExpect(header().string("X-Correlation-ID", correlationId));

        Page<AuditLogEntity> page = auditLogRepository.search(
                "GUEST_CREATED", null, null, "MEMBER_TIER", correlationId, PageRequest.of(0, 10));

        assertThat(page.getTotalElements())
                .as("one Guest creation writes exactly one audit event")
                .isEqualTo(1);
        AuditLogEntity event = page.getContent().get(0);
        assertThat(event.getResourceType()).isEqualTo("MEMBER_TIER");
        assertThat(event.getAction()).isEqualTo("GUEST_CREATED");
        assertThat(event.getCorrelationId()).isEqualTo(correlationId);
        assertThat(event.getActorUserId()).isNotNull();
        assertThat(event.getOutcome()).isEqualTo("SUCCESS");
    }
}
