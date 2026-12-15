package com.mikkytrionze.churchmanagement.member.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.mikkytrionze.churchmanagement.church.domain.model.Church;
import com.mikkytrionze.churchmanagement.member.application.service.MemberProfileService;
import com.mikkytrionze.churchmanagement.member.application.service.MemberVerificationService;
import com.mikkytrionze.churchmanagement.member.domain.model.Member;
import com.mikkytrionze.churchmanagement.member.domain.repository.MemberRepository;
import com.mikkytrionze.churchmanagement.shared.exception.BadRequestException;
import com.mikkytrionze.churchmanagement.shared.exception.ResourceNotFoundException;
import com.mikkytrionze.churchmanagement.shared.security.SecurityUtils;
import jakarta.servlet.http.HttpServletRequest;
import java.sql.ResultSet;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.ResultSetExtractor;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

/**
 * Branch-closeout slice for 026 verification coercion and decisions.
 *
 * <p>Backend-principal scope: pure unit coverage for
 * {@code MemberVerificationRequestCoercion} and
 * {@code MemberVerificationDecisionController} without touching sources.
 */
class VerificationReviewBranchCloseoutControllersTest {

    private MemberVerificationService service;
    private SecurityUtils security;
    private MemberRepository members;
    private JdbcTemplate jdbc;
    private MemberVerificationDecisionController decisions;

    @BeforeEach
    void setUp() throws Exception {
        service = mock(MemberVerificationService.class);
        security = mock(SecurityUtils.class);
        members = mock(MemberRepository.class);
        jdbc = mock(JdbcTemplate.class);
        when(security.hasChurchScope(eq(1L), eq(true))).thenReturn(true);
        when(jdbc.query(any(String.class), any(ResultSetExtractor.class), any())).thenAnswer(inv -> {
            ResultSet rs = mock(ResultSet.class);
            when(rs.next()).thenReturn(true);
            when(rs.getLong(1)).thenReturn(1L);
            return ((ResultSetExtractor<Long>) inv.getArgument(1)).extractData(rs);
        });
        decisions = new MemberVerificationDecisionController(service, security, members, jdbc);
    }

    @Test
    void coercionLongAndTextEdges() {
        assertThat(MemberVerificationRequestCoercion.toLong(42)).isEqualTo(42L);
        assertThat(MemberVerificationRequestCoercion.toLong(" 42 ")).isEqualTo(42L);
        assertThat(MemberVerificationRequestCoercion.toLong("abc")).isNull();
        assertThat(MemberVerificationRequestCoercion.toLong("  ")).isNull();
        assertThat(MemberVerificationRequestCoercion.toLong(null)).isNull();
        assertThat(MemberVerificationRequestCoercion.toLong(Boolean.TRUE)).isNull();
        assertThat(MemberVerificationRequestCoercion.toText("x")).isEqualTo("x");
        assertThat(MemberVerificationRequestCoercion.toText("  ")).isNull();
        assertThat(MemberVerificationRequestCoercion.toText(null)).isNull();
        assertThat(MemberVerificationRequestCoercion.toText(7)).isNull();
    }

    @Test
    void coercionListPayloadAndRevokePrimitives() {
        assertThat(MemberVerificationRequestCoercion.toTextList(new java.util.ArrayList<>(Arrays.asList("a", null)))).containsExactly("a");
        assertThat(MemberVerificationRequestCoercion.toTextList("nope")).isNull();
        Map<String, Object> kept = new HashMap<>(Map.of("a", 1));
        kept.put(null, 2);
        assertThat(MemberVerificationRequestCoercion.toReviewPayload(kept)).containsOnlyKeys("a");
        assertThat(MemberVerificationRequestCoercion.toReviewPayload("s")).isEmpty();
        assertThat(MemberVerificationRequestCoercion.toRevokeVersion(2)).isEqualTo(2);
        assertThat(MemberVerificationRequestCoercion.toRevokeVersion("3")).isEqualTo(3);
        assertThat(MemberVerificationRequestCoercion.toRevokeVersion("  ")).isEqualTo(-1);
        assertThat(MemberVerificationRequestCoercion.toRevokeVersion("x")).isEqualTo(-1);
        assertThat(MemberVerificationRequestCoercion.toRevokeVersion(null)).isEqualTo(-1);
    }

