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
import static org.mockito.Mockito.when;

import com.mikkytrionze.churchmanagement.member.application.service.MemberVerificationExceptions.VerificationAdminOnlyException;
import com.mikkytrionze.churchmanagement.member.application.service.MemberVerificationExceptions.VerificationCrossChurchException;
import com.mikkytrionze.churchmanagement.member.application.service.MemberVerificationExceptions.VerificationSubjectNotFoundException;
import com.mikkytrionze.churchmanagement.member.application.service.MemberVerificationExceptions.VerificationTransitionException;
import com.mikkytrionze.churchmanagement.member.application.service.MemberVerificationExceptions.VerificationValidationException;
import com.mikkytrionze.churchmanagement.member.domain.enums.MemberTier;
import com.mikkytrionze.churchmanagement.member.domain.model.MemberVerificationStatus;
import com.mikkytrionze.churchmanagement.member.domain.repository.MemberRepository;
import com.mikkytrionze.churchmanagement.member.domain.repository.MemberVerificationStatusRepository;
import com.mikkytrionze.churchmanagement.shared.security.SecurityUtils;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.Arrays;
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
 * Branch closeout for {@link MemberVerificationLegacyDecisions}
 * (026-member-verification-review, ASD-STE100): legacy approve/reject
 * replay, note/reason envelope, transition-gate, and audit-race branches.
 * Recorded-key repeats return the stored result; keyless repeats on a moved
 * member fail as invalid transitions; the audit race replays with no write.
 */
@ExtendWith(MockitoExtension.class)
class VerificationReviewBranchCloseoutLegacyTest {

    @Mock private MemberRepository memberRepository;
    @Mock private MemberVerificationStatusRepository statusRepository;
    @Mock private SecurityUtils securityUtils;
    @Mock private JdbcTemplate jdbcTemplate;
    @Mock private MemberVerificationReviewIdempotencySupport reviewKeys;

    @AfterEach
    void clearPrincipal() {
        SecurityContextHolder.clearContext();
    }

    private MemberVerificationLegacyDecisions service() {
        return new MemberVerificationLegacyDecisions(memberRepository, statusRepository,
                securityUtils, jdbcTemplate, reviewKeys);
    }

