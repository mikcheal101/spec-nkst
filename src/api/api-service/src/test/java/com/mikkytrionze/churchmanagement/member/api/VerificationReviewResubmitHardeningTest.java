package com.mikkytrionze.churchmanagement.member.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.mikkytrionze.churchmanagement.church.domain.model.Church;
import com.mikkytrionze.churchmanagement.member.application.service.MemberProfileService;
import com.mikkytrionze.churchmanagement.member.application.service.MemberVerificationExceptions;
import com.mikkytrionze.churchmanagement.member.application.service.MemberVerificationReviewGuards;
import com.mikkytrionze.churchmanagement.member.application.service.MemberVerificationService;
import com.mikkytrionze.churchmanagement.member.domain.model.Member;
import com.mikkytrionze.churchmanagement.member.domain.repository.MemberRepository;
import com.mikkytrionze.churchmanagement.member.domain.repository.MemberVerificationStatusRepository;
import com.mikkytrionze.churchmanagement.shared.security.SecurityUtils;
import java.sql.ResultSet;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.ResultSetExtractor;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;

/**
 * ASD-STE100 hardening pins for the verification review decisions.
 *
 * <p>C1: resubmit must check scope before resolving the member so bad ids
 * and foreign ids are indistinguishable without scope (no pre-auth
 * existence oracle); anonymous callers get 401, never 403. H3: a positional
 * alias that shifts between queue read and approve fails closed with 409
 * and never approves the shifted member. H6: a super-admin without a church
 * review role gets ADMIN_ONLY (intended).
 */
class VerificationReviewResubmitHardeningTest {

    private MemberVerificationService service;
    private SecurityUtils security;
    private MemberRepository members;
    private JdbcTemplate jdbc;
    private MemberVerificationDecisionController decisions;
    private MemberVerificationReviewGuards guards;

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setUp() throws Exception {
        service = mock(MemberVerificationService.class);
        security = mock(SecurityUtils.class);
        members = mock(MemberRepository.class);
        jdbc = mock(JdbcTemplate.class);
        when(jdbc.query(any(String.class), any(ResultSetExtractor.class), any()))
                .thenAnswer(inv -> {
                    ResultSet rs = mock(ResultSet.class);
                    when(rs.next()).thenReturn(true);
                    when(rs.getLong(1)).thenReturn(1L);
                    return ((ResultSetExtractor<Long>) inv.getArgument(1))
                            .extractData(rs);
                });
        decisions = new MemberVerificationDecisionController(
                service, security, members, jdbc);
        guards = new MemberVerificationReviewGuards(members,
                mock(MemberVerificationStatusRepository.class), security);
        SecurityContextHolder.clearContext();
    }

    @AfterEach
    void clearSecurity() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void anonymousResubmitSameStatusForUnknownAndKnownIds() {
        SecurityContextHolder.getContext().setAuthentication(
                new AnonymousAuthenticationToken("key", "anon",
                        List.of(new SimpleGrantedAuthority("ROLE_ANONYMOUS"))));

        Throwable badId = catchThrowable(
                () -> decisions.resubmitReview("1", "9999", "k", Map.of()));
        Throwable goodId = catchThrowable(
                () -> decisions.resubmitReview("1", "7", "k", Map.of()));

        assertThat(badId).isInstanceOf(
                MemberProfileService.UnauthenticatedException.class);
        assertThat(goodId).isInstanceOf(
                MemberProfileService.UnauthenticatedException.class);
        verifyNoInteractions(service, members, jdbc);
    }

    @Test
    void crossChurchResubmitDeniedWithZeroStateChange() {
        clerkAuth();
        when(service.statusViewOf(eq(7L))).thenReturn(Map.of("churchId", 9L));
        when(service.statusViewOf(eq(9999L))).thenThrow(
                new MemberVerificationService.VerificationSubjectNotFoundException(
                        9999L));
        when(security.getCurrentMemberOrNull()).thenReturn(churchMember(8L, 9L));

        assertThatThrownBy(() -> decisions.resubmitReview("9", "7", "k", Map.of()))
                .isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(
                () -> decisions.resubmitReview("9", "9999", "k", Map.of()))
                .isInstanceOf(AccessDeniedException.class);
        verify(service, never()).resubmitReview(
                any(), any(), any(), any());
    }

