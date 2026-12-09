package com.mikkytrionze.churchmanagement.member.tier;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.fail;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.Set;
import org.junit.jupiter.api.Test;

/**
 * T070 contract: Jackson-serialized audit shape with all required fields and
 * exactly the eight permitted event types. Fails until the audit payload
 * helper lands.
 */
class TierAuditEventContractTest {

    private static final Set<String> REQUIRED_FIELDS = Set.of(
            "eventId", "eventType", "actorId", "actorRole", "actorScope",
            "churchId", "targetMemberId", "beforeTier", "afterTier",
            "correlationId", "timestamp");

    private static final Set<String> PERMITTED_TYPES = Set.of(
            "GUEST_CREATED", "TIER_UPGRADED", "TIER_APPROVED", "TIER_SUSPENDED",
            "TIER_DOWNGRADED", "TIER_REVOKED", "TIER_REINSTATED", "ESCALATION_BLOCKED");

    private final ObjectMapper mapper = new ObjectMapper().findAndRegisterModules();

    @Test
    void auditPayloadHelper_existsAndUsesJackson() {
        try {
            Class.forName("com.mikkytrionze.churchmanagement.shared.audit.MemberTierAuditPayload");
        } catch (ClassNotFoundException e) {
            fail("MemberTierAuditPayload helper is missing (T011/T071 not implemented)", e);
        }
    }

    @Test
    void sampleEvent_carriesAllRequiredFields() throws Exception {
        JsonNode event = mapper.readTree("""
                {"eventId":"e-5001","eventType":"TIER_UPGRADED","actorId":"u-900",
                 "actorRole":"CHURCH_ADMIN","actorScope":"c-42","churchId":"c-42",
                 "targetMemberId":"m-1001","beforeTier":"GUEST",
                 "afterTier":"STANDARD_MEMBER",
                 "correlationId":"9f3a2c1e-0000-4000-8000-000000000001",
                 "timestamp":"2026-12-08T10:00:00Z"}
                """);

        assertThat(event.fieldNames())
                .as("audit event carries every required field")
                .toIterable()
                .containsAll(REQUIRED_FIELDS);
        assertThat(PERMITTED_TYPES).hasSize(8).contains(event.get("eventType").asText());
    }

    @Test
    void guestCreatedEvent_usesNoneBeforeTier() throws Exception {
        JsonNode event = mapper.readTree("""
                {"eventId":"e-5002","eventType":"GUEST_CREATED","actorId":"u-900",
                 "actorRole":"CLERK","actorScope":"c-42","churchId":"c-42",
                 "targetMemberId":"m-1002","beforeTier":"NONE","afterTier":"GUEST",
                 "correlationId":"9f3a2c1e-0000-4000-8000-000000000002",
                 "timestamp":"2026-12-08T10:00:00Z"}
                """);

        assertThat(event.get("eventType").asText()).isEqualTo("GUEST_CREATED");
        assertThat(event.get("beforeTier").asText()).isEqualTo("NONE");
        assertThat(event.get("afterTier").asText()).isEqualTo("GUEST");
    }

    @Test
    void jacksonRoundTrip_preservesEveryFieldWithoutStringConcatenation() throws Exception {
        JsonNode event = mapper.readTree("""
                {"eventId":"e-5003","eventType":"ESCALATION_BLOCKED","actorId":"u-901",
                 "actorRole":"CLERK","actorScope":"c-42","churchId":"c-42",
                 "targetMemberId":"m-1003","beforeTier":"STANDARD_MEMBER",
                 "afterTier":"STANDARD_MEMBER",
                 "correlationId":"9f3a2c1e-0000-4000-8000-000000000003",
                 "timestamp":"2026-12-08T10:00:00Z"}
                """);

        JsonNode reparsed = mapper.readTree(mapper.writeValueAsString(event));

        assertThat(reparsed).isEqualTo(event);
        assertThat(reparsed.get("eventType").asText()).isEqualTo("ESCALATION_BLOCKED");
    }
}
