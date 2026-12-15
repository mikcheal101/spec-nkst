package com.mikkytrionze.churchmanagement.member.application.service;

import static com.mikkytrionze.churchmanagement.member.application.service.VerificationReviewBranchCloseoutStoresTest.member;
import static com.mikkytrionze.churchmanagement.member.application.service.VerificationReviewBranchCloseoutStoresTest.row;
import static com.mikkytrionze.churchmanagement.member.domain.model.MemberVerificationStatus.PENDING_VERIFICATION;
import static com.mikkytrionze.churchmanagement.member.domain.model.MemberVerificationStatus.VERIFIED;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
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

import com.mikkytrionze.churchmanagement.member.application.service.MemberVerificationExceptions.VerificationTransitionException;
import com.mikkytrionze.churchmanagement.member.domain.enums.MemberTier;
import com.mikkytrionze.churchmanagement.member.domain.model.MemberVerificationStatus;
import com.mikkytrionze.churchmanagement.member.domain.repository.MemberRepository;
import com.mikkytrionze.churchmanagement.member.domain.repository.MemberVerificationStatusRepository;
import com.mikkytrionze.churchmanagement.shared.security.SecurityUtils;
import java.lang.reflect.Method;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.PreparedStatementCreator;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;

/**
 * ASD-STE100 branch closeout for {@code MemberVerificationRevokeService}.
 *
 * <p>Complements {@code MemberVerificationRevokeReplayIdempotencyTest}: owns the
 * replay legs (recorded-key hit, {@code isOutcome} true/false, blank/null key
 * guard, race hit/miss, empty-reasons replay) so the service holds 18/18
 * branches.
 *
 * <p>Threat notes: first-writer-wins (same key replays byte-identical, exactly
 * one audit row), no double-spend (replay and race paths never touch
 * {@code saveAndFlush} or {@code record}), fail-closed (unknown keys and lost
 * races deny as {@code 422 INVALID_TRANSITION} with no writes).
 */
@ExtendWith(MockitoExtension.class)
class MemberVerificationRevokeBranchCloseoutTest {

    private static final String REASON = "New evidence needs a fresh review by the team.";

    @Mock private MemberRepository memberRepository;
    @Mock private MemberVerificationStatusRepository statusRepository;
    @Mock private SecurityUtils securityUtils;
    @Mock private JdbcTemplate jdbcTemplate;
    @Mock private MemberVerificationReviewIdempotencySupport reviewKeys;

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    private MemberVerificationRevokeService revokes() {
        return new MemberVerificationRevokeService(memberRepository, statusRepository,
                securityUtils, jdbcTemplate, reviewKeys);
    }

