package com.mikkytrionze.churchmanagement.member.application.service;

import static com.mikkytrionze.churchmanagement.member.application.service.VerificationReviewBranchCloseoutStoresTest.member;
import static com.mikkytrionze.churchmanagement.member.application.service.VerificationReviewBranchCloseoutStoresTest.row;
import static com.mikkytrionze.churchmanagement.member.domain.model.MemberVerificationStatus.ONBOARDING_INCOMPLETE;
import static com.mikkytrionze.churchmanagement.member.domain.model.MemberVerificationStatus.PENDING_VERIFICATION;
import static com.mikkytrionze.churchmanagement.member.domain.model.MemberVerificationStatus.REJECTED;
import static com.mikkytrionze.churchmanagement.member.domain.model.MemberVerificationStatus.VERIFIED;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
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
import static org.mockito.Mockito.when;

import com.mikkytrionze.churchmanagement.member.application.service.MemberVerificationExceptions.VerificationBadRequestException;
import com.mikkytrionze.churchmanagement.member.application.service.MemberVerificationExceptions.VerificationConflictException;
import com.mikkytrionze.churchmanagement.member.application.service.MemberVerificationExceptions.VerificationCrossChurchException;
import com.mikkytrionze.churchmanagement.member.application.service.MemberVerificationExceptions.VerificationTransitionException;
import com.mikkytrionze.churchmanagement.member.application.service.MemberVerificationExceptions.VerificationValidationException;
import com.mikkytrionze.churchmanagement.member.domain.enums.MemberTier;
import com.mikkytrionze.churchmanagement.member.domain.model.Member;
import com.mikkytrionze.churchmanagement.member.domain.model.MemberVerificationStatus;
import com.mikkytrionze.churchmanagement.member.domain.repository.MemberRepository;
import com.mikkytrionze.churchmanagement.member.domain.repository.MemberVerificationStatusRepository;
import com.mikkytrionze.churchmanagement.shared.security.SecurityUtils;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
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
 * Branch closeout part 2 for the verification review stores
 * (026-member-verification-review): versioned approve/reject decisions and
 * admin revoke. Pins optimistic-locking conflicts, same-key replays with no
 * second transition, and fail-closed guards.
 */
@ExtendWith(MockitoExtension.class)
class VerificationReviewBranchCloseoutStoresPart2Test {

    @Mock private MemberRepository memberRepository;
    @Mock private MemberVerificationStatusRepository statusRepository;
    @Mock private SecurityUtils securityUtils;
    @Mock private JdbcTemplate jdbcTemplate;
    @Mock private MemberVerificationReviewIdempotencySupport reviewKeys;

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    private MemberVerificationDecisionService decisions() {
        return new MemberVerificationDecisionService(memberRepository, statusRepository, securityUtils, jdbcTemplate, reviewKeys);
    }

    private MemberVerificationRevokeService revokes() {
        return new MemberVerificationRevokeService(memberRepository, statusRepository, securityUtils, jdbcTemplate, reviewKeys);
    }

