package com.mikkytrionze.churchmanagement.member.application.service;

import static com.mikkytrionze.churchmanagement.member.domain.model.MemberVerificationStatus.ONBOARDING_INCOMPLETE;
import static com.mikkytrionze.churchmanagement.member.domain.model.MemberVerificationStatus.PENDING_VERIFICATION;
import static com.mikkytrionze.churchmanagement.member.domain.model.MemberVerificationStatus.REJECTED;
import static com.mikkytrionze.churchmanagement.member.domain.model.MemberVerificationStatus.VERIFIED;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.mikkytrionze.churchmanagement.church.domain.model.Church;
import com.mikkytrionze.churchmanagement.member.application.service.MemberVerificationExceptions.AuditDuplicateReplayException;
import com.mikkytrionze.churchmanagement.member.application.service.MemberVerificationExceptions.VerificationAuditWriteFailedException;
import com.mikkytrionze.churchmanagement.member.application.service.MemberVerificationExceptions.VerificationSubjectNotFoundException;
import com.mikkytrionze.churchmanagement.member.domain.enums.MemberTier;
import com.mikkytrionze.churchmanagement.member.domain.model.Member;
import com.mikkytrionze.churchmanagement.member.domain.model.MemberVerificationStatus;
import com.mikkytrionze.churchmanagement.member.domain.repository.MemberRepository;
import com.mikkytrionze.churchmanagement.member.domain.repository.MemberVerificationStatusRepository;
import java.time.LocalDateTime;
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
 * Branch closeout part 1 for the verification review stores
 * (026-member-verification-review): status-row persistence and the audit
 * ledger. Pins atomic gating — denied writes never touch the ledger — and
 * exact-count audit writes.
 */
@ExtendWith(MockitoExtension.class)
class VerificationReviewBranchCloseoutStoresTest {

    @Mock private MemberRepository memberRepository;
    @Mock private MemberVerificationStatusRepository statusRepository;
    @Mock private JdbcTemplate jdbcTemplate;
    @Mock private MemberVerificationReviewIdempotencySupport reviewKeys;
    @Mock private MemberVerificationReplay replay;

    private MemberVerificationStatusStore store() {
        return new MemberVerificationStatusStore(memberRepository, statusRepository);
    }

    private MemberVerificationAuditStore audits() {
        return new MemberVerificationAuditStore(jdbcTemplate, reviewKeys, replay);
    }

    static Member member(Long id, Long churchId, MemberTier tier, Long tierVersion) {
        Member m = new Member();
        m.setId(id);
        Church church = Church.builder().name("C").address("A").status("ACTIVE").build();
        church.setId(churchId);
        m.setChurch(church);
        m.setTier(tier);
        m.setTierVersion(tierVersion);
        return m;
    }

    static MemberVerificationStatus row(Long id, String status, Integer version) {
        return MemberVerificationStatus.builder().memberId(id).status(status)
                .effectiveAt(LocalDateTime.now().withSecond(0).withNano(0)).version(version).build();
    }

    private void auditOk(long generatedId) {
        doAnswer(inv -> {
            KeyHolder keys = inv.getArgument(1);
            keys.getKeyList().add(Map.of("GENERATED_KEY", generatedId));
            return 1;
        }).when(jdbcTemplate).update(any(PreparedStatementCreator.class), any(KeyHolder.class));
    }

    @Test
    void upsertMissCreatesRowAndUpgradesTier() {
        when(statusRepository.findById(301L)).thenReturn(Optional.empty());
        Member m = member(301L, 1L, MemberTier.STANDARD_MEMBER, 5L);
        when(memberRepository.findById(301L)).thenReturn(Optional.of(m));
        when(statusRepository.saveAndFlush(any())).thenAnswer(inv -> inv.getArgument(0));
        when(memberRepository.saveAndFlush(any())).thenAnswer(inv -> inv.getArgument(0));
        LocalDateTime at = LocalDateTime.now().withSecond(0).withNano(0);

        store().upsertStatus(301L, VERIFIED, 901L, List.of(), List.of(), 77L, at);

        ArgumentCaptor<MemberVerificationStatus> rows =
                ArgumentCaptor.forClass(MemberVerificationStatus.class);
        verify(statusRepository).saveAndFlush(rows.capture());
        assertEquals(VERIFIED, rows.getValue().getStatus());
        assertEquals(901L, rows.getValue().getActorId());
        assertEquals(77L, rows.getValue().getAuditReference());
        assertEquals(MemberTier.VERIFIED_COMMUNICANT, m.getTier());
        assertEquals(6L, m.getTierVersion());
    }