    @Test
    void coercionAliasIndexEdges() {
        assertThat(MemberVerificationRequestCoercion.submissionAliasIndex(null)).isNull();
        assertThat(MemberVerificationRequestCoercion.submissionAliasIndex("abc")).isNull();
        assertThat(MemberVerificationRequestCoercion.submissionAliasIndex("sub_xyz")).isNull();
        assertThat(MemberVerificationRequestCoercion.submissionAliasIndex("sub_000")).isNull();
        assertThat(MemberVerificationRequestCoercion.submissionAliasIndex("sub_1001")).isNull();
        assertThat(MemberVerificationRequestCoercion.submissionAliasIndex("sub_001")).isEqualTo(1);
        assertThat(MemberVerificationRequestCoercion.submissionAliasIndex("SUB_002")).isEqualTo(2);
    }

    @Test
    void coercionChurchAndSubmissionIds() {
        assertThat(MemberVerificationRequestCoercion.toChurchId("1")).isEqualTo(1L);
        assertThatThrownBy(() -> MemberVerificationRequestCoercion.toChurchId(null)).isInstanceOf(ResourceNotFoundException.class);
        assertThatThrownBy(() -> MemberVerificationRequestCoercion.toChurchId("abc")).isInstanceOf(ResourceNotFoundException.class);
        assertThat(MemberVerificationRequestCoercion.toSubmissionId("7")).isEqualTo(7L);
        assertThatThrownBy(() -> MemberVerificationRequestCoercion.toSubmissionId("xyz")).isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void coercionQueueFilters() {
        assertThat(MemberVerificationRequestCoercion.toQueueState(null)).isNull();
        assertThat(MemberVerificationRequestCoercion.toQueueState("")).isNull();
        assertThat(MemberVerificationRequestCoercion.toQueueState("pending_verification")).isEqualTo("pending_verification");
        assertThat(MemberVerificationRequestCoercion.toQueueState("verified")).isEqualTo("verified");
        assertThat(MemberVerificationRequestCoercion.toQueueState("rejected")).isEqualTo("rejected");
        assertThatThrownBy(() -> MemberVerificationRequestCoercion.toQueueState("bogus")).isInstanceOf(BadRequestException.class);
        assertThat(MemberVerificationRequestCoercion.toQueueBound(null, "from")).isNull();
        assertThat(MemberVerificationRequestCoercion.toQueueBound("", "from")).isNull();
        assertThat(MemberVerificationRequestCoercion.toQueueBound("2026-12-01T10:00:00Z", "from")).isNotNull();
        assertThatThrownBy(() -> MemberVerificationRequestCoercion.toQueueBound("nope", "from")).isInstanceOf(BadRequestException.class);
        assertThat(MemberVerificationRequestCoercion.toQueuePage("2")).isEqualTo(2);
        assertThatThrownBy(() -> MemberVerificationRequestCoercion.toQueuePage("0")).isInstanceOf(BadRequestException.class);
        assertThatThrownBy(() -> MemberVerificationRequestCoercion.toQueuePage("x")).isInstanceOf(BadRequestException.class);
        assertThat(MemberVerificationRequestCoercion.toQueueSize("20")).isEqualTo(20);
        assertThatThrownBy(() -> MemberVerificationRequestCoercion.toQueueSize("0")).isInstanceOf(BadRequestException.class);
        assertThatThrownBy(() -> MemberVerificationRequestCoercion.toQueueSize("101")).isInstanceOf(BadRequestException.class);
        assertThatThrownBy(() -> MemberVerificationRequestCoercion.toQueueSize("x")).isInstanceOf(BadRequestException.class);
    }

    @Test
    void coercionReviewVersionReasonAndDateFallbacks() {
        assertThat(MemberVerificationRequestCoercion.toReviewVersion(3)).isEqualTo(3);
        assertThat(MemberVerificationRequestCoercion.toReviewVersion("4")).isEqualTo(4);
        assertThat(MemberVerificationRequestCoercion.toReviewVersion("  ")).isNull();
        assertThat(MemberVerificationRequestCoercion.toReviewVersion("x")).isNull();
        assertThat(MemberVerificationRequestCoercion.toReviewVersion(null)).isNull();
        assertThat(MemberVerificationRequestCoercion.toRevokeReason(null)).isNull();
        assertThat(MemberVerificationRequestCoercion.toRevokeReason("  ")).isNull();
        assertThat(MemberVerificationRequestCoercion.toRevokeReason("short")).isNull();
        assertThat(MemberVerificationRequestCoercion.toRevokeReason("x".repeat(501))).isNull();
        assertThat(MemberVerificationRequestCoercion.toRevokeReason("  a proper revoke reason here  ")).isEqualTo("a proper revoke reason here");
    }

    @Test
    void approveNumericWithReasonsList() {
        when(service.statusViewOf(7L)).thenReturn(Map.of("churchId", 1L));
        when(service.approve(eq(7L), eq(1L), any(), any(), eq("k"))).thenReturn(Map.of("newStatus", "verified", "actor", 9L, "effectiveTime", "t", "version", 2, "reasons", List.of("ok reason here")));
        var res = decisions.approveReview("1", "7", "k", Map.of("version", 2));
        assertThat(res.getStatusCode().value()).isEqualTo(200);
        assertThat(res.getBody().get("reasons")).isEqualTo(List.of("ok reason here"));
    }

    @Test
    void rejectNumericWithReasonString() {
        when(service.statusViewOf(7L)).thenReturn(Map.of("churchId", 1L));
        when(service.reject(eq(7L), eq(1L), any(), any(), any(), eq("k"))).thenReturn(Map.of("newStatus", "rejected", "actor", 9L, "effectiveTime", "t", "version", 2, "reason", "one reason"));
        var payload = new HashMap<String, Object>();
        payload.put("version", "3");
        payload.put("reasons", new java.util.ArrayList<>(Arrays.asList("a", null)));
        var res = decisions.rejectReview("1", "7", "k", payload);
        assertThat(res.getStatusCode().value()).isEqualTo(200);
        assertThat(res.getBody().get("reasons")).isEqualTo(List.of("one reason"));
    }

    @Test
    void rejectNullPayloadOmitsReasons() {
        when(service.statusViewOf(7L)).thenReturn(Map.of("churchId", 1L));
        when(service.reject(eq(7L), eq(1L), any(), any(), any(), eq("k"))).thenReturn(Map.of("newStatus", "rejected", "version", 2));
        var res = decisions.rejectReview("1", "7", "k", null);
        assertThat(res.getStatusCode().value()).isEqualTo(200);
        assertThat(res.getBody()).doesNotContainKey("reasons");
    }

    @Test
    void approveEmptyResultOmitsReasons() {
        when(service.statusViewOf(7L)).thenReturn(Map.of("churchId", 1L));
        when(service.approve(eq(7L), eq(1L), any(), any(), any())).thenReturn(Map.of("newStatus", "verified", "version", 2, "reasons", List.of(), "reason", " "));
        var res = decisions.approveReview("1", "7", null, null);
        assertThat(res.getStatusCode().value()).isEqualTo(200);
        assertThat(res.getBody()).doesNotContainKey("reasons");
    }

    @Test
    void decisionsMissingScopeFailClosed() {
        assertThatThrownBy(() -> decisions.approveReview("9", "7", "k", Map.of())).isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> decisions.rejectReview("9", "7", "k", Map.of())).isInstanceOf(AccessDeniedException.class);
    }

