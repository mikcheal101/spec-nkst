package com.mikkytrionze.churchmanagement.member.tier;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.mikkytrionze.churchmanagement.member.domain.enums.MemberTier;
import com.mikkytrionze.churchmanagement.member.domain.model.Member;
import com.mikkytrionze.churchmanagement.member.domain.repository.MemberRepository;
import com.mikkytrionze.churchmanagement.shared.audit.AuditLogEntity;
import com.mikkytrionze.churchmanagement.shared.audit.AuditLogRepository;
import com.mikkytrionze.churchmanagement.shared.audit.MemberTierAuditPayload;
import com.mikkytrionze.churchmanagement.shared.security.TierScopeResolver;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/**
 * Branch coverage for {@link TierAuditEmitter}: success rows in the ambient
 * transaction, blocked rows that survive denial, and the failure isolation
 * that keeps audit problems from changing the 403 outcome.
 */
@ExtendWith(MockitoExtension.class)
class TierAuditEmitterBranchTest {

    @Mock private AuditLogRepository auditLogRepository;
    @Mock private MemberRepository memberRepository;

    private static final TierScopeResolver.Actor ACTOR =
            new TierScopeResolver.Actor(2L, "clerk", "CLERK", "7");

    private TierAuditEmitter emitter() {
        return new TierAuditEmitter(auditLogRepository, new TierAuditEventBuilder(), memberRepository);
    }

    @Test
    void successRowJoinsTheMutation() {
        MemberTierAuditPayload payload = emitter().recordSuccess("TIER_UPGRADED", ACTOR, 7L, 5L,
                "GUEST", "STANDARD_MEMBER");

        assertThat(payload.getEventType()).isEqualTo("TIER_UPGRADED");
        ArgumentCaptor<AuditLogEntity> saved = ArgumentCaptor.forClass(AuditLogEntity.class);
        verify(auditLogRepository).save(saved.capture());
        assertThat(saved.getValue().getOutcome()).isEqualTo(TierAuditEmitter.OUTCOME_SUCCESS);
        assertThat(saved.getValue().getReasonCode()).isNull();
        assertThat(saved.getValue().getResourceType()).isEqualTo(TierAuditEmitter.RESOURCE_TYPE);
        assertThat(saved.getValue().getResourceId()).isEqualTo("5");
        assertThat(saved.getValue().getActorUserId()).isEqualTo(2L);
    }

    @Test
    void unknownEventTypeFailsFast() {
        assertThatThrownBy(() -> emitter().recordSuccess("NOPE", ACTOR, 7L, 5L, "GUEST", "GUEST"))
                .isInstanceOf(IllegalArgumentException.class);
        verify(auditLogRepository, never()).save(any());
    }

    @Test
    void blockedRowUsesStoredTier() {
        Member stored = new Member();
        stored.setId(5L);
        stored.setTier(MemberTier.VERIFIED_COMMUNICANT);
        when(memberRepository.findById(5L)).thenReturn(Optional.of(stored));

        emitter().recordBlocked(ACTOR, 7L, 5L, "TIER_DENIED");

        ArgumentCaptor<AuditLogEntity> saved = ArgumentCaptor.forClass(AuditLogEntity.class);
        verify(auditLogRepository).save(saved.capture());
        assertThat(saved.getValue().getOutcome()).isEqualTo(TierAuditEmitter.OUTCOME_DENIED);
        assertThat(saved.getValue().getReasonCode()).isEqualTo("TIER_DENIED");
        assertThat(saved.getValue().getBeforeJson()).contains("VERIFIED_COMMUNICANT");
    }

    @Test
    void blockedRowWithoutTargetUsesNoneTier() {
        emitter().recordBlocked(ACTOR, 7L, null, "TIER_DENIED");

        ArgumentCaptor<AuditLogEntity> saved = ArgumentCaptor.forClass(AuditLogEntity.class);
        verify(auditLogRepository).save(saved.capture());
        assertThat(saved.getValue().getBeforeJson()).contains("NONE");
    }

    @Test
    void blockedRowWithoutStoredRowUsesUnknownTier() {
        when(memberRepository.findById(5L)).thenReturn(Optional.empty());

        emitter().recordBlocked(ACTOR, 7L, 5L, "TIER_DENIED");

        ArgumentCaptor<AuditLogEntity> saved = ArgumentCaptor.forClass(AuditLogEntity.class);
        verify(auditLogRepository).save(saved.capture());
        assertThat(saved.getValue().getBeforeJson()).contains("UNKNOWN");
    }

