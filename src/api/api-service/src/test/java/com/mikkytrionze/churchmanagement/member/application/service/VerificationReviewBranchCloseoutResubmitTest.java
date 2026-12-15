package com.mikkytrionze.churchmanagement.member.application.service;

import static com.mikkytrionze.churchmanagement.member.application.service.VerificationReviewBranchCloseoutStoresTest.member;
import static com.mikkytrionze.churchmanagement.member.application.service.VerificationReviewBranchCloseoutStoresTest.row;
import static com.mikkytrionze.churchmanagement.member.domain.model.MemberVerificationStatus.PENDING_VERIFICATION;
import static com.mikkytrionze.churchmanagement.member.domain.model.MemberVerificationStatus.REJECTED;
import static com.mikkytrionze.churchmanagement.member.domain.model.MemberVerificationStatus.VERIFIED;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.mikkytrionze.churchmanagement.member.application.service.MemberVerificationExceptions.VerificationGatedException;
import com.mikkytrionze.churchmanagement.member.application.service.MemberVerificationExceptions.VerificationValidationException;
import com.mikkytrionze.churchmanagement.member.domain.enums.MemberTier;
import com.mikkytrionze.churchmanagement.member.domain.repository.MemberRepository;
import com.mikkytrionze.churchmanagement.member.domain.repository.MemberVerificationStatusRepository;
import com.mikkytrionze.churchmanagement.shared.security.SecurityUtils;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.PreparedStatementCreator;
import org.springframework.jdbc.support.KeyHolder;

/**
 * Branch closeout for {@link MemberVerificationResubmitService}
 * (026-member-verification-review, ASD-STE100): legacy resubmit and
 * versioned review-resubmit replay, flatten, gate, and audit-race branches.
 * Replays keep the first outcome with no second transition; denied or gated
 * calls never touch the ledger; the audit race resolves to the stored replay.
 */
@ExtendWith(MockitoExtension.class)
class VerificationReviewBranchCloseoutResubmitTest {

    @Mock private MemberRepository memberRepository;
    @Mock private MemberVerificationStatusRepository statusRepository;
    @Mock private MemberProfileService memberProfileService;
    @Mock private SecurityUtils securityUtils;
    @Mock private JdbcTemplate jdbcTemplate;
    @Mock private MemberVerificationReviewIdempotencySupport reviewKeys;

    private MemberVerificationResubmitService service() {
        return new MemberVerificationResubmitService(memberRepository, statusRepository,
                memberProfileService, securityUtils, jdbcTemplate, reviewKeys);
    }

    private void auditOk(long generatedId) {
        doAnswer(inv -> {
            KeyHolder keys = inv.getArgument(1);
            keys.getKeyList().add(Map.of("GENERATED_KEY", generatedId));
            return 1;
        }).when(jdbcTemplate).update(any(PreparedStatementCreator.class), any(KeyHolder.class));
    }

    private void stubReplayEmpty() {
        when(jdbcTemplate.queryForList(anyString(), anyLong(), anyString(), anyString(),
                anyString(), anyString())).thenReturn(List.of());
    }

    private static Map<String, Object> pendingAuditRow() {
        Map<String, Object> stored = new LinkedHashMap<>();
        stored.put("actor_id", 901L);
        stored.put("subject_member_id", 301L);
        stored.put("church_id", 1L);
        stored.put("prior_status", REJECTED);
        stored.put("new_status", PENDING_VERIFICATION);
        stored.put("reason_text", "{\"reasons\":[],\"correctionSteps\":[],\"profileId\":\"42\"}");
        stored.put("event_at", Timestamp.valueOf(LocalDateTime.now().withSecond(0).withNano(0)));
        return stored;
    }

    private void stubSelfResubmitter() {
        when(memberRepository.findById(301L)).thenAnswer(
                inv -> Optional.of(member(301L, 1L, MemberTier.GUEST, 0L)));
        when(securityUtils.getCurrentMemberOrNull())
                .thenReturn(member(301L, 1L, MemberTier.GUEST, 0L));
    }

