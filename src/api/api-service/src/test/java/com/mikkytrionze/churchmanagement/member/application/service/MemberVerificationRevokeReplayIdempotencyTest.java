package com.mikkytrionze.churchmanagement.member.application.service;

import static com.mikkytrionze.churchmanagement.member.application.service.VerificationReviewBranchCloseoutStoresTest.member;
import static com.mikkytrionze.churchmanagement.member.application.service.VerificationReviewBranchCloseoutStoresTest.row;
import static com.mikkytrionze.churchmanagement.member.domain.model.MemberVerificationStatus.PENDING_VERIFICATION;
import static com.mikkytrionze.churchmanagement.member.domain.model.MemberVerificationStatus.VERIFIED;
import static org.junit.jupiter.api.Assertions.assertEquals;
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

import com.mikkytrionze.churchmanagement.member.application.service.MemberVerificationExceptions.VerificationTransitionException;
import com.mikkytrionze.churchmanagement.member.domain.enums.MemberTier;
import com.mikkytrionze.churchmanagement.member.domain.model.MemberVerificationStatus;
import com.mikkytrionze.churchmanagement.member.domain.repository.MemberRepository;
import com.mikkytrionze.churchmanagement.member.domain.repository.MemberVerificationStatusRepository;
import com.mikkytrionze.churchmanagement.shared.security.SecurityUtils;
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
 * ASD-STE100 (odin M1): a same-key revoke retry after success must replay the
 * stored {@code SUCCESS} audit result byte-identical (current version stamped)
 * with no second audit row. Unknown keys on a non-verified member still fail
 * closed as {@code INVALID_TRANSITION}.
 */
@ExtendWith(MockitoExtension.class)
class MemberVerificationRevokeReplayIdempotencyTest {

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

    private static Map<String, Object> storedRevokeRow(LocalDateTime at) {
        Map<String, Object> stored = new LinkedHashMap<>();
        stored.put("actor_id", 901L);
        stored.put("subject_member_id", 301L);
        stored.put("church_id", 1L);
        stored.put("prior_status", VERIFIED);
        stored.put("new_status", PENDING_VERIFICATION);
        stored.put("reason_text",
                "{\"reasons\":[\"" + REASON + "\"],\"correctionSteps\":[]}");
        stored.put("event_at", Timestamp.valueOf(at));
        return stored;
    }

    private AtomicReference<MemberVerificationStatus> stubRevokeScope(
            MemberVerificationStatus current) {
        adminAuth();
        AtomicReference<MemberVerificationStatus> holder = new AtomicReference<>(current);
        when(memberRepository.findById(301L)).thenReturn(
                Optional.of(member(301L, 1L, MemberTier.VERIFIED_COMMUNICANT, 0L)));
        when(statusRepository.findById(301L))
                .thenAnswer(inv -> Optional.of(holder.get()));
        when(securityUtils.getCurrentMemberOrNull())
                .thenReturn(member(999L, 1L, MemberTier.GUEST, 0L));
        when(securityUtils.hasChurchScope(eq(1L), eq(true))).thenReturn(true);
        return holder;
    }

    @Test
    void sameKeyRetryAfterSuccessReturnsByteIdenticalBodyWithNoSecondAuditRow() {
        AtomicReference<MemberVerificationStatus> current =
                stubRevokeScope(row(301L, VERIFIED, 3));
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
        when(jdbcTemplate.queryForList(anyString(), anyLong(), anyString(), anyString(),
                anyString(), anyString())).thenAnswer(inv -> List.of(
                        storedRevokeRow(effectiveAt.get())));

        Map<String, Object> first = revokes().revoke(301L, 1L, 3, REASON, "k-same");
        current.set(row(301L, PENDING_VERIFICATION, 4));
        Map<String, Object> second = revokes().revoke(301L, 1L, 3, REASON, "k-same");

        assertEquals(first, second);
        assertEquals(new ArrayList<>(first.keySet()), new ArrayList<>(second.keySet()));
        assertEquals(first.toString(), second.toString());
        assertEquals(4, second.get("version"));
        verify(jdbcTemplate, times(1)).update(any(PreparedStatementCreator.class),
                any(KeyHolder.class));
        verify(statusRepository, times(1)).saveAndFlush(any());
        verify(memberRepository, times(1)).saveAndFlush(any());
    }

    @Test
    void concurrentDuplicateRaceReplaysStoredResultWithNoSecondTransition() {
        stubRevokeScope(row(301L, VERIFIED, 3));
        when(securityUtils.getCurrentUserIdOrNull()).thenReturn(901L);
        LocalDateTime at = LocalDateTime.now().withSecond(0).withNano(0);
        doThrow(new DataIntegrityViolationException("dup")).when(jdbcTemplate)
                .update(any(PreparedStatementCreator.class), any(KeyHolder.class));
        when(jdbcTemplate.queryForList(anyString(), anyLong(), anyString(), anyString(),
                anyString(), anyString())).thenReturn(List.of(storedRevokeRow(at)));

        Map<String, Object> replayed =
                revokes().revoke(301L, 1L, 3, REASON, "k-race");

        assertEquals(301L, replayed.get("memberId"));
        assertEquals(1L, replayed.get("churchId"));
        assertEquals(VERIFIED, replayed.get("priorStatus"));
        assertEquals(PENDING_VERIFICATION, replayed.get("newStatus"));
        assertEquals(901L, replayed.get("actor"));
        assertEquals(at.toString(), replayed.get("effectiveTime"));
        assertEquals(REASON, replayed.get("reason"));
        assertEquals(3, replayed.get("version"));
        verify(statusRepository, never()).saveAndFlush(any());
        verify(memberRepository, never()).saveAndFlush(any());
        verify(reviewKeys, never()).record(any(), any(), any(), anyString(), anyString());
    }

    @Test
    void unrecordedKeyOnPendingStillFailsClosedAsInvalidTransition() {
        stubRevokeScope(row(301L, PENDING_VERIFICATION, 3));
        when(jdbcTemplate.queryForList(anyString(), anyLong(), anyString(), anyString(),
                anyString(), anyString())).thenReturn(List.of());

        VerificationTransitionException denied = assertThrows(
                VerificationTransitionException.class,
                () -> revokes().revoke(301L, 1L, 3, REASON, "k-unknown"));

        assertEquals(PENDING_VERIFICATION, denied.getCurrentStatus());
        verify(jdbcTemplate, never()).update(any(PreparedStatementCreator.class),
                any(KeyHolder.class));
        verify(statusRepository, never()).saveAndFlush(any());
    }
}
