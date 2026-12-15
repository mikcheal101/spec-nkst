package com.mikkytrionze.churchmanagement.member.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.mikkytrionze.churchmanagement.TestCacheConfig;
import com.mikkytrionze.churchmanagement.member.support.MemberTierFixtures;
import com.mikkytrionze.churchmanagement.shared.security.TokenRevocationService;
import com.mikkytrionze.infrastructure.jwt.JwtUtil;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

/**
 * T044 (US5): queue-view audit event carries the full field set.
 *
 * <p>Covers spec.md US5 scenario 4 and FR-019 (each queue-view event MUST
 * include actor identifier, role and scope, church identifier, query filter
 * context, and correlation identifier, and MUST hold no secrets). A clerk
 * opens the church-scoped review queue with a state filter and an explicit
 * correlation identifier; the ledger must then hold exactly one new
 * {@code queue_view} event with the full field set and no secrets.
 *
 * <p>Expected state: FAILS until T047 persists the queue-view audit event
 * (the controller currently only logs {@code verification.queue_view}).
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.MOCK, properties = {
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.autoconfigure.exclude=net.ttddyy.observation.boot.autoconfigure.DataSourceObservationAutoConfiguration,org.springframework.boot.actuate.autoconfigure.observation.ObservationAutoConfiguration,org.springframework.boot.actuate.autoconfigure.observation.web.servlet.WebMvcObservationAutoConfiguration,org.springframework.boot.autoconfigure.kafka.KafkaAutoConfiguration,org.springframework.boot.autoconfigure.data.redis.RedisAutoConfiguration,org.springframework.boot.autoconfigure.data.redis.RedisRepositoriesAutoConfiguration",
        "tier.fixtures.isolation=026-t044"
})
@AutoConfigureMockMvc
@Import(TestCacheConfig.class)
class VerificationReviewQueueViewAuditIT {

    private static final String QUEUE_URL = "/api/v1/churches/1/verifications";
    private static final String STATE_FILTER = "pending_verification";
    private static final String EVENT_TYPE = "queue_view";
    private static final String CLERK_ROLE = "ROLE_CLERK";

    @MockitoBean TokenRevocationService tokenRevocationService;

    @Autowired MockMvc mockMvc;
    @Autowired JwtUtil jwtUtil;
    @Autowired JdbcTemplate jdbcTemplate;

    @BeforeEach
    void seedTierRows() {
        MemberTierFixtures.seedTierData(jdbcTemplate);
    }

    @Test
    void clerkOpensQueueAppendsSingleFullFieldQueueViewEvent() throws Exception {
        String clerk = MemberTierFixtures.bearer(
                jwtUtil, "clerk-a", MemberTierFixtures.clerkClaims(1L));
        long expectedActor = MemberTierFixtures.uidFor("clerk-a");
        String correlationId = UUID.randomUUID().toString();
        long before = queueViewCount();

        mockMvc.perform(get(QUEUE_URL)
                        .param("state", STATE_FILTER)
                        .param("size", "20")
                        .header("Authorization", clerk)
                        .header("X-Correlation-ID", correlationId)
                        .contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items").isArray())
                .andExpect(jsonPath("$.total").isNumber());

        assertThat(queueViewCount())
                .as("one queue open must append exactly one queue_view ledger event")
                .isEqualTo(before + 1);

        Map<String, Object> event = latestQueueView();
        assertThat(String.valueOf(event.get("event_type")))
                .as("ledger event must be typed queue_view")
                .isEqualTo(EVENT_TYPE);
        assertThat(toLong(event.get("actor_id")))
                .as("queue-view event must carry the clerk actor identifier")
                .isEqualTo(expectedActor);
        assertThat(toLong(event.get("church_id")))
                .as("queue-view event must carry the scoped church identifier")
                .isEqualTo(1L);
        assertThat(event.get("event_at"))
                .as("queue-view event must carry a write timestamp")
                .isNotNull();

        String flat = flatten(event);
        assertThat(flat)
                .as("queue-view event must carry the actor role")
                .contains(CLERK_ROLE);
        assertThat(flat)
                .as("queue-view event must carry the role scope (church 1)")
                .contains("1");
        assertThat(flat)
                .as("queue-view event must carry the query filter context")
                .contains(STATE_FILTER);
        assertThat(flat)
                .as("queue-view event must carry the caller correlation identifier")
                .contains(correlationId);

        assertThat(flat.toLowerCase())
                .as("queue-view event must hold no secrets")
                .doesNotContain("password")
                .doesNotContain("secret")
                .doesNotContain("bearer")
                .doesNotContain("authorization");
        assertThat(flat)
                .as("queue-view event must not embed the caller JWT")
                .doesNotContain("eyJ");
    }

    private long queueViewCount() {
        Long count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM member_audit_events WHERE event_type = ?",
                Long.class, EVENT_TYPE);
        return count == null ? 0 : count;
    }

    private Map<String, Object> latestQueueView() {
        List<Map<String, Object>> rows = jdbcTemplate.queryForList(
                "SELECT * FROM member_audit_events WHERE event_type = ?"
                        + " ORDER BY id DESC LIMIT 1",
                EVENT_TYPE);
        assertThat(rows)
                .as("ledger must hold the queue_view event after the queue open")
                .hasSize(1);
        Map<String, Object> lowered = new HashMap<>();
        rows.get(0).forEach((key, value) -> lowered.put(key.toLowerCase(), value));
        return lowered;
    }

    private String flatten(Map<String, Object> row) {
        StringBuilder flat = new StringBuilder();
        row.forEach((key, value) -> flat.append(key).append('=')
                .append(value).append(';'));
        return flat.toString();
    }

    private Long toLong(Object value) {
        if (value == null) {
            return null;
        }
        if (value instanceof Number number) {
            return number.longValue();
        }
        return Long.valueOf(String.valueOf(value).trim());
    }
}