    @Test
    void selfResubmissionWithoutScopeRowStillAllowed() {
        clerkAuth();
        when(security.getCurrentMemberOrNull()).thenReturn(churchMember(7L, 9L));
        when(jdbc.query(any(String.class), any(ResultSetExtractor.class), any()))
                .thenReturn(9L);
        when(service.statusViewOf(eq(7L))).thenReturn(Map.of("churchId", 9L));
        when(service.resubmitReview(eq(7L), eq(9L), any(), eq("k"))).thenReturn(
                Map.of("memberId", 7L, "state", "pending_verification",
                        "version", 1, "submittedAt", "t"));

        var res = decisions.resubmitReview("9", "7", "k",
                Map.of("payload", Map.of()));

        assertThat(res.getStatusCode().value()).isEqualTo(200);
    }

    @Test
    void aliasShiftFailsClosedWithConflict() {
        clerkAuth();
        when(security.hasChurchScope(eq(1L), eq(true))).thenReturn(true);
        when(members.findAllByChurchId(eq(1L), any(Pageable.class)))
                .thenReturn(queuePage(7L))
                .thenReturn(queuePage(8L));
        when(service.statusViewOf(eq(7L))).thenReturn(Map.of("churchId", 1L));

        Throwable shift = catchThrowable(() -> decisions.approveReview(
                "1", "sub_005", "k", Map.of("version", 2)));

        org.mockito.Mockito.verify(members,
                org.mockito.Mockito.times(2)).findAllByChurchId(
                        eq(1L), any(Pageable.class));
        assertThat(shift).isInstanceOf(
                MemberVerificationExceptions.VerificationConflictException.class);
        verify(service, never()).approve(
                any(), any(), any(), any(), any());
    }

    @Test
    void numericIdSkipsAliasRecheck() {
        clerkAuth();
        when(security.hasChurchScope(eq(1L), eq(true))).thenReturn(true);
        when(service.statusViewOf(eq(7L))).thenReturn(Map.of("churchId", 1L));
        when(service.approve(eq(7L), eq(1L), any(), any(), eq("k"))).thenReturn(
                Map.of("newStatus", "verified", "actor", 9L,
                        "effectiveTime", "t", "version", 2));

        var res = decisions.approveReview("1", "7", "k", Map.of("version", 2));

        assertThat(res.getStatusCode().value()).isEqualTo(200);
        verifyNoInteractions(members);
    }

    @Test
    void superAdminWithoutChurchRoleGetsAdminOnly() {
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken("super", "pw",
                        List.of(new SimpleGrantedAuthority("ROLE_SUPER_ADMIN"))));

        assertThatThrownBy(guards::requireReviewAuthority)
                .isInstanceOf(MemberVerificationExceptions
                        .VerificationAdminOnlyException.class);
        assertThatThrownBy(guards::requireRevokeAuthority)
                .isInstanceOf(MemberVerificationExceptions
                        .VerificationAdminOnlyException.class);
    }

    @Test
    void clerkKeepsReviewAuthorityButNotRevokeAuthority() {
        clerkAuth();

        guards.requireReviewAuthority();
        assertThatThrownBy(guards::requireRevokeAuthority)
                .isInstanceOf(MemberVerificationExceptions
                        .VerificationAdminOnlyException.class);
    }

    private static void clerkAuth() {
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken("clerk", "pw",
                        List.of(new SimpleGrantedAuthority("ROLE_CLERK"))));
    }

    private static PageImpl<Member> queuePage(long fifthMemberId) {
        List<Member> rows = new ArrayList<>();
        rows.add(churchMember(101L, 1L));
        rows.add(churchMember(102L, 1L));
        rows.add(churchMember(103L, 1L));
        rows.add(churchMember(104L, 1L));
        rows.add(churchMember(fifthMemberId, 1L));
        return new PageImpl<>(rows);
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
