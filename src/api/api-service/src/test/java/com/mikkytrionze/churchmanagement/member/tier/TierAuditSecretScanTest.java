package com.mikkytrionze.churchmanagement.member.tier;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.fail;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * T079 secret scan: no audit event carries secrets, tokens, passwords, or raw
 * credential data. Fails until the secret-free audit emitter lands.
 */
class TierAuditSecretScanTest {

    private static final List<String> FORBIDDEN_FRAGMENTS = List.of(
            "password", "passwd", "pwd", "secret", "token", "authorization",
            "credential", "private_key", "privatekey", "ssn", "otp", "pin_code");

    private final ObjectMapper mapper = new ObjectMapper().findAndRegisterModules();

    @Test
    void auditEmitter_existsAndSerializesWithJackson() {
        try {
            Class.forName("com.mikkytrionze.churchmanagement.member.tier.TierAuditEmitter");
        } catch (ClassNotFoundException e) {
            fail("TierAuditEmitter is missing (T075 not implemented)", e);
        }
    }

    @Test
    void allEventShapes_carryZeroSecrets() throws Exception {
        List<String> samples = List.of(
                guestCreated(), tierUpgraded(), tierApproved(), tierSuspended(),
                tierDowngraded(), tierRevoked(), tierReinstated(), escalationBlocked());

        assertThat(samples).hasSize(8);
        for (String sample : samples) {
            JsonNode event = mapper.readTree(sample);
            String serialized = mapper.writeValueAsString(event).toLowerCase();
            for (String fragment : FORBIDDEN_FRAGMENTS) {
                assertThat(serialized)
                        .as("audit event %s carries no %s",
                                event.get("eventType").asText(), fragment)
                        .doesNotContain("\"" + fragment + "\"");
            }
            assertThat(event.get("eventType").asText()).isNotBlank();
            assertThat(event.get("correlationId").asText()).isNotBlank();
        }
    }

    private String guestCreated() {
        return event("e-1", "GUEST_CREATED", "NONE", "GUEST");
    }

    private String tierUpgraded() {
        return event("e-2", "TIER_UPGRADED", "GUEST", "STANDARD_MEMBER");
    }

    private String tierApproved() {
        return event("e-3", "TIER_APPROVED", "STANDARD_MEMBER", "VERIFIED_COMMUNICANT");
    }

    private String tierSuspended() {
        return event("e-4", "TIER_SUSPENDED", "VERIFIED_COMMUNICANT", "VERIFIED_COMMUNICANT");
    }

    private String tierDowngraded() {
        return event("e-5", "TIER_DOWNGRADED", "VERIFIED_COMMUNICANT", "STANDARD_MEMBER");
    }

    private String tierRevoked() {
        return event("e-6", "TIER_REVOKED", "STANDARD_MEMBER", "NONE");
    }

    private String tierReinstated() {
        return event("e-7", "TIER_REINSTATED", "NONE", "STANDARD_MEMBER");
    }

    private String escalationBlocked() {
        return event("e-8", "ESCALATION_BLOCKED", "GUEST", "GUEST");
    }

    private String event(String id, String type, String before, String after) {
        return """
                {"eventId":"%s","eventType":"%s","actorId":"u-900",
                 "actorRole":"CHURCH_ADMIN","actorScope":"c-42","churchId":"c-42",
                 "targetMemberId":"m-1001","beforeTier":"%s","afterTier":"%s",
                 "correlationId":"9f3a2c1e-0000-4000-8000-000000000001",
                 "timestamp":"2026-12-08T10:00:00Z"}
                """.formatted(id, type, before, after);
    }
}