    private void stubLegacyCommit() {
        when(memberProfileService.submitProfile(any())).thenReturn(Map.of("profileId", 42L));
        when(memberRepository.findById(301L)).thenAnswer(inv -> Optional
                .of(member(301L, 1L, MemberTier.STANDARD_MEMBER, 0L)));
        when(securityUtils.getCurrentUserIdOrNull()).thenReturn(901L);
    }

    @Test
    void legacyResubmitRejectsMissingIdentifiersWithoutSideEffects() {
        VerificationValidationException missingMember = assertThrows(
                VerificationValidationException.class,
                () -> service().resubmit(null, Map.of(), null, "k-1"));
        assertEquals("memberId is required", missingMember.getFields().get("memberId"));
        VerificationValidationException missingKey = assertThrows(
                VerificationValidationException.class,
                () -> service().resubmit(301L, Map.of(), null, (String) null));
        assertEquals("idempotencyKey is required", missingKey.getFields().get("idempotencyKey"));
        assertThrows(VerificationValidationException.class,
                () -> service().resubmit(301L, Map.of(), null, "   "));
        verifyNoInteractions(memberRepository, statusRepository, memberProfileService,
                securityUtils, jdbcTemplate, reviewKeys);
    }

    @Test
    void legacyResubmitReplayHitsKeepFirstWithoutSecondTransition() {
        when(statusRepository.findById(301L)).thenAnswer(
                inv -> Optional.of(row(301L, PENDING_VERIFICATION, 2)));
        when(reviewKeys.isOutcome(eq("k-replay"), eq(PENDING_VERIFICATION))).thenReturn(true);
        when(jdbcTemplate.queryForList(anyString(), anyLong(), anyString(), anyString(),
                anyString(), anyString())).thenReturn(List.of(pendingAuditRow()));
        Map<String, Object> recorded = service().resubmit(301L, Map.of("a", 1), null, "k-replay");
        assertEquals(PENDING_VERIFICATION, recorded.get("newStatus"));
        assertEquals(42L, recorded.get("profileId"));
        assertNotNull(recorded.get("submitTime"));
        when(jdbcTemplate.queryForList(anyString(), anyLong(), anyString(), anyString(),
                anyString(), anyString())).thenReturn(List.of(pendingAuditRow()));
        Map<String, Object> unrecorded =
                service().resubmit(301L, Map.of(), null, "k-unrecorded");
        assertEquals(PENDING_VERIFICATION, unrecorded.get("newStatus"));
        assertEquals(REJECTED, unrecorded.get("priorStatus"));
        verify(memberProfileService, never()).submitProfile(any());
        verify(jdbcTemplate, never()).update(any(PreparedStatementCreator.class),
                any(KeyHolder.class));
        verify(reviewKeys, never()).record(any(), any(), any(), anyString(), anyString());
    }

    @Test
    void legacyResubmitDeniedWhenNotRejectedKeepsLedgerUntouched() {
        when(statusRepository.findById(301L))
                .thenReturn(Optional.of(row(301L, PENDING_VERIFICATION, 2)));
        when(reviewKeys.isOutcome(eq("k-seen"), eq(PENDING_VERIFICATION))).thenReturn(true);
        when(jdbcTemplate.queryForList(anyString(), anyLong(), anyString(), anyString(),
                anyString(), anyString())).thenReturn(List.of(), List.of());
        VerificationGatedException gated = assertThrows(VerificationGatedException.class,
                () -> service().resubmit(301L, Map.of(), null, "k-seen"));
        assertEquals(PENDING_VERIFICATION, gated.getCurrentStatus());
        assertEquals(PENDING_VERIFICATION, gated.getRequestedStatus());
        when(statusRepository.findById(302L)).thenReturn(Optional.of(row(302L, VERIFIED, 1)));
        when(reviewKeys.isOutcome(eq("k-moved"), eq(PENDING_VERIFICATION))).thenReturn(true);
        when(jdbcTemplate.queryForList(anyString(), anyLong(), anyString(), anyString(),
                anyString(), anyString())).thenReturn(List.of());
        assertThrows(VerificationGatedException.class,
                () -> service().resubmit(302L, Map.of(), null, "k-moved"));
        verify(jdbcTemplate, never()).update(any(PreparedStatementCreator.class),
                any(KeyHolder.class));
        verify(memberProfileService, never()).submitProfile(any());
    }