    private static void adminAuth() {
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken("cov-admin", null,
                        List.of(new SimpleGrantedAuthority("ROLE_ADMIN"))));
    }

    private static Map<String, Object> storedRow(LocalDateTime at, String envelope) {
        Map<String, Object> stored = new LinkedHashMap<>();
        stored.put("actor_id", 901L);
        stored.put("subject_member_id", 301L);
        stored.put("church_id", 1L);
        stored.put("prior_status", VERIFIED);
        stored.put("new_status", PENDING_VERIFICATION);
        stored.put("reason_text", envelope);
        stored.put("event_at", Timestamp.valueOf(at));
        return stored;
    }

    private AtomicReference<MemberVerificationStatus> stubScope(String current,
            int version) {
        adminAuth();
        AtomicReference<MemberVerificationStatus> holder =
                new AtomicReference<>(row(301L, current, version));
        when(memberRepository.findById(301L)).thenReturn(
                Optional.of(member(301L, 1L, MemberTier.VERIFIED_COMMUNICANT, 0L)));
        when(statusRepository.findById(301L))
                .thenAnswer(inv -> Optional.of(holder.get()));
        when(securityUtils.getCurrentMemberOrNull())
                .thenReturn(member(999L, 1L, MemberTier.GUEST, 0L));
        when(securityUtils.hasChurchScope(eq(1L), eq(true))).thenReturn(true);
        return holder;
    }

    private void stubLedgerRows(List<Map<String, Object>> first,
            List<Map<String, Object>> second) {
        if (second == null) {
            when(jdbcTemplate.queryForList(anyString(), anyLong(), anyString(),
                    anyString(), anyString(), anyString())).thenReturn(first);
        } else {
            when(jdbcTemplate.queryForList(anyString(), anyLong(), anyString(),
                    anyString(), anyString(), anyString()))
                    .thenReturn(first, second);
        }
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> invokeBuildReplay(String key) throws Exception {
        Method build = MemberVerificationRevokeService.class
                .getDeclaredMethod("buildRevokeReplay", Long.class, String.class);
        build.setAccessible(true);
        return (Map<String, Object>) build.invoke(revokes(), 301L, key);
    }

    @Test
    void recordedKeyHitReturnsStoredResultWithNoSecondAuditRow() {
        stubScope(PENDING_VERIFICATION, 4);
        when(reviewKeys.isOutcome(eq("k-hit"), eq(PENDING_VERIFICATION)))
                .thenReturn(true);
        LocalDateTime at = LocalDateTime.now().withSecond(0).withNano(0);
        stubLedgerRows(List.of(storedRow(at, MemberVerificationJson.envelope(
                List.of(REASON), List.of(), null, null, 1L))), null);

        Map<String, Object> replayed = revokes().revoke(301L, 1L, 3, REASON, "k-hit");

        assertEquals(301L, replayed.get("memberId"));
        assertEquals(VERIFIED, replayed.get("priorStatus"));
        assertEquals(PENDING_VERIFICATION, replayed.get("newStatus"));
        assertEquals(REASON, replayed.get("reason"));
        assertEquals(4, replayed.get("version"));
        verify(jdbcTemplate, never()).update(any(PreparedStatementCreator.class),
                any(KeyHolder.class));
        verify(statusRepository, never()).saveAndFlush(any());
        verify(memberRepository, never()).saveAndFlush(any());
        verify(reviewKeys, never()).record(any(), any(), any(), anyString(), anyString());
    }

    @Test
    void successThenRecordedReplayStaysByteIdenticalWithOneAuditRow() {
        AtomicReference<MemberVerificationStatus> current =
                stubScope(VERIFIED, 3);
        when(securityUtils.getCurrentUserIdOrNull()).thenReturn(901L);
        AtomicReference<LocalDateTime> effectiveAt = new AtomicReference<>();
        doAnswer(inv -> {
            KeyHolder keys = inv.getArgument(1);
            keys.getKeyList().add(Map.of("GENERATED_KEY", 60L));
            return 1;
        }).when(jdbcTemplate).update(any(PreparedStatementCreator.class),
                any(KeyHolder.class));
        when(statusRepository.saveAndFlush(any())).thenAnswer(inv -> {
            MemberVerificationStatus saved = inv.getArgument(0);
            effectiveAt.set(saved.getEffectiveAt());
            saved.setVersion(saved.getVersion() + 1);
            return saved;
        });
        when(memberRepository.saveAndFlush(any())).thenAnswer(inv -> inv.getArgument(0));
        when(reviewKeys.isOutcome(eq("k-pair"), eq(PENDING_VERIFICATION)))
                .thenReturn(true);
        when(jdbcTemplate.queryForList(anyString(), anyLong(), anyString(), anyString(),
                anyString(), anyString())).thenAnswer(inv -> List.of(storedRow(
                        effectiveAt.get(), MemberVerificationJson.envelope(
                                List.of(REASON), List.of(), null, null, 1L))));

        Map<String, Object> first = revokes().revoke(301L, 1L, 3, REASON, "k-pair");
        current.set(row(301L, PENDING_VERIFICATION, 4));
        Map<String, Object> second = revokes().revoke(301L, 1L, 3, REASON, "k-pair");

        assertEquals(first, second);
        assertEquals(new ArrayList<>(first.keySet()), new ArrayList<>(second.keySet()));
        verify(jdbcTemplate, times(1)).update(any(PreparedStatementCreator.class),
                any(KeyHolder.class));
        verify(statusRepository, times(1)).saveAndFlush(any());
    }

    @Test
    void recordedKeyWithoutLedgerRowFailsClosedAsInvalidTransition() {
        stubScope(PENDING_VERIFICATION, 3);
        when(reviewKeys.isOutcome(eq("k-ghost"), eq(PENDING_VERIFICATION)))
                .thenReturn(true);
        stubLedgerRows(List.of(), null);

        VerificationTransitionException denied = assertThrows(
                VerificationTransitionException.class,
                () -> revokes().revoke(301L, 1L, 3, REASON, "k-ghost"));

        assertEquals(PENDING_VERIFICATION, denied.getCurrentStatus());
        assertEquals(PENDING_VERIFICATION, denied.getRequestedStatus());
        verify(jdbcTemplate, never()).update(any(PreparedStatementCreator.class),
                any(KeyHolder.class));
        verify(statusRepository, never()).saveAndFlush(any());
    }

    @Test
    void unrecordedKeyWithLedgerRowReplaysWithNullReasonForEmptyReasons() {
        stubScope(PENDING_VERIFICATION, 5);
        LocalDateTime at = LocalDateTime.now().withSecond(0).withNano(0);
        stubLedgerRows(List.of(storedRow(at, MemberVerificationJson.envelope(
                List.of(), List.of(), null, null, 1L))), null);

        Map<String, Object> replayed = revokes().revoke(301L, 1L, 3, REASON, "k-raw");

        assertEquals(301L, replayed.get("memberId"));
        assertEquals(PENDING_VERIFICATION, replayed.get("newStatus"));
        assertNull(replayed.get("reason"));
        assertEquals(5, replayed.get("version"));
        verify(jdbcTemplate, never()).update(any(PreparedStatementCreator.class),
                any(KeyHolder.class));
        verify(statusRepository, never()).saveAndFlush(any());
    }

    @Test
    void nullAndBlankKeysReturnNullWithoutTouchingLedger() throws Exception {
        assertNull(invokeBuildReplay(null));
        assertNull(invokeBuildReplay("   "));
        verifyNoInteractions(jdbcTemplate);
    }

    @Test
    void auditRaceWithStoredRowReplaysWithNoSecondTransition() {
        stubScope(VERIFIED, 3);
        when(securityUtils.getCurrentUserIdOrNull()).thenReturn(901L);
        LocalDateTime at = LocalDateTime.now().withSecond(0).withNano(0);
        doThrow(new DataIntegrityViolationException("dup")).when(jdbcTemplate)
                .update(any(PreparedStatementCreator.class), any(KeyHolder.class));
        stubLedgerRows(List.of(storedRow(at, MemberVerificationJson.envelope(
                List.of(REASON), List.of(), null, null, 1L))), null);

        Map<String, Object> replayed = revokes().revoke(301L, 1L, 3, REASON, "k-race");

        assertEquals(301L, replayed.get("memberId"));
        assertEquals(REASON, replayed.get("reason"));
        assertEquals(3, replayed.get("version"));
        verify(statusRepository, never()).saveAndFlush(any());
        verify(memberRepository, never()).saveAndFlush(any());
        verify(reviewKeys, never()).record(any(), any(), any(), anyString(), anyString());
    }

    @Test
    void auditRaceWithoutStoredRowThrowsInvalidTransitionFailClosed() {
        stubScope(VERIFIED, 3);
        when(securityUtils.getCurrentUserIdOrNull()).thenReturn(901L);
        LocalDateTime at = LocalDateTime.now().withSecond(0).withNano(0);
        doThrow(new DataIntegrityViolationException("dup")).when(jdbcTemplate)
                .update(any(PreparedStatementCreator.class), any(KeyHolder.class));
        stubLedgerRows(List.of(storedRow(at, MemberVerificationJson.envelope(
                List.of(REASON), List.of(), null, null, 1L))), List.of());

        VerificationTransitionException denied = assertThrows(
                VerificationTransitionException.class,
                () -> revokes().revoke(301L, 1L, 3, REASON, "k-lost"));

        assertEquals(VERIFIED, denied.getCurrentStatus());
        assertEquals(PENDING_VERIFICATION, denied.getRequestedStatus());
        verify(statusRepository, never()).saveAndFlush(any());
        verify(memberRepository, never()).saveAndFlush(any());
        verify(reviewKeys, never()).record(any(), any(), any(), anyString(), anyString());
    }
}
