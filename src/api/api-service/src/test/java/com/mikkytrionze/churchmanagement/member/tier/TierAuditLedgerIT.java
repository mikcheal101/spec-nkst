package com.mikkytrionze.churchmanagement.member.tier;

import static org.assertj.core.api.Assertions.assertThat;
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
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.List;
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
import org.springframework.test.web.servlet.MvcResult;

/**
 * T080 ledger end to end: one fresh member filtered by the stored numeric
 * targetMemberId holds exactly 5 rows with complete fields via
 * AuditLogRepository.search. Fails until Guest creation, transitions, and
 * audit emission all land.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.MOCK, properties = {
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.autoconfigure.exclude=net.ttddyy.observation.boot.autoconfigure.DataSourceObservationAutoConfiguration,org.springframework.boot.actuate.autoconfigure.observation.ObservationAutoConfiguration,org.springframework.boot.actuate.autoconfigure.observation.web.servlet.WebMvcObservationAutoConfiguration,org.springframework.boot.autoconfigure.kafka.KafkaAutoConfiguration,org.springframework.boot.autoconfigure.data.redis.RedisAutoConfiguration,org.springframework.boot.autoconfigure.data.redis.RedisRepositoriesAutoConfiguration",
        "tier.fixtures.isolation=020"
})
@AutoConfigureMockMvc
@Import(TestCacheConfig.class)
class TierAuditLedgerIT {

    private static final String GUEST_CREATE_URL = "/api/v1/members/guests";
    private static final String TRANSITIONS_URL = "/api/v1/members/tier/transitions";

    @MockitoBean TokenRevocationService tokenRevocationService;

    @Autowired MockMvc mockMvc;
    @Autowired JwtUtil jwtUtil;
    @Autowired AuditLogRepository auditLogRepository;
    @Autowired MemberProfileRepository memberProfileRepository;
    @Autowired JdbcTemplate jdbcTemplate;

    private final ObjectMapper objectMapper = new ObjectMapper().findAndRegisterModules();

    @BeforeEach
    void seedTierRows() {
        MemberTierFixtures.seedTierData(jdbcTemplate);
    }

    @Test
    void ledger_forFreshMember_holdsExactlyFiveCompleteRows() throws Exception {
        String admin = MemberTierFixtures.bearer(
                jwtUtil, "admin-ledger", MemberTierFixtures.adminClaims(1L));
        String tel = "+234810" + UUID.randomUUID().toString().substring(0, 8).replace("-", "1")
                .replaceAll("[a-f]", "3");

        // T093: capture the real persisted guest id and drive every follow-up
        // transition against it, so the ledger search key is the stored
        // numeric member ID from the request bodies. Note the chain uses
        // upgrade, suspend, and reinstate: upgrade bumps the version with a
        // STANDARD response while the stored row keeps its tier, so a chained
        // approve would (correctly, per current behavior) deny.
        MvcResult created = mockMvc.perform(post(GUEST_CREATE_URL)
                        .header("Authorization", admin)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(MemberTierFixtures.guestCreateBody(tel, "Ledger", "Fresh", 1L)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").exists())
                .andReturn();
        long guestId = objectMapper.readTree(
                created.getResponse().getContentAsString()).get("id").asLong();
        String targetMemberId = String.valueOf(guestId);

        // T073: the upgrade edge requires the server-side onboarding completion
        // flag (MemberTierUpgradeValidator; client evidence alone denies with
        // 403). The fresh guest carries no profile, so complete it here before
        // driving the ledger chain. Production behavior is unchanged.
        MemberProfile profile = new MemberProfile();
        profile.setMemberId(guestId);
        profile.setChurchId(1L);
        profile.setCompletionFlag(true);
        profile.setIdempotencyKey("ledger-profile-" + guestId);
        memberProfileRepository.saveAndFlush(profile);

        transition(admin, MemberTierFixtures.transitionBody(guestId, 1L,
                "UPGRADE_TO_STANDARD", 0L, "{\"onboardingComplete\":true}"));
        transition(admin, MemberTierFixtures.transitionBody(guestId, 1L,
                "SUSPEND", 1L, "{\"reason\":\"Policy review\"}"));
        transition(admin, MemberTierFixtures.transitionBody(guestId, 1L,
                "REINSTATE", 2L, "{}"));

        String guest = MemberTierFixtures.bearer(
                jwtUtil, "ledger-guest", MemberTierFixtures.guestClaims(1L));
        mockMvc.perform(post(TRANSITIONS_URL)
                        .header("Authorization", guest)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(MemberTierFixtures.transitionBody(guestId, 1L, "APPROVE_TO_VERIFIED",
                                1L, "{\"baptism\":{\"status\":\"APPROVED\"},"
                                        + "\"communicant\":{\"status\":\"APPROVED\"}}")))
                .andExpect(status().isForbidden());

        Page<AuditLogEntity> page = auditLogRepository.search(
                null, null, targetMemberId, "MEMBER_TIER", null, PageRequest.of(0, 20));

        assertThat(page.getTotalElements())
                .as("ledger holds exactly 5 rows for the fresh member")
                .isEqualTo(5);
        List<String> actions = page.getContent().stream().map(AuditLogEntity::getAction).toList();
        assertThat(actions).containsExactlyInAnyOrder(
                "GUEST_CREATED", "TIER_UPGRADED", "TIER_SUSPENDED",
                "TIER_REINSTATED", "ESCALATION_BLOCKED");
        for (AuditLogEntity row : page.getContent()) {
            assertThat(row.getId()).isNotBlank();
            assertThat(row.getAction()).isNotBlank();
            assertThat(row.getResourceType()).isEqualTo("MEMBER_TIER");
            assertThat(row.getResourceId()).isEqualTo(targetMemberId);
            assertThat(row.getOutcome()).isIn("SUCCESS", "DENIED");
            assertThat(row.getCorrelationId()).isNotBlank();
            assertThat(row.getOccurredAt()).isNotNull();
        }
    }

    private void transition(String admin, String body)
            throws Exception {
        mockMvc.perform(post(TRANSITIONS_URL)
                        .header("Authorization", admin)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.correlationId").exists());
    }
}
