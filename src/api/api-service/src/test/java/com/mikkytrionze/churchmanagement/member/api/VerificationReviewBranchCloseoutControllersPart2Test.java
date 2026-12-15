package com.mikkytrionze.churchmanagement.member.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.mikkytrionze.churchmanagement.church.domain.model.Church;
import com.mikkytrionze.churchmanagement.member.application.service.MemberProfileService;
import com.mikkytrionze.churchmanagement.member.application.service.MemberVerificationExceptions;
import com.mikkytrionze.churchmanagement.member.application.service.MemberVerificationService;
import com.mikkytrionze.churchmanagement.member.domain.model.Member;
import com.mikkytrionze.churchmanagement.member.domain.model.MemberVerificationStatus;
import com.mikkytrionze.churchmanagement.member.domain.repository.MemberRepository;
import com.mikkytrionze.churchmanagement.member.domain.repository.MemberVerificationStatusRepository;
import com.mikkytrionze.churchmanagement.shared.exception.BadRequestException;
import com.mikkytrionze.churchmanagement.shared.exception.ResourceNotFoundException;
import com.mikkytrionze.churchmanagement.shared.security.SecurityUtils;
import jakarta.servlet.http.HttpServletRequest;
import java.time.LocalDateTime;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;

/** Part 2 of the 026 branch-closeout slice: reads, envelopes, revoke. */
class VerificationReviewBranchCloseoutControllersPart2Test {

    private MemberVerificationService service;
    private SecurityUtils security;
    private MemberRepository members;
    private MemberVerificationStatusRepository statuses;
    private MemberVerificationQueueAuditSupport audit;
    private MemberVerificationReviewController reads;
    private MemberVerificationRevokeController revoke;
    private final HttpServletRequest req = mock(HttpServletRequest.class);

