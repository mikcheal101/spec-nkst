package com.mikkytrionze.churchmanagement.shared.audit;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

/**
 * Covers {@link MemberTierAuditPayload} serialization through the approved
 * Jackson serializer with field round-tripping.
 */
class MemberTierAuditPayloadBranchTest {

    @Test
    void serializesWithoutSecrets() {
        MemberTierAuditPayload payload = MemberTierAuditPayload.builder().eventId("evt-1")
                .eventType("TIER_UPGRADED").actorId("2").actorRole("CLERK").actorScope("7")
                .churchId("7").targetMemberId("5").beforeTier("GUEST").afterTier("STANDARD_MEMBER")
                .correlationId("corr-1").build();

        String json = payload.toJson();

        assertThat(json).contains("TIER_UPGRADED");
        assertThat(json).contains("STANDARD_MEMBER");
        assertThat(json).contains("corr-1");
        assertThat(json).doesNotContain("password");
        assertThat(json).doesNotContain("token");
    }

    @Test
    void builderRoundTrips() {
        MemberTierAuditPayload payload = new MemberTierAuditPayload();
        payload.setEventId("evt-2");
        payload.setEventType("ESCALATION_BLOCKED");

        MemberTierAuditPayload copy = payload.toBuilder().build();

        assertThat(copy.getEventId()).isEqualTo("evt-2");
        assertThat(copy.getEventType()).isEqualTo("ESCALATION_BLOCKED");
        assertThat(copy).isEqualTo(payload);
        assertThat(copy.toString()).contains("evt-2");
    }
}
