package com.mikkytrionze.churchmanagement.member.application.service;

import static com.mikkytrionze.churchmanagement.member.application.service.VerificationReviewBranchCloseoutStoresTest.member;
import static com.mikkytrionze.churchmanagement.member.application.service.VerificationReviewBranchCloseoutStoresTest.row;
import static com.mikkytrionze.churchmanagement.member.domain.model.MemberVerificationStatus.PENDING_VERIFICATION;
import static com.mikkytrionze.churchmanagement.member.domain.model.MemberVerificationStatus.REJECTED;
import static com.mikkytrionze.churchmanagement.member.domain.model.MemberVerificationStatus.VERIFIED;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.mikkytrionze.churchmanagement.member.domain.enums.MemberTier;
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
import java.util.UUID;
import org.h2.jdbcx.JdbcDataSource;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.PreparedStatementCreator;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;

/**
 * Branch closeout residuals for the verification review decision service and
 * audit store (026-member-verification-review).
 *
 * <p>Pins the reject-side mirrors of the covered approve paths — a replay-hit
 * early return that keeps the first outcome with no second transition, and an
 * audit-race catch that replays the stored outcome instead of leaking a
 * conflict — plus the H2-backed execution of the audit {@code PreparedStatement}
 * binder so both {@code setNullableLong} edges (SQL NULL vs bound long) are
 * covered. Mocked {@code JdbcTemplate} stubs never run the statement lambda,
 * so only a real database executes those branches.
 */
