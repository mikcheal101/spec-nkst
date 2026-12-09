package com.mikkytrionze.churchmanagement.member.tier;

import static org.assertj.core.api.Assertions.assertThat;

import com.mikkytrionze.churchmanagement.shared.audit.MemberTierAuditPayload;
import com.mikkytrionze.churchmanagement.shared.security.TierScopeResolver;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;

/**
 * Branch coverage for {@link TierAuditEventBuilder}: actor identity mapping
 * with present/absent user ids and church/target ids, plus correlation reuse
 * and regeneration.
 */
class TierAuditEventBuilderBranchTest {

    private final TierAuditEventBuilder builder = new TierAuditEventBuilder();

    @AfterEach
    void clearMdc() {
        MDC.clear();
    }

    @Test
    void userIdBecomesActorId() {
        TierScopeResolver.Actor actor = new TierScopeResolver.Actor(2L, "clerk", "CLERK", "7");

        MemberTierAuditPayload payload = builder.build("TIER_UPGRADED", actor, 7L, 5L, "GUEST",
                "STANDARD_MEMBER");

        assertThat(payload.getActorId()).isEqualTo("2");
        assertThat(payload.getActorRole()).isEqualTo("CLERK");
        assertThat(payload.getActorScope()).isEqualTo("7");
        assertThat(payload.getChurchId()).isEqualTo("7");
        assertThat(payload.getTargetMemberId()).isEqualTo("5");
        assertThat(payload.getEventId()).isNotBlank();
        assertThat(payload.getTimestamp()).isNotNull();
    }

    @Test
    void usernameBecomesActorIdWithoutUserId() {
        TierScopeResolver.Actor actor = new TierScopeResolver.Actor(null, "clerk", "CLERK", null);

        MemberTierAuditPayload payload = builder.build("TIER_UPGRADED", actor, null, null, "GUEST",
                "STANDARD_MEMBER");

        assertThat(payload.getActorId()).isEqualTo("clerk");
        assertThat(payload.getChurchId()).isNull();
        assertThat(payload.getTargetMemberId()).isNull();
        assertThat(payload.getActorScope()).isNull();
    }

    @Test
    void mdcCorrelationIsReused() {
        MDC.put("correlationId", "mdc-1");
        TierScopeResolver.Actor actor = new TierScopeResolver.Actor(2L, "clerk", "CLERK", "7");

        MemberTierAuditPayload payload = builder.build("TIER_UPGRADED", actor, 7L, 5L, "GUEST",
                "STANDARD_MEMBER");

        assertThat(payload.getCorrelationId()).isEqualTo("mdc-1");
    }

    @Test
    void blankMdcCorrelationIsRegenerated() {
        MDC.put("correlationId", "   ");
        TierScopeResolver.Actor actor = new TierScopeResolver.Actor(2L, "clerk", "CLERK", "7");

        MemberTierAuditPayload payload = builder.build("TIER_UPGRADED", actor, 7L, 5L, "GUEST",
                "STANDARD_MEMBER");

        assertThat(payload.getCorrelationId()).isNotBlank();
        assertThat(MDC.get("correlationId")).isEqualTo(payload.getCorrelationId());
    }

    @Test
    void missingMdcCorrelationIsGenerated() {
        TierScopeResolver.Actor actor = new TierScopeResolver.Actor(2L, "clerk", "CLERK", "7");

        MemberTierAuditPayload payload = builder.build("TIER_UPGRADED", actor, 7L, 5L, "GUEST",
                "STANDARD_MEMBER");

        assertThat(payload.getCorrelationId()).isNotBlank();
    }
}