    @BeforeEach
    void setUp() {
        service = mock(MemberVerificationService.class);
        security = mock(SecurityUtils.class);
        members = mock(MemberRepository.class);
        statuses = mock(MemberVerificationStatusRepository.class);
        audit = mock(MemberVerificationQueueAuditSupport.class);
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        when(security.hasChurchScope(eq(1L), eq(true))).thenReturn(true);
        reads = new MemberVerificationReviewController(statuses, members, security, audit);
        revoke = new MemberVerificationRevokeController(members, statuses, service, security, audit);
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken("admin", "p",
                        List.of(new SimpleGrantedAuthority("ROLE_ADMIN"))));
    }

    @Test
    void listQueueCoversTypesVersionsAndDates() {
        MemberVerificationStatus withAt = row(7L, "verified", 2);
        withAt.setEffectiveAt(LocalDateTime.of(2026, 12, 1, 10, 0));
        when(statuses.findQueueByChurchIdAndFilters(eq(1L), any(), any(), any(), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(withAt, row(8L, "pending_verification", null), row(9L, "rejected", 3))));
        Member baptised = churchMember(7L, 1L);
        baptised.setBaptised(true);
        when(members.findAllById(any())).thenReturn(List.of(baptised, churchMember(8L, 1L)));
        var res = reads.listVerifications("1", null, null, null, "1", "20", req);
        assertThat(res.getStatusCode().value()).isEqualTo(200);
        assertThat(((List<?>) res.getBody().get("items"))).hasSize(3);
    }

    @Test
    void listQueueEmptyDeniedAndBadState() {
        when(statuses.findQueueByChurchIdAndFilters(eq(1L), any(), any(), any(), any(Pageable.class))).thenReturn(new PageImpl<>(List.of()));
        var empty = reads.listVerifications("1", null, null, null, "1", "20", req);
        assertThat(((List<?>) empty.getBody().get("items"))).isEmpty();
        assertThatThrownBy(() -> reads.listVerifications("9", null, null, null, "1", "20", req)).isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> reads.listVerifications("1", "bogus", null, null, "1", "20", req)).isInstanceOf(BadRequestException.class);
    }

    @Test
    void getVerificationGuardsMembership() {
        when(statuses.findById(7L)).thenReturn(Optional.of(row("verified", 2)));
        when(members.findById(7L)).thenReturn(Optional.of(churchMember(7L, 1L)));
        var ok = reads.getVerification("1", "7", req);
        assertThat(ok.getStatusCode().value()).isEqualTo(200);
        when(members.findById(7L)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> reads.getVerification("1", "7", req)).isInstanceOf(ResourceNotFoundException.class);
        when(members.findById(7L)).thenReturn(Optional.of(churchMember(7L, 2L)));
        assertThatThrownBy(() -> reads.getVerification("1", "7", req)).isInstanceOf(ResourceNotFoundException.class);
        Member noChurch = new Member();
        noChurch.setId(7L);
        when(members.findById(7L)).thenReturn(Optional.of(noChurch));
        assertThatThrownBy(() -> reads.getVerification("1", "7", req)).isInstanceOf(ResourceNotFoundException.class);
        assertThatThrownBy(() -> reads.getVerification("9", "7", req)).isInstanceOf(AccessDeniedException.class);
        when(statuses.findById(7L)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> reads.getVerification("1", "7", req)).isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void revokeAdminSuccessWithNumericActor() {
        when(members.findById(7L)).thenReturn(Optional.of(churchMember(7L, 1L)));
        when(statuses.findById(7L)).thenReturn(Optional.of(row("verified", 2)));
        when(service.revoke(eq(7L), eq(1L), eq(2), any(), eq("k"))).thenReturn(Map.of("actor", 9L, "effectiveTime", "t", "version", 3));
        var res = revoke.revokeVerification("1", "7", "k", revokeBody(), req);
        assertThat(res.getStatusCode().value()).isEqualTo(200);
        assertThat(res.getBody().get("outcome")).isEqualTo("pending_verification");
    }

    @Test
    void revokeSuccessFallsBackToCallerActor() {
        when(members.findById(7L)).thenReturn(Optional.of(churchMember(7L, 1L)));
        when(statuses.findById(7L)).thenReturn(Optional.of(row("verified", null)));
        when(security.getCurrentUserIdOrNull()).thenReturn(9L);
        when(service.revoke(eq(7L), eq(1L), eq(2), any(), eq("k"))).thenReturn(Map.of("actor", "not-a-number", "effectiveTime", "t", "version", 3));
        var res = revoke.revokeVerification("1", "7", "k", revokeBody(), req);
        assertThat(res.getBody().get("reviewerId")).isEqualTo("9");
    }

    @Test
    void revokeAuthGuards() {
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken("clerk", "p", List.of(new SimpleGrantedAuthority("ROLE_USER"))));
        assertThatThrownBy(() -> revoke.revokeVerification("1", "7", "k", revokeBody(), req)).isInstanceOf(AccessDeniedException.class);
        SecurityContextHolder.clearContext();
        assertThatThrownBy(() -> revoke.revokeVerification("1", "7", "k", revokeBody(), req)).isInstanceOf(MemberProfileService.UnauthenticatedException.class);
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken("u", "p"));
        assertThatThrownBy(() -> revoke.revokeVerification("1", "7", "k", revokeBody(), req)).isInstanceOf(MemberProfileService.UnauthenticatedException.class);
        Authentication broken = mock(Authentication.class);
        when(broken.isAuthenticated()).thenThrow(new IllegalStateException("down"));
        SecurityContextHolder.getContext().setAuthentication(broken);
        assertThatThrownBy(() -> revoke.revokeVerification("1", "7", "k", revokeBody(), req)).isInstanceOf(MemberProfileService.UnauthenticatedException.class);
        Authentication tampered = mock(Authentication.class);
        when(tampered.isAuthenticated()).thenReturn(true);
        when(tampered.getAuthorities()).thenThrow(new MemberProfileService.UnauthenticatedException());
        SecurityContextHolder.getContext().setAuthentication(tampered);
        assertThatThrownBy(() -> revoke.revokeVerification("1", "7", "k", revokeBody(), req)).isInstanceOf(MemberProfileService.UnauthenticatedException.class);
    }

    @Test
    void revokeNullAuthorityFiltered() {
        org.springframework.security.core.GrantedAuthority blank =
                mock(org.springframework.security.core.GrantedAuthority.class);
        when(blank.getAuthority()).thenReturn(null);
        Authentication mixed = mock(Authentication.class);
        when(mixed.isAuthenticated()).thenReturn(true);
        java.util.Collection<org.springframework.security.core.GrantedAuthority> clean =
                List.of(new SimpleGrantedAuthority("ROLE_ADMIN"));
        java.util.Collection<org.springframework.security.core.GrantedAuthority> withNull =
                new java.util.ArrayList<>(java.util.Arrays.asList(blank,
                        new SimpleGrantedAuthority("ROLE_ADMIN")));
        doReturn(clean, withNull).when(mixed).getAuthorities();
        SecurityContextHolder.getContext().setAuthentication(mixed);
        when(members.findById(7L)).thenReturn(Optional.of(churchMember(7L, 1L)));
        when(statuses.findById(7L)).thenReturn(Optional.of(row("verified", 2)));
        when(service.revoke(eq(7L), eq(1L), eq(2), any(), eq("k"))).thenReturn(Map.of("actor", 9L, "effectiveTime", "t", "version", 3));
        var res = revoke.revokeVerification("1", "7", "k", revokeBody(), req);
        assertThat(res.getStatusCode().value()).isEqualTo(200);
    }

    @Test
    void revokeMissingScopeAndUnknownSubmission() {
        assertThatThrownBy(() -> revoke.revokeVerification("9", "7", "k", revokeBody(), req)).isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> revoke.revokeVerification("1", "xyz", "k", revokeBody(), req)).isInstanceOf(ResourceNotFoundException.class);
        when(members.findById(7L)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> revoke.revokeVerification("1", "7", "k", revokeBody(), req)).isInstanceOf(ResourceNotFoundException.class);
        when(members.findById(7L)).thenReturn(Optional.of(churchMember(7L, 2L)));
        assertThatThrownBy(() -> revoke.revokeVerification("1", "7", "k", revokeBody(), req)).isInstanceOf(ResourceNotFoundException.class);
        Member noChurch = new Member();
        noChurch.setId(7L);
        when(members.findById(7L)).thenReturn(Optional.of(noChurch));
        assertThatThrownBy(() -> revoke.revokeVerification("1", "7", "k", revokeBody(), req)).isInstanceOf(ResourceNotFoundException.class);
        when(members.findAllByChurchId(eq(1L), any(Pageable.class))).thenReturn(new PageImpl<>(List.of()));
        assertThatThrownBy(() -> revoke.revokeVerification("1", "sub_005", "k", revokeBody(), req)).isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void revokeAliasResolutionBranches() {
        when(members.findAllByChurchId(eq(1L), any(Pageable.class))).thenReturn(new PageImpl<>(List.of(churchMember(7L, 1L))));
        when(members.findById(7L)).thenReturn(Optional.of(churchMember(7L, 1L)));
        when(statuses.findById(7L)).thenReturn(Optional.of(row("verified", 2)));
        when(service.revoke(eq(7L), eq(1L), eq(2), any(), eq("k"))).thenReturn(Map.of("actor", 9L, "effectiveTime", "t", "version", 3));
        var ok = revoke.revokeVerification("1", "sub_001", "k", revokeBody(), req);
        assertThat(ok.getStatusCode().value()).isEqualTo(200);
        when(members.findAllByChurchId(eq(1L), any(Pageable.class))).thenReturn(new PageImpl<>(List.of(churchMember(7L, 2L))));
        assertThatThrownBy(() -> revoke.revokeVerification("1", "sub_001", "k", revokeBody(), req)).isInstanceOf(ResourceNotFoundException.class);
        when(members.findAllByChurchId(eq(1L), any(Pageable.class))).thenReturn(new PageImpl<>(Collections.singletonList(null)));
        assertThatThrownBy(() -> revoke.revokeVerification("1", "sub_001", "k", revokeBody(), req)).isInstanceOf(ResourceNotFoundException.class);
        when(members.findAllByChurchId(eq(1L), any(Pageable.class))).thenReturn(new PageImpl<>(List.of(new Member())));
        assertThatThrownBy(() -> revoke.revokeVerification("1", "sub_001", "k", revokeBody(), req)).isInstanceOf(ResourceNotFoundException.class);
        Member noChurch = new Member();
        noChurch.setId(7L);
        when(members.findAllByChurchId(eq(1L), any(Pageable.class))).thenReturn(new PageImpl<>(List.of(noChurch)));
        assertThatThrownBy(() -> revoke.revokeVerification("1", "sub_001", "k", revokeBody(), req)).isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void revokeKeyVersionAndReasonGuards() {
        when(members.findById(7L)).thenReturn(Optional.of(churchMember(7L, 1L)));
        HttpServletRequest blank = mock(HttpServletRequest.class);
        when(blank.getHeader("X-Correlation-ID")).thenReturn("");
        var noKey = revoke.revokeVerification("1", "7", null, revokeBody(), blank);
        assertThat(noKey.getStatusCode().value()).isEqualTo(400);
        assertThat(noKey.getHeaders().getFirst("X-Correlation-ID")).isNotBlank();
        var blankKey = revoke.revokeVerification("1", "7", " ", revokeBody(), blank);
        assertThat(blankKey.getStatusCode().value()).isEqualTo(400);
        HttpServletRequest fixed = mock(HttpServletRequest.class);
        when(fixed.getHeader("X-Correlation-ID")).thenReturn("c-9");
        var noVersion = revoke.revokeVerification("1", "7", "k", null, fixed);
        assertThat(noVersion.getStatusCode().value()).isEqualTo(400);
        assertThat(noVersion.getHeaders().getFirst("X-Correlation-ID")).isEqualTo("c-9");
        var shortReason = revoke.revokeVerification("1", "7", "k", Map.of("version", 2, "reason", "short"), fixed);
        assertThat(shortReason.getStatusCode().value()).isEqualTo(422);
    }

    @Test
    void revokeNotVerifiedAndStaleGuards() {
        when(members.findById(7L)).thenReturn(Optional.of(churchMember(7L, 1L)));
        when(statuses.findById(7L)).thenReturn(Optional.empty());
        when(service.revoke(eq(7L), eq(1L), eq(2), any(), eq("k"))).thenThrow(
                new MemberVerificationExceptions.VerificationTransitionException(
                        "pending_verification", "pending_verification"));
        assertThatThrownBy(() -> revoke.revokeVerification("1", "7", "k", revokeBody(), req))
                .isInstanceOf(MemberVerificationExceptions.VerificationTransitionException.class);
        when(statuses.findById(7L)).thenReturn(Optional.of(row("rejected", 2)));
        assertThatThrownBy(() -> revoke.revokeVerification("1", "7", "k", revokeBody(), req))
                .isInstanceOf(MemberVerificationExceptions.VerificationTransitionException.class);
        when(statuses.findById(7L)).thenReturn(Optional.of(row("verified", 3)));
        var stale = revoke.revokeVerification("1", "7", "k", revokeBody(), req);
        assertThat(stale.getStatusCode().value()).isEqualTo(409);
    }

    @Test
    void revokeHandlersMapToContractEnvelopes() {
        var bad = revoke.handleRevokeBadRequest(new MemberVerificationService.VerificationBadRequestException(Map.of()), req);
        assertThat(bad.getStatusCode().value()).isEqualTo(400);
        var validation = revoke.handleRevokeValidation(new MemberVerificationService.VerificationValidationException(Map.of()), req);
        assertThat(validation.getStatusCode().value()).isEqualTo(422);
        var transition = revoke.handleRevokeTransition(new MemberVerificationService.VerificationTransitionException("a", "b"), req);
        assertThat(transition.getStatusCode().value()).isEqualTo(422);
        var conflict = revoke.handleRevokeConflict(new MemberVerificationService.VerificationConflictException("verified", "pending_verification", 3, 2), req);
        assertThat(conflict.getStatusCode().value()).isEqualTo(409);
    }

    private static Map<String, Object> revokeBody() {
        return Map.of("version", 2, "reason", "a proper revoke reason here");
    }

    private static Member churchMember(Long memberId, Long churchId) {
        Church church = new Church();
        church.setId(churchId);
        Member member = new Member();
        member.setId(memberId);
        member.setChurch(church);
        return member;
    }

    private static MemberVerificationStatus row(String status, Integer version) {
        return row(7L, status, version);
    }

    private static MemberVerificationStatus row(Long memberId, String status, Integer version) {
        return MemberVerificationStatus.builder().memberId(memberId).status(status).version(version).build();
    }
}
