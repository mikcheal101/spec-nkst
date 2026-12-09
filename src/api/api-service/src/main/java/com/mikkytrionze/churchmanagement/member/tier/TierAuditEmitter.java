package com.mikkytrionze.churchmanagement.member.tier;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.mikkytrionze.churchmanagement.member.domain.model.Member;
import com.mikkytrionze.churchmanagement.member.domain.repository.MemberRepository;
import com.mikkytrionze.churchmanagement.shared.audit.AuditLogEntity;
import com.mikkytrionze.churchmanagement.shared.audit.AuditLogRepository;
import com.mikkytrionze.churchmanagement.shared.audit.MemberTierAuditPayload;
import com.mikkytrionze.churchmanagement.shared.exception.TierDenialProblem;
import com.mikkytrionze.churchmanagement.shared.security.TierScopeResolver;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Tier audit emitter. Each Guest creation, tier change, and blocked attempt
 * writes exactly one audit event. Success rows join the mutation transaction
 * so an audit failure rolls the mutation back. Blocked-attempt rows commit
 * in their own transaction so denial evidence survives.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class TierAuditEmitter {

    public static final String RESOURCE_TYPE = "MEMBER_TIER";
    public static final String OUTCOME_SUCCESS = "SUCCESS";
    public static final String OUTCOME_DENIED = "DENIED";

    public static final Set<String> EVENT_TYPES = Set.of(
            "GUEST_CREATED",
            "TIER_UPGRADED",
            "TIER_APPROVED",
            "TIER_SUSPENDED",
            "TIER_DOWNGRADED",
            "TIER_REVOKED",
            "TIER_REINSTATED",
            "ESCALATION_BLOCKED");

    private final AuditLogRepository auditLogRepository;
    private final TierAuditEventBuilder eventBuilder;
    private final MemberRepository memberRepository;
    private final ObjectMapper objectMapper = new ObjectMapper().findAndRegisterModules()
            .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);

    /** Persists one success audit row in the ambient mutation transaction. */
    public MemberTierAuditPayload recordSuccess(String eventType, TierScopeResolver.Actor actor,
                                                Long churchId, Long targetMemberId,
                                                String beforeTier, String afterTier) {
        MemberTierAuditPayload payload = eventBuilder.build(
                eventType, actor, churchId, targetMemberId, beforeTier, afterTier);
        persist(payload, OUTCOME_SUCCESS, null);
        return payload;
    }

    /** Persists one blocked-attempt row that survives the denied call. */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void recordBlocked(TierScopeResolver.Actor actor, Long churchId,
                              Long targetMemberId, String reasonCode) {
        try {
            String currentTier = resolveCurrentTier(targetMemberId);
            MemberTierAuditPayload payload = eventBuilder.build(
                    "ESCALATION_BLOCKED", actor, churchId, targetMemberId, currentTier, currentTier);
            persist(payload, OUTCOME_DENIED, reasonCode);
        } catch (RuntimeException auditFailure) {
            log.warn("Tier blocked-attempt audit could not persist: reason={}", reasonCode, auditFailure);
        }
    }

    private String resolveCurrentTier(Long targetMemberId) {
        if (targetMemberId == null) {
            return "NONE";
        }
        return memberRepository.findById(targetMemberId)
                .map(Member::getTier)
                .map(Enum::name)
                .orElse("UNKNOWN");
    }

    private void persist(MemberTierAuditPayload payload, String outcome, String reasonCode) {
        requireKnownType(payload.getEventType());
        auditLogRepository.save(AuditLogEntity.builder()
                .id(payload.getEventId() == null ? UUID.randomUUID().toString() : payload.getEventId())
                .occurredAt(payload.getTimestamp() == null ? Instant.now() : payload.getTimestamp())
                .actorUserId(parseUserId(payload.getActorId()))
                .actorUsername(payload.getActorId())
                .action(payload.getEventType())
                .resourceType(RESOURCE_TYPE)
                .resourceId(payload.getTargetMemberId())
                .outcome(outcome)
                .reasonCode(reasonCode)
                .correlationId(payload.getCorrelationId())
                .beforeJson(snapshotJson(payload, payload.getBeforeTier()))
                .afterJson(snapshotJson(payload, payload.getAfterTier()))
                .build());
    }

    private String snapshotJson(MemberTierAuditPayload payload, String tier) {
        Map<String, Object> snapshot = new LinkedHashMap<>();
        snapshot.put("tier", tier);
        snapshot.put("churchId", payload.getChurchId());
        snapshot.put("actorRole", payload.getActorRole());
        snapshot.put("actorScope", payload.getActorScope());
        try {
            return objectMapper.writeValueAsString(snapshot);
        } catch (Exception serialization) {
            throw new IllegalStateException("Unable to serialize tier audit snapshot", serialization);
        }
    }

    private void requireKnownType(String eventType) {
        if (!EVENT_TYPES.contains(eventType)) {
            throw new IllegalArgumentException("Unknown tier audit event type: " + eventType);
        }
    }

    private Long parseUserId(String actorId) {
        try {
            return actorId == null ? null : Long.valueOf(actorId);
        } catch (NumberFormatException notNumeric) {
            return null;
        }
    }
}