    private static void adminAuth() {
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken("cov-admin", null,
                        List.of(new SimpleGrantedAuthority("ROLE_ADMIN"))));
    }

    private void auditOk(long generatedId) {
        doAnswer(inv -> { KeyHolder k = inv.getArgument(1);
            k.getKeyList().add(Map.of("GENERATED_KEY", generatedId)); return 1;
        }).when(jdbcTemplate).update(any(PreparedStatementCreator.class), any(KeyHolder.class));
    }

    private static Map<String, Object> storedReplay(String prior, String next, String reasonText) {
        Map<String, Object> stored = new LinkedHashMap<>();
        stored.put("actor_id", 901L); stored.put("subject_member_id", 301L);
        stored.put("church_id", 1L); stored.put("prior_status", prior);
        stored.put("new_status", next); stored.put("reason_text", reasonText);
        stored.put("event_at", Timestamp.valueOf(LocalDateTime.now().withSecond(0).withNano(0)));
        return stored;
    }

    private void stubDecisionScope(MemberVerificationStatus statusRow) {
        adminAuth();
        when(memberRepository.findById(301L)).thenReturn(Optional.of(member(301L, 1L, MemberTier.GUEST, 0L)));
        when(statusRepository.findById(301L)).thenAnswer(inv -> Optional.of(
                row(statusRow.getMemberId(), statusRow.getStatus(), statusRow.getVersion())));
        when(securityUtils.getCurrentMemberOrNull()).thenReturn(member(999L, 1L, MemberTier.GUEST, 0L));
        when(securityUtils.hasChurchScope(eq(1L), eq(true))).thenReturn(true);
        when(securityUtils.getCurrentUserIdOrNull()).thenReturn(901L);
    }

    @Test
    void decisionHappyPathsWriteOnceEach() {
        stubDecisionScope(row(301L, PENDING_VERIFICATION, 2));
        auditOk(50L);
        when(statusRepository.saveAndFlush(any())).thenAnswer(inv -> inv.getArgument(0));

        Map<String, Object> approved = decisions().approve(301L, 1L, 2, "looks good", "k-1");
        assertEquals(VERIFIED, approved.get("newStatus"));
        assertEquals(PENDING_VERIFICATION, approved.get("priorStatus"));
        assertEquals(901L, approved.get("actor"));
        assertEquals("looks good", approved.get("note"));
        assertEquals(2, approved.get("version"));
        Map<String, Object> noNote = decisions().approve(301L, 1L, 2, null, "k-2");
        assertFalse(noNote.containsKey("note"));
        Map<String, Object> blankNote = decisions().approve(301L, 1L, 2, "  ", "k-3");
        assertFalse(blankNote.containsKey("note"));
        assertThrows(VerificationValidationException.class, () -> decisions().reject(301L, 1L,
                2, List.of(), List.of("Upload a valid identity document"), "k-e"));
        assertThrows(VerificationValidationException.class, () -> decisions().reject(301L, 1L,
                2, List.of("short"), List.of("Upload a valid identity document"), "k-e"));
        Map<String, Object> rejected = decisions().reject(301L, 1L, 2,
                List.of("Submitted identity documents were incomplete"),
                List.of("Upload a valid identity document"), "k-e");
        assertEquals(REJECTED, rejected.get("newStatus"));
        assertEquals(List.of("Submitted identity documents were incomplete"),
                rejected.get("reasons"));
        assertEquals(2, rejected.get("version"));
        verify(jdbcTemplate, times(4)).update(any(PreparedStatementCreator.class),
                any(KeyHolder.class));
        verify(reviewKeys, times(3)).record(eq(1L), eq(301L), eq(901L), anyString(),
                eq(VERIFIED));
        verify(reviewKeys, times(1)).record(eq(1L), eq(301L), eq(901L), eq("k-e"), eq(REJECTED));
    }

    @Test
    void approveReplayBranchesResolveStoredWithoutSecondWrite() {
        adminAuth();
        MemberVerificationStatus verified = row(301L, VERIFIED, 4);
        MemberVerificationStatus pending = row(301L, PENDING_VERIFICATION, 2);
        when(memberRepository.findById(301L)).thenReturn(
                Optional.of(member(301L, 1L, MemberTier.GUEST, 0L)));
        when(statusRepository.findById(301L)).thenReturn(Optional.of(verified),
                Optional.of(verified), Optional.of(pending), Optional.of(pending),
                Optional.of(pending), Optional.of(pending));
        when(securityUtils.getCurrentMemberOrNull()).thenReturn(
                member(999L, 1L, MemberTier.GUEST, 0L));
        when(securityUtils.hasChurchScope(eq(1L), eq(true))).thenReturn(true);
        when(securityUtils.getCurrentUserIdOrNull()).thenReturn(901L);
        when(reviewKeys.isOutcome(eq("k-r"), eq(VERIFIED))).thenReturn(true);
        Map<String, Object> stored = storedReplay(PENDING_VERIFICATION, VERIFIED,
                "{\"reasons\":[],\"correctionSteps\":[],\"note\":\"second look confirms\"}");
        when(jdbcTemplate.queryForList(anyString(), anyLong(), anyString(), anyString(),
                anyString(), anyString())).thenReturn(List.of(stored));
        doThrow(new DataIntegrityViolationException("dup")).when(jdbcTemplate)
                .update(any(PreparedStatementCreator.class), any(KeyHolder.class));

        Map<String, Object> replayed = decisions().approve(301L, 1L, 9, "anything", "k-r");
        assertEquals(VERIFIED, replayed.get("newStatus"));
        assertEquals("second look confirms", replayed.get("note"));
        assertEquals(4, replayed.get("version"));
        Map<String, Object> raced = decisions().approve(301L, 1L, 2, "n", "k-race");
        assertEquals(VERIFIED, raced.get("newStatus"));
        assertEquals(2, raced.get("version"));
        verify(statusRepository, never()).saveAndFlush(any());
        verify(memberRepository, never()).saveAndFlush(any());
        verify(reviewKeys, never()).record(any(), any(), any(), anyString(), anyString());
    }

    @Test
    void approveGuardsAndVersionGatesFailClosed() {
        assertThrows(VerificationBadRequestException.class,
                () -> decisions().approve(301L, 1L, 1, "n", "  "));
        assertThrows(VerificationBadRequestException.class,
                () -> decisions().approve(301L, 1L, null, "n", "k"));
        assertThrows(VerificationBadRequestException.class,
                () -> decisions().approve(301L, 1L, 0, "n", "k"));
        adminAuth();
        when(memberRepository.findById(301L)).thenReturn(
                Optional.of(member(301L, 2L, MemberTier.GUEST, 0L)),
                Optional.of(member(301L, 1L, MemberTier.GUEST, 0L)));
        assertThrows(VerificationCrossChurchException.class,
                () -> decisions().approve(301L, 1L, 1, "n", "k"));
        MemberVerificationStatus stale = row(301L, PENDING_VERIFICATION, 5);
        MemberVerificationStatus nullVer = row(301L, PENDING_VERIFICATION, null);
        when(statusRepository.findById(301L)).thenReturn(Optional.empty(), Optional.empty(),
                Optional.empty(), Optional.of(stale), Optional.of(stale), Optional.of(stale),
                Optional.of(nullVer), Optional.of(nullVer), Optional.of(nullVer));
        when(securityUtils.getCurrentMemberOrNull()).thenReturn(
                member(999L, 1L, MemberTier.GUEST, 0L));
        when(securityUtils.hasChurchScope(eq(1L), eq(true))).thenReturn(true);
        when(securityUtils.getCurrentUserIdOrNull()).thenReturn(901L);
        auditOk(51L);

        VerificationTransitionException missing = assertThrows(
                VerificationTransitionException.class,
                () -> decisions().approve(301L, 1L, 1, "n", "k-x"));
        assertEquals(ONBOARDING_INCOMPLETE, missing.getCurrentStatus());
        VerificationConflictException staleConflict = assertThrows(
                VerificationConflictException.class,
                () -> decisions().approve(301L, 1L, 2, "n", "k-s"));
        assertEquals(Integer.valueOf(5), staleConflict.getCurrentVersion());
        VerificationConflictException nullConflict = assertThrows(
                VerificationConflictException.class,
                () -> decisions().approve(301L, 1L, 1, "n", "k-n"));
        assertEquals(null, nullConflict.getCurrentVersion());
        verify(jdbcTemplate, times(2)).update(any(PreparedStatementCreator.class),
                any(KeyHolder.class));
    }

    @Test
    void revokeHappyBothTierSyncBranches() {
        adminAuth();
        Member downgraded = member(301L, 1L, MemberTier.VERIFIED_COMMUNICANT, null);
        when(memberRepository.findById(301L)).thenReturn(Optional.of(downgraded));
        when(memberRepository.findById(302L)).thenReturn(
                Optional.of(member(302L, 1L, MemberTier.STANDARD_MEMBER, 7L)));
        when(statusRepository.findById(301L)).thenReturn(
                Optional.of(row(301L, VERIFIED, 3)));
        when(statusRepository.findById(302L)).thenReturn(
                Optional.of(row(302L, VERIFIED, 5)));
        when(securityUtils.getCurrentMemberOrNull()).thenReturn(
                member(999L, 1L, MemberTier.GUEST, 0L));
        when(securityUtils.hasChurchScope(eq(1L), eq(true))).thenReturn(true);
        when(securityUtils.getCurrentUserIdOrNull()).thenReturn(901L);
        auditOk(60L);
        when(statusRepository.saveAndFlush(any())).thenAnswer(inv -> inv.getArgument(0));
        when(memberRepository.saveAndFlush(any())).thenAnswer(inv -> inv.getArgument(0));

        Map<String, Object> down = revokes().revoke(301L, 1L, 3,
                "The member submitted a fraudulent document set", "k-v1");
        assertEquals(PENDING_VERIFICATION, down.get("newStatus"));
        assertEquals(VERIFIED, down.get("priorStatus"));
        assertEquals(3, down.get("version"));
        assertEquals(MemberTier.STANDARD_MEMBER, downgraded.getTier());
        assertEquals(1L, downgraded.getTierVersion());
        Map<String, Object> kept = revokes().revoke(302L, 1L, 5,
                "The member submitted a fraudulent document set", "k-v2");
        assertEquals(PENDING_VERIFICATION, kept.get("newStatus"));
        verify(memberRepository, times(1)).saveAndFlush(any());
    }

    @Test
    void revokeGatesAndDuplicateRaceFailClosed() {
        adminAuth();
        when(memberRepository.findById(301L)).thenReturn(Optional.of(
                member(301L, 1L, MemberTier.VERIFIED_COMMUNICANT, 0L)));
        MemberVerificationStatus pending = row(301L, PENDING_VERIFICATION, 3);
        MemberVerificationStatus verified = row(301L, VERIFIED, 3);
        when(statusRepository.findById(301L)).thenReturn(Optional.of(pending),
                Optional.of(verified), Optional.of(verified), Optional.of(verified),
                Optional.of(verified), Optional.of(verified), Optional.of(verified),
                Optional.of(verified), Optional.of(verified), Optional.of(verified));
        when(securityUtils.getCurrentMemberOrNull()).thenReturn(
                member(999L, 1L, MemberTier.GUEST, 0L));
        when(securityUtils.hasChurchScope(eq(1L), eq(true))).thenReturn(true);
        when(securityUtils.getCurrentUserIdOrNull()).thenReturn(901L);
        doThrow(new DataIntegrityViolationException("dup")).when(jdbcTemplate)
                .update(any(PreparedStatementCreator.class), any(KeyHolder.class));
        Map<String, Object> stored = storedReplay(VERIFIED,
                PENDING_VERIFICATION,
                "{\"reasons\":[\"The member submitted a fraudulent document set\"],"
                        + "\"correctionSteps\":[],\"roles\":[],\"scope\":\"church:1\"}");
        when(jdbcTemplate.queryForList(anyString(), anyLong(), anyString(), anyString(),
                anyString(), anyString())).thenAnswer(inv -> {
            String key = inv.getArgument(5);
            if ("k-race".equals(key)) {
                return List.of(stored);
            }
            return List.of();
        });

        VerificationTransitionException transition = assertThrows(
                VerificationTransitionException.class, () -> revokes().revoke(301L, 1L, 3,
                        "The member submitted a fraudulent document set", "k-g1"));
        assertEquals(PENDING_VERIFICATION, transition.getCurrentStatus());
        VerificationConflictException conflict = assertThrows(
                VerificationConflictException.class, () -> revokes().revoke(301L, 1L, 9,
                        "The member submitted a fraudulent document set", "k-g2"));
        assertEquals(Integer.valueOf(3), conflict.getCurrentVersion());
        assertThrows(VerificationValidationException.class, () -> revokes().revoke(301L, 1L,
                3, null, "k-g3"));
        assertThrows(VerificationValidationException.class, () -> revokes().revoke(301L, 1L,
                3, "short", "k-g4"));
        assertThrows(VerificationBadRequestException.class, () -> revokes().revoke(301L, 1L,
                3, "The member submitted a fraudulent document set", " "));
        Map<String, Object> replayed = revokes().revoke(301L, 1L, 3,
                "The member submitted a fraudulent document set", "k-race");
        assertEquals(301L, replayed.get("memberId"));
        assertEquals(1L, replayed.get("churchId"));
        assertEquals(VERIFIED, replayed.get("priorStatus"));
        assertEquals(PENDING_VERIFICATION, replayed.get("newStatus"));
        assertEquals(901L, replayed.get("actor"));
        assertEquals(MemberVerificationJson.toTimestampString(stored.get("event_at")),
                replayed.get("effectiveTime"));
        assertEquals("The member submitted a fraudulent document set",
                replayed.get("reason"));
        assertEquals(3, replayed.get("version"));
        verify(statusRepository, never()).saveAndFlush(any());
        verify(memberRepository, never()).saveAndFlush(any());
        verify(reviewKeys, never()).record(any(), any(), any(), anyString(), anyString());
    }
}