    private static void adminAuth() {
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken("cov-admin", null,
                        List.of(new SimpleGrantedAuthority("ROLE_ADMIN"))));
    }

    private static Map<String, Object> storedRow(String prior, String next, String reasonText) {
        Map<String, Object> stored = new LinkedHashMap<>();
        stored.put("actor_id", 901L);
        stored.put("subject_member_id", 301L);
        stored.put("church_id", 1L);
        stored.put("prior_status", prior);
        stored.put("new_status", next);
        stored.put("reason_text", reasonText);
        stored.put("event_at", Timestamp.valueOf(LocalDateTime.now().withSecond(0).withNano(0)));
        return stored;
    }

    private void stubDecisionScope(MemberVerificationStatus status) {
        when(memberRepository.findById(301L)).thenAnswer(
                inv -> Optional.of(member(301L, 1L, MemberTier.GUEST, 0L)));
        when(statusRepository.findById(301L)).thenAnswer(inv -> Optional.of(
                row(status.getMemberId(), status.getStatus(), status.getVersion())));
        when(securityUtils.getCurrentMemberOrNull())
                .thenReturn(member(999L, 1L, MemberTier.GUEST, 0L));
        when(securityUtils.hasChurchScope(eq(1L), eq(true))).thenReturn(true);
    }

    private void auditOk(long generatedId) {
        doAnswer(inv -> {
            KeyHolder keys = inv.getArgument(1);
            keys.getKeyList().add(Map.of("GENERATED_KEY", generatedId));
            return 1;
        }).when(jdbcTemplate).update(any(PreparedStatementCreator.class), any(KeyHolder.class));
    }

    @Test
    void approveReplayHitsKeepFirstWithoutSecondTransition() {
        adminAuth();
        stubDecisionScope(row(301L, VERIFIED, 4));
        when(reviewKeys.isOutcome(eq("k-approve"), eq(VERIFIED))).thenReturn(true);
        when(jdbcTemplate.queryForList(anyString(), anyLong(), anyString(), anyString(),
                anyString(), anyString())).thenReturn(List.of(storedRow(PENDING_VERIFICATION,
                        VERIFIED, "{\"note\":\"second look confirms\"}")));
        Map<String, Object> recorded = service().approve(301L, 1L, "anything", "k-approve");
        assertEquals(VERIFIED, recorded.get("newStatus"));
        assertEquals("second look confirms", recorded.get("note"));
        when(reviewKeys.isOutcome(eq("k-approve-2"), eq(VERIFIED))).thenReturn(true);
        when(jdbcTemplate.queryForList(anyString(), anyLong(), anyString(), anyString(),
                anyString(), anyString())).thenReturn(List.of(), List.of(
                        storedRow(PENDING_VERIFICATION, VERIFIED, "{\"note\":\"stored win\"}")));
        Map<String, Object> missedThenHit = service().approve(301L, 1L, "x", "k-approve-2");
        assertEquals("stored win", missedThenHit.get("note"));
        when(jdbcTemplate.queryForList(anyString(), anyLong(), anyString(), anyString(),
                anyString(), anyString())).thenReturn(List.of(
                        storedRow(PENDING_VERIFICATION, VERIFIED, "{\"note\":\"ok\"}")));
        Map<String, Object> unrecorded = service().approve(301L, 1L, "y", "k-unrecorded");
        assertEquals(VERIFIED, unrecorded.get("newStatus"));
        assertEquals("ok", unrecorded.get("note"));
        verify(jdbcTemplate, never()).update(any(PreparedStatementCreator.class),
                any(KeyHolder.class));
        verify(statusRepository, never()).saveAndFlush(any());
        verify(memberRepository, never()).saveAndFlush(any());
        verify(reviewKeys, never()).record(any(), any(), any(), anyString(), anyString());
    }

    @Test
    void approveNoteEnvelopeAndAuditRaceBranches() {
        adminAuth();
        stubDecisionScope(row(301L, PENDING_VERIFICATION, 2));
        when(securityUtils.getCurrentUserIdOrNull()).thenReturn(901L);
        when(jdbcTemplate.queryForList(anyString(), anyLong(), anyString(), anyString(),
                anyString(), anyString())).thenReturn(List.of());
        auditOk(62L);
        when(statusRepository.saveAndFlush(any())).thenAnswer(inv -> inv.getArgument(0));
        assertEquals("Identity confirmed",
                service().approve(301L, 1L, "Identity confirmed", "k-n1").get("note"));
        when(reviewKeys.isOutcome(eq("k-n2"), eq(VERIFIED))).thenReturn(true);
        assertFalse(service().approve(301L, 1L, null, "k-n2").containsKey("note"));
        assertFalse(service().approve(301L, 1L, "   ", "k-n3").containsKey("note"));
        when(jdbcTemplate.queryForList(anyString(), anyLong(), anyString(), anyString(),
                anyString(), anyString())).thenReturn(List.of(), List.of(
                        storedRow(PENDING_VERIFICATION, VERIFIED, "{\"note\":\"raced win\"}")));
        doThrow(new DataIntegrityViolationException("dup")).when(jdbcTemplate)
                .update(any(PreparedStatementCreator.class), any(KeyHolder.class));
        assertEquals("raced win", service().approve(301L, 1L, "n", "k-race").get("note"));
        verify(jdbcTemplate, times(4)).update(any(PreparedStatementCreator.class),
                any(KeyHolder.class));
        verify(reviewKeys, times(3)).record(eq(1L), eq(301L), eq(901L), anyString(), eq(VERIFIED));
        verify(statusRepository, times(3)).saveAndFlush(any());
    }

    @Test
    void approveDenialsFailClosedWithoutLedgerWrite() {
        assertThrows(VerificationValidationException.class,
                () -> service().approve(null, 1L, "n", "k"));
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken("principal", null,
                        List.of(new SimpleGrantedAuthority("ROLE_USER"))));
        assertThrows(VerificationAdminOnlyException.class,
                () -> service().approve(301L, 1L, "n", "k"));
        adminAuth();
        when(memberRepository.findById(301L)).thenReturn(Optional.empty(),
                Optional.of(member(301L, 2L, MemberTier.GUEST, 0L)),
                Optional.of(member(301L, 1L, MemberTier.GUEST, 0L)),
                Optional.of(member(301L, 1L, MemberTier.GUEST, 0L)));
        assertThrows(VerificationSubjectNotFoundException.class,
                () -> service().approve(301L, 1L, "n", "k"));
        assertThrows(VerificationCrossChurchException.class,
                () -> service().approve(301L, 1L, "n", "k"));
        when(securityUtils.getCurrentMemberOrNull())
                .thenReturn(member(999L, 1L, MemberTier.GUEST, 0L));
        when(securityUtils.hasChurchScope(eq(1L), eq(true))).thenReturn(true);
        when(statusRepository.findById(301L)).thenReturn(
                Optional.of(row(301L, VERIFIED, 4)), Optional.of(row(301L, VERIFIED, 4)));
        when(jdbcTemplate.queryForList(anyString(), anyLong(), anyString(), anyString(),
                anyString(), anyString())).thenReturn(List.of());
        assertThrows(VerificationTransitionException.class,
                () -> service().approve(301L, 1L, "n", null));
        assertThrows(VerificationTransitionException.class,
                () -> service().approve(301L, 1L, "n", "k-fresh"));
        verify(jdbcTemplate, never()).update(any(PreparedStatementCreator.class),
                any(KeyHolder.class));
        verify(statusRepository, never()).saveAndFlush(any());
        verify(reviewKeys, never()).record(any(), any(), any(), anyString(), anyString());
    }

    @Test
    void rejectReplayHitsKeepFirstWithoutSecondTransition() {
        adminAuth();
        stubDecisionScope(row(301L, REJECTED, 4));
        when(reviewKeys.isOutcome(eq("k-reject"), eq(REJECTED))).thenReturn(true);
        when(jdbcTemplate.queryForList(anyString(), anyLong(), anyString(), anyString(),
                anyString(), anyString())).thenReturn(List.of(storedRow(PENDING_VERIFICATION,
                        REJECTED, "{\"reasons\":[\"National ID photo is unreadable\"],"
                                + "\"correctionSteps\":[\"Upload a valid identity document\"]}")));
        Map<String, Object> recorded = service().reject(301L, 1L, List.of("x"), List.of("y"),
                "k-reject");
        assertEquals(List.of("National ID photo is unreadable"), recorded.get("reasons"));
        assertEquals(List.of("Upload a valid identity document"), recorded.get("correctionSteps"));
        when(reviewKeys.isOutcome(eq("k-reject-2"), eq(REJECTED))).thenReturn(true);
        when(jdbcTemplate.queryForList(anyString(), anyLong(), anyString(), anyString(),
                anyString(), anyString())).thenReturn(List.of(), List.of(
                        storedRow(PENDING_VERIFICATION, REJECTED,
                                "{\"reasons\":[\"National ID photo is unreadable\"],"
                                        + "\"correctionSteps\":[\"Upload a valid identity document\"]}")));
        Map<String, Object> missedThenHit = service().reject(301L, 1L, List.of("x"),
                List.of("y"), "k-reject-2");
        assertEquals(REJECTED, missedThenHit.get("newStatus"));
        when(jdbcTemplate.queryForList(anyString(), anyLong(), anyString(), anyString(),
                anyString(), anyString())).thenReturn(List.of(storedRow(PENDING_VERIFICATION,
                        REJECTED, "{\"reasons\":[\"National ID photo is unreadable\"],"
                                + "\"correctionSteps\":[\"Upload a valid identity document\"]}")));
        Map<String, Object> unrecorded = service().reject(301L, 1L, List.of("x"), List.of("y"),
                "k-unrecorded");
        assertEquals(REJECTED, unrecorded.get("newStatus"));
        assertEquals(901L, unrecorded.get("actor"));
        verify(jdbcTemplate, never()).update(any(PreparedStatementCreator.class),
                any(KeyHolder.class));
        verify(statusRepository, never()).saveAndFlush(any());
        verify(reviewKeys, never()).record(any(), any(), any(), anyString(), anyString());
    }

    @Test
    void rejectValidationHappyRaceAndGateBranches() {
        adminAuth();
        stubDecisionScope(row(301L, PENDING_VERIFICATION, 2));
        when(securityUtils.getCurrentUserIdOrNull()).thenReturn(901L);
        when(jdbcTemplate.queryForList(anyString(), anyLong(), anyString(), anyString(),
                anyString(), anyString())).thenReturn(List.of());
        assertThrows(VerificationValidationException.class, () -> service().reject(301L, 1L,
                List.of(), List.of("Upload a valid identity document"), "k-e1"));
        assertThrows(VerificationValidationException.class, () -> service().reject(301L, 1L,
                Arrays.asList("   ", null), List.of("Upload a valid identity document"), "k-e2"));
        auditOk(63L);
        when(statusRepository.saveAndFlush(any())).thenAnswer(inv -> inv.getArgument(0));
        Map<String, Object> rejected = service().reject(301L, 1L,
                List.of("National ID photo is unreadable"),
                List.of("Upload a valid identity document", " "), "k-ok");
        assertEquals(REJECTED, rejected.get("newStatus"));
        assertEquals(List.of("National ID photo is unreadable"), rejected.get("reasons"));
        assertEquals(List.of("Upload a valid identity document"), rejected.get("correctionSteps"));
        assertNotNull(rejected.get("effectiveTime"));
        when(reviewKeys.isOutcome(eq("k-race"), eq(REJECTED))).thenReturn(true);
        when(jdbcTemplate.queryForList(anyString(), anyLong(), anyString(), anyString(),
                anyString(), anyString())).thenReturn(List.of(storedRow(PENDING_VERIFICATION,
                        REJECTED, "{\"reasons\":[\"National ID photo is unreadable\"],"
                                + "\"correctionSteps\":[\"Upload a valid identity document\"]}")),
                        List.of(storedRow(PENDING_VERIFICATION, REJECTED,
                                "{\"reasons\":[\"National ID photo is unreadable\"],"
                                        + "\"correctionSteps\":[\"Upload a valid identity document\"]}")));
        doThrow(new DataIntegrityViolationException("dup")).when(jdbcTemplate)
                .update(any(PreparedStatementCreator.class), any(KeyHolder.class));
        Map<String, Object> raced = service().reject(301L, 1L,
                List.of("National ID photo is unreadable"),
                List.of("Upload a valid identity document"), "k-race");
        assertEquals(REJECTED, raced.get("newStatus"));
        assertEquals(List.of("National ID photo is unreadable"), raced.get("reasons"));
        when(statusRepository.findById(301L)).thenReturn(Optional.of(row(301L, VERIFIED, 4)));
        when(jdbcTemplate.queryForList(anyString(), anyLong(), anyString(), anyString(),
                anyString(), anyString())).thenReturn(List.of());
        assertThrows(VerificationTransitionException.class, () -> service().reject(301L, 1L,
                List.of("National ID photo is unreadable"),
                List.of("Upload a valid identity document"), "k-gate"));
        verify(jdbcTemplate, times(2)).update(any(PreparedStatementCreator.class),
                any(KeyHolder.class));
        verify(reviewKeys, times(1)).record(eq(1L), eq(301L), eq(901L), eq("k-ok"), eq(REJECTED));
    }
}
