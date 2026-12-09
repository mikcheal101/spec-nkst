package com.mikkytrionze.churchmanagement.member.tier;

import com.mikkytrionze.churchmanagement.shared.audit.MemberTierAuditPayload;
import com.mikkytrionze.churchmanagement.shared.security.TierScopeResolver;
import org.slf4j.MDC;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.UUID;

/**
 * Secret-free tier audit event builder. Payloads use the approved JSON
 * serializer. No JSON is built by string concatenation. No event carries
 * secrets, tokens, passwords, or raw credential data.
 */
@Component
public class TierAuditEventBuilder {

    /** Builds one audit payload with identity, scope, tiers, and correlation. */
    public MemberTierAuditPayload build(String eventType, TierScopeResolver.Actor actor,
                                        Long churchId, Long targetMemberId,
                                        String beforeTier, String afterTier) {
        return MemberTierAuditPayload.builder()
                .eventId(UUID.randomUUID().toString())
                .eventType(eventType)
                .actorId(actor.userId() == null ? actor.username() : String.valueOf(actor.userId()))
                .actorRole(actor.role())
                .actorScope(actor.scope())
                .churchId(churchId == null ? null : String.valueOf(churchId))
                .targetMemberId(targetMemberId == null ? null : String.valueOf(targetMemberId))
                .beforeTier(beforeTier)
                .afterTier(afterTier)
                .correlationId(correlationId())
                .timestamp(Instant.now())
                .build();
    }

    private String correlationId() {
        String correlationId = MDC.get("correlationId");
        if (correlationId == null || correlationId.isBlank()) {
            correlationId = UUID.randomUUID().toString();
            MDC.put("correlationId", correlationId);
        }
        return correlationId;
    }
}