@ExtendWith(MockitoExtension.class)
class VerificationReviewBranchCloseoutResidualsTest {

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
        return new MemberVerificationDecisionService(memberRepository, statusRepository,
                securityUtils, jdbcTemplate, reviewKeys);
    }

    private static void adminAuth() {
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken("cov-admin", null,
                        List.of(new SimpleGrantedAuthority("ROLE_ADMIN"))));
    }

    private static Map<String, Object> storedReplay(String prior, String next,
            String reasonText) {
        Map<String, Object> stored = new LinkedHashMap<>();
        stored.put("actor_id", 901L);
        stored.put("subject_member_id", 301L);
        stored.put("church_id", 1L);
        stored.put("prior_status", prior);
        stored.put("new_status", next);
        stored.put("reason_text", reasonText);
        stored.put("event_at", Timestamp.valueOf(
                LocalDateTime.now().withSecond(0).withNano(0)));
        return stored;
    }

    private static String rejectReasonText() {
        return "{\"reasons\":[\"Submitted identity documents were incomplete\"],"
                + "\"correctionSteps\":[\"Upload a valid identity document\"],"
                + "\"roles\":[\"ROLE_ADMIN\"],\"scope\":\"church:1\"}";
    }

    @Test
    void rejectReplayHitReturnsStoredWithoutSecondWrite() {
        adminAuth();
        when(memberRepository.findById(301L)).thenReturn(
                Optional.of(member(301L, 1L, MemberTier.GUEST, 0L)));
        when(statusRepository.findById(301L)).thenAnswer(
                inv -> Optional.of(row(301L, REJECTED, 4)));
        when(securityUtils.getCurrentMemberOrNull()).thenReturn(
                member(999L, 1L, MemberTier.GUEST, 0L));
        when(securityUtils.hasChurchScope(eq(1L), eq(true))).thenReturn(true);
        when(reviewKeys.isOutcome(eq("k-rej-replay"), eq(REJECTED))).thenReturn(true);
        when(jdbcTemplate.queryForList(anyString(), anyLong(), anyString(),
                        anyString(), anyString(), anyString()))
                .thenReturn(List.of(storedReplay(PENDING_VERIFICATION, REJECTED,
                        rejectReasonText())));

        Map<String, Object> replayed = decisions().reject(301L, 1L, 9,
                List.of("Submitted identity documents were incomplete"),
                List.of("Upload a valid identity document"), "k-rej-replay");

        assertEquals(REJECTED, replayed.get("newStatus"));
        assertEquals(PENDING_VERIFICATION, replayed.get("priorStatus"));
        assertEquals(List.of("Submitted identity documents were incomplete"),
                replayed.get("reasons"));
        assertEquals(List.of("Upload a valid identity document"),
                replayed.get("correctionSteps"));
        assertEquals(901L, replayed.get("actor"));
        assertEquals(4, replayed.get("version"));
        verify(jdbcTemplate, never()).update(any(PreparedStatementCreator.class),
                any(org.springframework.jdbc.support.KeyHolder.class));
        verify(statusRepository, never()).saveAndFlush(any());
        verify(memberRepository, never()).saveAndFlush(any());
        verify(reviewKeys, never()).record(any(), any(), any(), anyString(), anyString());
    }

    @Test
    void rejectAuditRaceReplaysStoredOutcome() {
        adminAuth();
        when(memberRepository.findById(301L)).thenReturn(
                Optional.of(member(301L, 1L, MemberTier.GUEST, 0L)));
        when(statusRepository.findById(301L)).thenAnswer(
                inv -> Optional.of(row(301L, PENDING_VERIFICATION, 2)));
        when(securityUtils.getCurrentMemberOrNull()).thenReturn(
                member(999L, 1L, MemberTier.GUEST, 0L));
        when(securityUtils.hasChurchScope(eq(1L), eq(true))).thenReturn(true);
        when(securityUtils.getCurrentUserIdOrNull()).thenReturn(901L);
        doThrow(new DataIntegrityViolationException("dup")).when(jdbcTemplate)
                .update(any(PreparedStatementCreator.class),
                        any(org.springframework.jdbc.support.KeyHolder.class));
        when(jdbcTemplate.queryForList(anyString(), anyLong(), anyString(),
                        anyString(), anyString(), anyString()))
                .thenReturn(List.of(storedReplay(PENDING_VERIFICATION, REJECTED,
                        rejectReasonText())));

        Map<String, Object> raced = decisions().reject(301L, 1L, 2,
                List.of("Submitted identity documents were incomplete"),
                List.of("Upload a valid identity document"), "k-rej-race");

        assertEquals(REJECTED, raced.get("newStatus"));
        assertEquals(PENDING_VERIFICATION, raced.get("priorStatus"));
        assertEquals(List.of("Submitted identity documents were incomplete"),
                raced.get("reasons"));
        assertEquals(2, raced.get("version"));
        verify(statusRepository, never()).saveAndFlush(any());
        verify(memberRepository, never()).saveAndFlush(any());
        verify(reviewKeys, never()).record(any(), any(), any(), anyString(), anyString());
    }

    @Test
    void auditBinderWritesNullAndNonNullLongsExactlyOnceAgainstH2() {
        JdbcDataSource dataSource = new JdbcDataSource();
        dataSource.setURL("jdbc:h2:mem:verify_residuals_"
                + UUID.randomUUID().toString().replace("-", "") + ";DB_CLOSE_DELAY=-1");
        dataSource.setUser("sa");
        JdbcTemplate real = new JdbcTemplate(dataSource);
        real.execute("CREATE TABLE member_audit_events (id BIGINT AUTO_INCREMENT PRIMARY KEY,"
                + " event_type VARCHAR(32) NOT NULL, actor_id BIGINT,"
                + " subject_member_id BIGINT NOT NULL, church_id BIGINT,"
                + " prior_status VARCHAR(32), new_status VARCHAR(32),"
                + " outcome VARCHAR(16) NOT NULL, reason_text TEXT,"
                + " idempotency_key VARCHAR(128), event_at TIMESTAMP NOT NULL)");
        MemberVerificationAuditStore audits = new MemberVerificationAuditStore(real,
                reviewKeys, new MemberVerificationReplay(real, reviewKeys, statusRepository));
        LocalDateTime at = LocalDateTime.now().withSecond(0).withNano(0);

        long bound = audits.insertAuditGuarded(901L, 301L, 1L, PENDING_VERIFICATION,
                VERIFIED, "{}", "h2-bound", at);
        long nulled = audits.insertAuditGuarded(null, 302L, null, PENDING_VERIFICATION,
                REJECTED, "{}", "h2-null", at);

        assertEquals(Integer.valueOf(2), real.queryForObject(
                "SELECT COUNT(*) FROM member_audit_events", Integer.class));
        assertEquals(Long.valueOf(901L), real.queryForObject(
                "SELECT actor_id FROM member_audit_events WHERE id = ?", Long.class, bound));
        assertEquals(Long.valueOf(1L), real.queryForObject(
                "SELECT church_id FROM member_audit_events WHERE id = ?", Long.class, bound));
        assertNull(real.queryForObject(
                "SELECT actor_id FROM member_audit_events WHERE id = ?", Long.class, nulled));
        assertNull(real.queryForObject(
                "SELECT church_id FROM member_audit_events WHERE id = ?", Long.class, nulled));
        real.execute("DROP ALL OBJECTS");
    }
}