    @Test
    void legacyResubmitFlattensNullProfileAndOmitsPhoto() {
        when(statusRepository.findById(301L)).thenAnswer(
                inv -> Optional.of(row(301L, REJECTED, 1)));
        stubReplayEmpty();
        stubLegacyCommit();
        auditOk(77L);
        when(statusRepository.saveAndFlush(any())).thenAnswer(inv -> inv.getArgument(0));
        Map<String, Object> result = service().resubmit(301L, null, null, "k-flat");
        ArgumentCaptor<Map<String, Object>> flat = ArgumentCaptor.forClass(Map.class);
        verify(memberProfileService).submitProfile(flat.capture());
        assertEquals("k-flat", flat.getValue().get("idempotencyKey"));
        assertFalse(flat.getValue().containsKey("photoId"));
        assertEquals(REJECTED, result.get("priorStatus"));
        assertEquals(42L, result.get("profileId"));
        assertNotNull(result.get("submitTime"));
        verify(reviewKeys).record(eq(1L), eq(301L), eq(901L), eq("k-flat"),
                eq(PENDING_VERIFICATION));
    }

    @Test
    void legacyResubmitFlattensFullProfileThenFallsBackToEffectiveNow() {
        when(statusRepository.findById(301L)).thenReturn(Optional.of(row(301L, REJECTED, 1)),
                Optional.of(row(301L, REJECTED, 1)), Optional.of(row(301L, REJECTED, 1)),
                Optional.of(row(301L, REJECTED, 1)), Optional.empty(),
                Optional.of(row(301L, REJECTED, 1)));
        when(jdbcTemplate.queryForList(anyString(), anyLong(), anyString(), anyString(),
                anyString(), anyString())).thenReturn(List.of(pendingAuditRow()), List.of());
        when(memberProfileService.submitProfile(any())).thenReturn(Map.of("profileId", "ext-9"),
                Map.of("profileId", 42L));
        when(memberRepository.findById(301L)).thenAnswer(inv -> Optional
                .of(member(301L, 1L, MemberTier.STANDARD_MEMBER, 0L)));
        when(securityUtils.getCurrentUserIdOrNull()).thenReturn(901L);
        auditOk(78L);
        when(statusRepository.saveAndFlush(any())).thenAnswer(inv -> inv.getArgument(0));
        Map<String, Object> full = service().resubmit(301L, Map.of("parish", "Grace"),
                "p-9", "k-full");
        ArgumentCaptor<Map<String, Object>> flat = ArgumentCaptor.forClass(Map.class);
        verify(memberProfileService, times(1)).submitProfile(flat.capture());
        assertEquals("Grace", flat.getValue().get("parish"));
        assertEquals("p-9", flat.getValue().get("photoId"));
        assertEquals("ext-9", full.get("profileId"));
        Map<String, Object> fallback = service().resubmit(301L, Map.of(), null, "k-now");
        assertEquals(PENDING_VERIFICATION, fallback.get("newStatus"));
        assertNotNull(fallback.get("submitTime"));
        verify(memberProfileService, times(2)).submitProfile(any());
    }

    @Test
    void legacyResubmitAuditRaceReplaysStoredOutcome() {
        when(statusRepository.findById(301L)).thenAnswer(
                inv -> Optional.of(row(301L, REJECTED, 1)));
        when(jdbcTemplate.queryForList(anyString(), anyLong(), anyString(), anyString(),
                anyString(), anyString())).thenReturn(List.of(), List.of(pendingAuditRow()));
        stubLegacyCommit();
        doThrow(new DataIntegrityViolationException("dup")).when(jdbcTemplate)
                .update(any(PreparedStatementCreator.class), any(KeyHolder.class));
        Map<String, Object> raced = service().resubmit(301L, Map.of("a", 1), "p-1", "k-race");
        assertEquals(PENDING_VERIFICATION, raced.get("newStatus"));
        assertEquals(42L, raced.get("profileId"));
        verify(statusRepository, never()).saveAndFlush(any());
        verify(reviewKeys, never()).record(any(), any(), any(), anyString(), anyString());
    }