    @Test
    void tierSyncNoChangeBranchesLeaveMemberUntouched() {
        Member nullTier = member(12L, 1L, MemberTier.GUEST, 0L);
        nullTier.setTier(null);
        when(memberRepository.findById(11L)).thenReturn(
                Optional.of(member(11L, 1L, MemberTier.GUEST, 0L)));
        when(memberRepository.findById(12L)).thenReturn(Optional.of(nullTier));
        when(memberRepository.findById(13L)).thenReturn(
                Optional.of(member(13L, 1L, MemberTier.STANDARD_MEMBER, 2L)));
        when(memberRepository.findById(14L)).thenReturn(Optional.of(
                member(14L, 1L, MemberTier.VERIFIED_COMMUNICANT, 2L)));
        when(memberRepository.findById(15L)).thenReturn(Optional.empty());

        store().syncGatingTier(11L, VERIFIED);
        store().syncGatingTier(12L, VERIFIED);
        store().syncGatingTier(13L, REJECTED);
        store().syncGatingTier(14L, VERIFIED);
        store().syncGatingTier(15L, PENDING_VERIFICATION);

        when(memberRepository.findById(16L)).thenReturn(
                Optional.of(member(16L, 1L, MemberTier.GUEST, 0L)));
        when(statusRepository.findById(16L)).thenReturn(
                Optional.of(row(16L, PENDING_VERIFICATION, 1)));
        store().upsertStatus(16L, REJECTED, 901L, List.of(), List.of(), 5L,
                LocalDateTime.now());
        verify(statusRepository, times(1)).saveAndFlush(any());
        verify(memberRepository, never()).saveAndFlush(any());
    }

    @Test
    void tierSyncDowngradesCommunicantAndIgnoresUnknownStatus() {
        Member downgraded = member(21L, 1L, MemberTier.VERIFIED_COMMUNICANT, null);
        when(memberRepository.findById(21L)).thenReturn(Optional.of(downgraded));
        when(memberRepository.findById(22L)).thenReturn(Optional.of(
                member(22L, 1L, MemberTier.VERIFIED_COMMUNICANT, 4L)));
        when(memberRepository.saveAndFlush(any())).thenAnswer(inv -> inv.getArgument(0));

        store().syncGatingTier(21L, PENDING_VERIFICATION);
        store().syncGatingTier(22L, "bogus-status");

        assertEquals(MemberTier.STANDARD_MEMBER, downgraded.getTier());
        assertEquals(1L, downgraded.getTierVersion());
        verify(memberRepository, times(1)).saveAndFlush(any());
    }

    @Test
    void linkAdvanceFlipHitAndMissBranches() {
        MemberVerificationStatus live = row(301L, PENDING_VERIFICATION, 2);
        when(statusRepository.findById(301L)).thenReturn(Optional.of(live), Optional.empty(),
                Optional.of(live), Optional.empty(), Optional.of(live), Optional.empty());
        when(statusRepository.saveAndFlush(any())).thenAnswer(inv -> inv.getArgument(0));
        LocalDateTime at = LocalDateTime.now().withSecond(0).withNano(0);

        store().linkStatusAudit(301L, 9L);
        assertEquals(9L, live.getAuditReference());
        assertThrows(IllegalStateException.class, () -> store().linkStatusAudit(301L, 9L));
        MemberVerificationStatus advanced = store().advanceResubmitVersion(301L, 5L, 10L, at);
        assertEquals(PENDING_VERIFICATION, advanced.getStatus());
        assertEquals(5L, advanced.getActorId());
        assertThrows(IllegalStateException.class,
                () -> store().advanceResubmitVersion(301L, 5L, 10L, at));
        MemberVerificationStatus flipped = store().flipToPendingForRevoke(301L, 7L, 11L, at);
        assertEquals(PENDING_VERIFICATION, flipped.getStatus());
        assertEquals("[]", flipped.getRejectionReasons());
        assertThrows(IllegalStateException.class,
                () -> store().flipToPendingForRevoke(301L, 7L, 11L, at));
    }

    @Test
    void currentStatusAndRowBranches() {
        MemberVerificationStatus rejected = row(301L, REJECTED, 1);
        MemberVerificationStatus bogus = row(301L, "bogus", 1);
        when(statusRepository.findById(301L)).thenReturn(Optional.empty(),
                Optional.of(rejected), Optional.of(bogus), Optional.of(rejected));

        assertEquals(ONBOARDING_INCOMPLETE, store().currentStatusOf(null));
        assertEquals(ONBOARDING_INCOMPLETE, store().currentStatusOf(301L));
        assertEquals(REJECTED, store().currentStatusOf(301L));
        assertEquals(ONBOARDING_INCOMPLETE, store().currentStatusOf(301L));
        assertTrue(store().currentRowOf(null).isEmpty());
        assertTrue(store().currentRowOf(301L).isPresent());
    }