    @Test
    void approveUnknownSubjectAndChurchMismatch() {
        when(service.statusViewOf(7L)).thenThrow(new MemberVerificationService.VerificationSubjectNotFoundException(7L));
        assertThatThrownBy(() -> decisions.approveReview("1", "7", "k", Map.of())).isInstanceOf(ResourceNotFoundException.class);
        when(service.statusViewOf(8L)).thenReturn(Map.of("churchId", 2L));
        assertThatThrownBy(() -> decisions.approveReview("1", "8", "k", Map.of())).isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void approveAliasResolvesAgainstPathChurch() {
        when(members.findAllByChurchId(eq(1L), any(Pageable.class))).thenReturn(new PageImpl<>(List.of(churchMember(7L, 1L))));
        when(service.statusViewOf(7L)).thenReturn(Map.of("churchId", 1L));
        when(service.approve(eq(7L), eq(1L), any(), any(), eq("k"))).thenReturn(Map.of("newStatus", "verified", "actor", 9L, "effectiveTime", "t", "version", 2));
        var res = decisions.approveReview("1", "sub_001", "k", Map.of("version", 2));
        assertThat(res.getStatusCode().value()).isEqualTo(200);
    }

    @Test
    void approveAliasMissesRead404WithoutLeak() {
        when(members.findAllByChurchId(eq(1L), any(Pageable.class))).thenReturn(new PageImpl<>(List.of()));
        assertThatThrownBy(() -> decisions.approveReview("1", "sub_005", "k", Map.of())).isInstanceOf(ResourceNotFoundException.class);
        assertThatThrownBy(() -> decisions.approveReview("1", "xyz", "k", Map.of())).isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void approveAliasNullMemberAndNullIdRead404() throws Exception {
        when(members.findAllByChurchId(eq(1L), any(Pageable.class))).thenReturn(new PageImpl<>(Collections.singletonList(null)));
        assertThatThrownBy(() -> decisions.approveReview("1", "sub_001", "k", Map.of())).isInstanceOf(ResourceNotFoundException.class);
        when(members.findAllByChurchId(eq(1L), any(Pageable.class))).thenReturn(new PageImpl<>(List.of(new Member())));
        assertThatThrownBy(() -> decisions.approveReview("1", "sub_001", "k", Map.of())).isInstanceOf(ResourceNotFoundException.class);
        when(members.findAllByChurchId(eq(1L), any(Pageable.class))).thenReturn(new PageImpl<>(List.of(churchMember(7L, 1L))));
        when(jdbc.query(any(String.class), any(ResultSetExtractor.class), any())).thenAnswer(inv -> {
            ResultSet rs = mock(ResultSet.class);
            when(rs.next()).thenReturn(false);
            return ((ResultSetExtractor<Long>) inv.getArgument(1)).extractData(rs);
        });
        assertThatThrownBy(() -> decisions.approveReview("1", "sub_001", "k", Map.of())).isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void resubmitSelfAllowedWhenChurchMatches() {
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken("self", "p", List.of()));
        try {
            when(security.getCurrentMemberOrNull()).thenReturn(churchMember(7L, 9L));
            when(jdbc.query(any(String.class), any(ResultSetExtractor.class), any())).thenReturn(9L);
            when(service.statusViewOf(7L)).thenReturn(Map.of("churchId", 9L));
            when(service.resubmitReview(eq(7L), eq(9L), any(), eq("k"))).thenReturn(Map.of("memberId", 7L, "state", "pending_verification", "version", 1, "submittedAt", "t"));
            var res = decisions.resubmitReview("9", "7", "k", Map.of("payload", Map.of()));
            assertThat(res.getStatusCode().value()).isEqualTo(200);
        } finally {
            SecurityContextHolder.clearContext();
        }
    }

    @Test
    void resubmitDeniedWithoutScopeOrSelf() throws Exception {
        when(service.statusViewOf(7L)).thenReturn(Map.of("churchId", 9L));
        SecurityContextHolder.clearContext();
        when(security.getCurrentMemberOrNull()).thenReturn(null);
        assertThatThrownBy(() -> decisions.resubmitReview("9", "7", "k", Map.of())).isInstanceOf(MemberProfileService.UnauthenticatedException.class);
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken("user", "p", List.of()));
        try {
            when(security.getCurrentMemberOrNull()).thenReturn(churchMember(8L, 9L));
            assertThatThrownBy(() -> decisions.resubmitReview("9", "7", "k", Map.of())).isInstanceOf(AccessDeniedException.class);
            when(security.getCurrentMemberOrNull()).thenReturn(new Member());
            assertThatThrownBy(() -> decisions.resubmitReview("9", "7", "k", Map.of())).isInstanceOf(AccessDeniedException.class);
            when(security.getCurrentMemberOrNull()).thenReturn(churchMember(7L, 9L));
            when(jdbc.query(any(String.class), any(ResultSetExtractor.class), any())).thenAnswer(inv -> {
                ResultSet rs = mock(ResultSet.class);
                when(rs.next()).thenReturn(false);
                return ((ResultSetExtractor<Long>) inv.getArgument(1)).extractData(rs);
            });
            assertThatThrownBy(() -> decisions.resubmitReview("9", "7", "k", Map.of())).isInstanceOf(AccessDeniedException.class);
        } finally {
            SecurityContextHolder.clearContext();
        }
    }

    @Test
    void resubmitClerkScopeSkipsSelfCheck() {
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken("clerk", "p", List.of()));
        try {
            when(service.statusViewOf(7L)).thenReturn(Map.of("churchId", 1L));
            when(service.resubmitReview(eq(7L), eq(1L), any(), eq("k"))).thenReturn(Map.of("memberId", 7L, "state", "pending_verification", "version", 1, "submittedAt", "t"));
            var res = decisions.resubmitReview("1", "7", "k", null);
            assertThat(res.getStatusCode().value()).isEqualTo(200);
        } finally {
            SecurityContextHolder.clearContext();
        }
    }