    @Test
    void reviewResubmitReplayHitReturnsVersionedView() {
        stubSelfResubmitter();
        when(securityUtils.getCurrentUserIdOrNull()).thenReturn(901L);
        when(statusRepository.findById(301L)).thenAnswer(
                inv -> Optional.of(row(301L, PENDING_VERIFICATION, 3)));
        when(reviewKeys.isOutcome(eq("k-rr"), eq(PENDING_VERIFICATION))).thenReturn(true);
        when(jdbcTemplate.queryForList(anyString(), anyLong(), anyString(), anyString(),
                anyString(), anyString())).thenReturn(List.of(pendingAuditRow()));
        Map<String, Object> replayed = service().resubmitReview(301L, 1L,
                Map.of("payload", Map.of()), "k-rr");
        assertEquals(PENDING_VERIFICATION, replayed.get("state"));
        assertEquals(3, replayed.get("version"));
        assertEquals(42L, replayed.get("profileId"));
        verify(jdbcTemplate, never()).update(any(PreparedStatementCreator.class),
                any(KeyHolder.class));
        verify(statusRepository, never()).saveAndFlush(any());
        verify(reviewKeys, never()).record(any(), any(), any(), anyString(), anyString());
    }

    @Test
    void reviewResubmitGatedAndAuditRaceBranches() {
        stubSelfResubmitter();
        when(securityUtils.getCurrentUserIdOrNull()).thenReturn(901L);
        when(statusRepository.findById(301L)).thenReturn(Optional.of(row(301L, VERIFIED, 2)));
        stubReplayEmpty();
        VerificationGatedException gated = assertThrows(VerificationGatedException.class,
                () -> service().resubmitReview(301L, 1L, Map.of(), "k-gated"));
        assertEquals(VERIFIED, gated.getCurrentStatus());
        when(statusRepository.findById(301L)).thenAnswer(
                inv -> Optional.of(row(301L, REJECTED, 2)));
        when(jdbcTemplate.queryForList(anyString(), anyLong(), anyString(), anyString(),
                anyString(), anyString())).thenReturn(List.of(), List.of(pendingAuditRow()));
        doThrow(new DataIntegrityViolationException("dup")).when(jdbcTemplate)
                .update(any(PreparedStatementCreator.class), any(KeyHolder.class));
        Map<String, Object> raced = service().resubmitReview(301L, 1L,
                Map.of("payload", Map.of("b", 2)), "k-race");
        assertEquals(PENDING_VERIFICATION, raced.get("state"));
        assertEquals(2, raced.get("version"));
        assertEquals(REJECTED, raced.get("priorStatus"));
        verify(jdbcTemplate, times(1)).update(any(PreparedStatementCreator.class),
                any(KeyHolder.class));
        verify(statusRepository, never()).saveAndFlush(any());
        verify(reviewKeys, never()).record(any(), any(), any(), anyString(), anyString());
    }

    @Test
    void reviewResubmitHappyAdvancesVersionFromRejected() {
        stubSelfResubmitter();
        when(securityUtils.getCurrentUserIdOrNull()).thenReturn(901L);
        when(statusRepository.findById(301L)).thenAnswer(
                inv -> Optional.of(row(301L, REJECTED, 2)));
        stubReplayEmpty();
        auditOk(91L);
        when(statusRepository.saveAndFlush(any())).thenAnswer(inv -> inv.getArgument(0));
        Map<String, Object> result = service().resubmitReview(301L, 1L,
                Map.of("payload", Map.of("parish", "Grace")), "k-new");
        assertEquals(REJECTED, result.get("priorStatus"));
        assertEquals(PENDING_VERIFICATION, result.get("newStatus"));
        assertEquals(PENDING_VERIFICATION, result.get("state"));
        assertEquals(901L, result.get("actor"));
        assertEquals(2, result.get("version"));
        assertNotNull(result.get("submittedAt"));
        verify(reviewKeys).record(eq(1L), eq(301L), eq(901L), eq("k-new"),
                eq(PENDING_VERIFICATION));
    }
}