    @Test
    void statusViewBranches() {
        Member full = member(301L, 1L, MemberTier.VERIFIED_COMMUNICANT, 1L);
        MemberVerificationStatus live = row(301L, VERIFIED, 3);
        live.setRejectionReasons("[\"doc missing\"]");
        live.setCorrectionSteps("[]");
        MemberVerificationStatus stale = row(301L, "bogus", 2);
        when(memberRepository.findById(301L)).thenReturn(Optional.empty(),
                Optional.of(full), Optional.of(full), Optional.of(full));
        when(statusRepository.findById(301L)).thenReturn(Optional.empty(), Optional.of(live),
                Optional.of(stale));

        assertThrows(VerificationSubjectNotFoundException.class, () -> store().statusViewOf(301L));
        Map<String, Object> empty = store().statusViewOf(301L);
        assertEquals(ONBOARDING_INCOMPLETE, empty.get("status"));
        assertEquals(null, empty.get("effectiveTime"));
        assertEquals(List.of(), empty.get("reasons"));
        Map<String, Object> view = store().statusViewOf(301L);
        assertEquals(1L, view.get("churchId"));
        assertEquals(VERIFIED, view.get("status"));
        assertEquals(List.of("doc missing"), view.get("reasons"));
        Map<String, Object> unknown = store().statusViewOf(301L);
        assertEquals(ONBOARDING_INCOMPLETE, unknown.get("status"));
    }

    @Test
    void auditGuardedWritesNullAndBlankKeysExactlyOnce() {
        auditOk(7L);

        assertEquals(7L, audits().insertAuditGuarded(901L, 301L, 1L, PENDING_VERIFICATION,
                VERIFIED, "{}", "k-1", LocalDateTime.now()));
        assertEquals(7L, audits().insertAuditGuarded(901L, 301L, 1L, PENDING_VERIFICATION,
                VERIFIED, "{}", "   ", LocalDateTime.now()));
        assertEquals(7L, audits().insertAuditGuarded(901L, 301L, 1L, PENDING_VERIFICATION,
                VERIFIED, "{}", null, LocalDateTime.now()));
        verify(jdbcTemplate, times(3)).update(any(PreparedStatementCreator.class),
                any(KeyHolder.class));
    }

    @Test
    void auditGuardedNullKeyHolderFailsClosed() {
        doReturn(1).when(jdbcTemplate).update(any(PreparedStatementCreator.class),
                any(KeyHolder.class));

        assertThrows(VerificationAuditWriteFailedException.class, () -> audits()
                .insertAuditGuarded(901L, 301L, 1L, PENDING_VERIFICATION, VERIFIED, "{}",
                        "k-2", LocalDateTime.now()));
    }

    @Test
    void auditGuardedDuplicateMapsToReplayOrWrappedFailure() {
        Map<String, Object> stored = Map.of("replay", true);
        doThrow(new DataIntegrityViolationException("dup")).when(jdbcTemplate)
                .update(any(PreparedStatementCreator.class), any(KeyHolder.class));
        when(replay.findReplay(301L, VERIFIED, "k-dup")).thenReturn(stored);

        AuditDuplicateReplayException raced = assertThrows(AuditDuplicateReplayException.class,
                () -> audits().insertAuditGuarded(901L, 301L, 1L, PENDING_VERIFICATION,
                        VERIFIED, "{}", "k-dup", LocalDateTime.now()));
        assertSame(stored, raced.getReplay());
        when(replay.findReplay(301L, VERIFIED, "k-miss")).thenReturn(null);
        assertThrows(VerificationAuditWriteFailedException.class, () -> audits()
                .insertAuditGuarded(901L, 301L, 1L, PENDING_VERIFICATION, VERIFIED, "{}",
                        "k-miss", LocalDateTime.now()));
        doThrow(new IllegalStateException("ledger down")).when(jdbcTemplate)
                .update(any(PreparedStatementCreator.class), any(KeyHolder.class));
        assertThrows(VerificationAuditWriteFailedException.class, () -> audits()
                .insertAuditGuarded(901L, 301L, 1L, PENDING_VERIFICATION, VERIFIED, "{}",
                        "k-boom", LocalDateTime.now()));
    }

    @Test
    void conflictAuditWritesOnceAndFailsClosed() {
        auditOk(11L);

        assertEquals(11L, audits().insertConflictAudit(901L, 301L, 1L, PENDING_VERIFICATION,
                VERIFIED, 5, 2, "k-c", LocalDateTime.now()));
        verify(jdbcTemplate, times(1)).update(any(PreparedStatementCreator.class),
                any(KeyHolder.class));
        assertSame(reviewKeys, audits().reviewKeys());
        doReturn(1).when(jdbcTemplate).update(any(PreparedStatementCreator.class),
                any(KeyHolder.class));
        assertThrows(VerificationAuditWriteFailedException.class, () -> audits()
                .insertConflictAudit(901L, 301L, 1L, PENDING_VERIFICATION, VERIFIED, 5, 2,
                        "k-c", LocalDateTime.now()));
        doThrow(new IllegalStateException("ledger down")).when(jdbcTemplate)
                .update(any(PreparedStatementCreator.class), any(KeyHolder.class));
        assertThrows(VerificationAuditWriteFailedException.class, () -> audits()
                .insertConflictAudit(901L, 301L, 1L, PENDING_VERIFICATION, VERIFIED, 5, 2,
                        "k-c", LocalDateTime.now()));
    }
}