    @Test
    void decisionHandlersMapToContractEnvelopes() {
        HttpServletRequest bare = mock(HttpServletRequest.class);
        HttpServletRequest blank = mock(HttpServletRequest.class);
        when(blank.getHeader("X-Correlation-ID")).thenReturn(" ");
        HttpServletRequest fixed = mock(HttpServletRequest.class);
        when(fixed.getHeader("X-Correlation-ID")).thenReturn("c-1");
        var bad = decisions.handleReviewBadRequest(new MemberVerificationService.VerificationBadRequestException(Map.of()), bare);
        assertThat(bad.getStatusCode().value()).isEqualTo(400);
        assertThat(bad.getHeaders().getFirst("X-Correlation-ID")).isNotBlank();
        var conflict = decisions.handleReviewConflict(new MemberVerificationService.VerificationConflictException("pending_verification", "verified", 1, 2), blank);
        assertThat(conflict.getStatusCode().value()).isEqualTo(409);
        var self = decisions.handleReviewSelfApproval(new MemberVerificationService.VerificationSelfApprovalException(), fixed);
        assertThat(self.getHeaders().getFirst("X-Correlation-ID")).isEqualTo("c-1");
        var failed = decisions.handleReviewAuditFailed(new MemberVerificationService.VerificationAuditWriteFailedException(new IllegalStateException("down")), bare);
        assertThat(failed.getStatusCode().value()).isEqualTo(500);
    }

    private static Member churchMember(Long memberId, Long churchId) {
        Church church = new Church();
        church.setId(churchId);
        Member member = new Member();
        member.setId(memberId);
        member.setChurch(church);
        return member;
    }
}