    @Test
    void blockedRowWithNullStoredTierUsesUnknownTier() {
        Member stored = new Member();
        stored.setId(5L);
        stored.setTier(null);
        when(memberRepository.findById(5L)).thenReturn(Optional.of(stored));

        emitter().recordBlocked(ACTOR, 7L, 5L, "TIER_DENIED");

        ArgumentCaptor<AuditLogEntity> saved = ArgumentCaptor.forClass(AuditLogEntity.class);
        verify(auditLogRepository).save(saved.capture());
        assertThat(saved.getValue().getBeforeJson()).contains("UNKNOWN");
    }

    @Test
    void blockedRowSurvivesAuditFailure() {
        when(memberRepository.findById(5L)).thenThrow(new RuntimeException("db down"));

        emitter().recordBlocked(ACTOR, 7L, 5L, "TIER_DENIED");

        verify(auditLogRepository, never()).save(any());
    }

    @Test
    void blockedPersistFailureIsSwallowed() {
        Member stored = new Member();
        stored.setId(5L);
        stored.setTier(MemberTier.GUEST);
        when(memberRepository.findById(5L)).thenReturn(Optional.of(stored));
        when(auditLogRepository.save(any())).thenThrow(new RuntimeException("audit down"));

        emitter().recordBlocked(ACTOR, 7L, 5L, "TIER_DENIED");

        verify(auditLogRepository).save(any());
    }

    @Test
    void nonNumericActorIdMapsToNull() {
        TierScopeResolver.Actor named = new TierScopeResolver.Actor(null, "clerk-name", "CLERK", "7");

        emitter().recordSuccess("TIER_UPGRADED", named, 7L, 5L, "GUEST", "STANDARD_MEMBER");

        ArgumentCaptor<AuditLogEntity> saved = ArgumentCaptor.forClass(AuditLogEntity.class);
        verify(auditLogRepository).save(saved.capture());
        assertThat(saved.getValue().getActorUserId()).isNull();
        assertThat(saved.getValue().getActorUsername()).isEqualTo("clerk-name");
    }

    @Test
    void presetEventIdAndTimestampAreKept() {
        TierAuditEventBuilder builder = new TierAuditEventBuilder();
        MemberTierAuditPayload preset = builder.build("TIER_UPGRADED", ACTOR, 7L, 5L, "GUEST",
                "STANDARD_MEMBER");
        TierAuditEmitter emitter = new TierAuditEmitter(auditLogRepository, new PrefixedBuilder(preset),
                memberRepository);

        emitter.recordSuccess("TIER_UPGRADED", ACTOR, 7L, 5L, "GUEST", "STANDARD_MEMBER");

        ArgumentCaptor<AuditLogEntity> saved = ArgumentCaptor.forClass(AuditLogEntity.class);
        verify(auditLogRepository).save(saved.capture());
        assertThat(saved.getValue().getId()).isEqualTo(preset.getEventId());
        assertThat(saved.getValue().getOccurredAt()).isEqualTo(preset.getTimestamp());
    }

    @Test
    void missingEventIdAndTimestampAreGenerated() {
        MemberTierAuditPayload bare = MemberTierAuditPayload.builder().eventType("TIER_UPGRADED")
                .targetMemberId("5").build();
        TierAuditEmitter emitter = new TierAuditEmitter(auditLogRepository, new PrefixedBuilder(bare),
                memberRepository);

        emitter.recordSuccess("TIER_UPGRADED", ACTOR, 7L, 5L, "GUEST", "STANDARD_MEMBER");

        ArgumentCaptor<AuditLogEntity> saved = ArgumentCaptor.forClass(AuditLogEntity.class);
        verify(auditLogRepository).save(saved.capture());
        assertThat(saved.getValue().getId()).isNotBlank();
        assertThat(saved.getValue().getOccurredAt()).isNotNull();
        assertThat(saved.getValue().getActorUserId()).isNull();
    }

    /** Builder stub returning a payload with preset identity for the keep-path. */
    private static final class PrefixedBuilder extends TierAuditEventBuilder {
        private final MemberTierAuditPayload preset;

        private PrefixedBuilder(MemberTierAuditPayload preset) {
            this.preset = preset;
        }

        @Override
        public MemberTierAuditPayload build(String eventType, TierScopeResolver.Actor actor, Long churchId,
                                            Long targetMemberId, String beforeTier, String afterTier) {
            return preset;
        }
    }
}
