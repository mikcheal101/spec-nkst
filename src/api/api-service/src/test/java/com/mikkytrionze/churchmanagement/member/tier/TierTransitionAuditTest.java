package com.mikkytrionze.churchmanagement.member.tier;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.mikkytrionze.churchmanagement.TestCacheConfig;
import com.mikkytrionze.churchmanagement.member.domain.model.MemberProfile;
import com.mikkytrionze.churchmanagement.member.domain.repository.MemberProfileRepository;
import com.mikkytrionze.churchmanagement.member.support.MemberTierFixtures;
import com.mikkytrionze.churchmanagement.shared.audit.AuditLogEntity;
import com.mikkytrionze.churchmanagement.shared.audit.AuditLogRepository;
import com.mikkytrionze.churchmanagement.shared.security.TokenRevocationService;
import com.mikkytrionze.infrastructure.jwt.JwtUtil;
import java.util.Optional;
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
 * T074 per-edge audit: each completed edge writes exactly one audit event
 * with before-tier and after-tier as enum strings plus outcome. Fails until
 * the per-edge audit emitter lands.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.MOCK, properties = {
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.autoconfigure.exclude=net.ttddyy.observation.boot.autoconfigure.DataSourceObservationAutoConfiguration,org.springframework.boot.actuate.autoconfigure.observation.ObservationAutoConfiguration,org.springframework.boot.actuate.autoconfigure.observation.web.servlet.WebMvcObservationAutoConfiguration,org.springframework.boot.autoconfigure.kafka.KafkaAutoConfiguration,org.springframework.boot.autoconfigure.data.redis.RedisAutoConfiguration,org.springframework.boot.autoconfigure.data.redis.RedisRepositoriesAutoConfiguration",
        "tier.fixtures.isolation=020"
})
@AutoConfigureMockMvc
@Import(TestCacheConfig.class)
class TierTransitionAuditTest {

    private static final String TRANSITIONS_URL = "/api/v1/members/tier/transitions";

    @MockitoBean TokenRevocationService tokenRevocationService;
    @MockitoBean MemberProfileRepository profileRepository;

    @Autowired MockMvc mockMvc;
    @Autowired JwtUtil jwtUtil;
    @Autowired AuditLogRepository auditLogRepository;
    @Autowired JdbcTemplate jdbcTemplate;

    @BeforeEach
    void seedTierRows() {
        MemberTierFixtures.seedTierData(jdbcTemplate);
    }

    /** Complete server-side profile for one upgrade target. */
    private static MemberProfile completeProfile(long memberId) {
        MemberProfile profile = new MemberProfile();
        profile.setMemberId(memberId);
        profile.setCompletionFlag(true);
        return profile;
    }

    @Test
    void forwardEdges_eachWriteExactlyOneAuditEventWithEnumStringTiers() throws Exception {
        // Server flag is authoritative; evidence alone never passes.
        when(profileRepository.findByMemberId(7001L)).thenReturn(Optional.of(completeProfile(7001L)));

        assertSingleAuditFor(7001L, "UPGRADE_TO_STANDARD", 0L,
                "{\"onboardingComplete\":true}", "GUEST", "STANDARD_MEMBER", "TIER_UPGRADED");
        assertSingleAuditFor(7002L, "APPROVE_TO_VERIFIED", 1L,
                "{\"baptism\":{\"status\":\"APPROVED\"},\"communicant\":{\"status\":\"APPROVED\"}}",
                "STANDARD_MEMBER", "VERIFIED_COMMUNICANT", "TIER_APPROVED");
    }

    @Test
    void controlEdges_eachWriteExactlyOneAuditEventWithOutcome() throws Exception {
        assertSingleAuditFor(7003L, "SUSPEND", 2L, "{\"reason\":\"Policy violation\"}",
                "VERIFIED_COMMUNICANT", "VERIFIED_COMMUNICANT", "TIER_SUSPENDED");
        assertSingleAuditFor(7004L, "DOWNGRADE", 2L, "{\"reason\":\"Evidence lapsed\"}",
                "VERIFIED_COMMUNICANT", "STANDARD_MEMBER", "TIER_DOWNGRADED");
        assertSingleAuditFor(7005L, "REVOKE", 2L, "{\"reason\":\"Account closed\"}",
                "STANDARD_MEMBER", "NONE", "TIER_REVOKED");
    }

    private void assertSingleAuditFor(long targetMemberId, String operation, long version, String evidence,
            String beforeTier, String afterTier, String action) throws Exception {
        String admin = MemberTierFixtures.bearer(
                jwtUtil, "admin-audit", MemberTierFixtures.adminClaims(1L));
        String correlationId = "edge-" + UUID.randomUUID();

        mockMvc.perform(post(TRANSITIONS_URL)
                        .header("Authorization", admin)
                        .header("X-Correlation-ID", correlationId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(MemberTierFixtures.transitionBody(
                                targetMemberId, 1L, operation, version, evidence)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.beforeTier").value(beforeTier))
                .andExpect(jsonPath("$.afterTier").value(afterTier))
                .andExpect(jsonPath("$.correlationId").value(correlationId));

        Page<AuditLogEntity> page = auditLogRepository.search(
                action, null, null, "MEMBER_TIER", correlationId, PageRequest.of(0, 10));

        assertThat(page.getTotalElements())
                .as("one %s transition writes exactly one audit event", operation)
                .isEqualTo(1);
        AuditLogEntity event = page.getContent().get(0);
        assertThat(event.getBeforeJson()).contains(beforeTier);
        assertThat(event.getAfterJson()).contains(afterTier);
        assertThat(event.getOutcome()).isEqualTo("SUCCESS");
    }
}
