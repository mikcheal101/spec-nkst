package com.mikkytrionze.churchmanagement.member.application.service;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.mikkytrionze.churchmanagement.church.domain.model.Church;
import com.mikkytrionze.churchmanagement.member.domain.model.Member;
import com.mikkytrionze.churchmanagement.member.domain.repository.MemberRepository;
import com.mikkytrionze.churchmanagement.member.domain.repository.MemberVerificationStatusRepository;
import com.mikkytrionze.churchmanagement.shared.security.SecurityUtils;
import java.sql.ResultSet;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.ResultSetExtractor;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;

/**
 * Part-2 branch closeout for the review guards and idempotency store.
 *
 * <p>Complements {@code VerificationReviewBranchCloseoutGuardsTest} and
 * {@code VerificationReviewBranchCloseoutReplayTest}: null authority elements,
 * anonymous revoke callers, null reviewer/caller identifiers, null caller
 * church, and the {@code ResultSetExtractor} ternary both sides. Every denial
 * stays fail-closed with no identifiers on the wire.
 */
@ExtendWith(MockitoExtension.class)
class VerificationReviewBranchCloseoutGuardsPart2Test {

    @Mock private MemberRepository memberRepository;
    @Mock private MemberVerificationStatusRepository statusRepository;
    @Mock private SecurityUtils securityUtils;
    @Mock private JdbcTemplate jdbcTemplate;

    @AfterEach
    void clearPrincipal() {
        SecurityContextHolder.clearContext();
    }

    private MemberVerificationReviewGuards reviewGuards() {
        return new MemberVerificationReviewGuards(memberRepository, statusRepository, securityUtils);
    }

    private MemberVerificationReviewIdempotencySupport keys() {
        return new MemberVerificationReviewIdempotencySupport(jdbcTemplate);
    }

    private static void auth(String... roles) {
        var authorities = Arrays.stream(roles).map(SimpleGrantedAuthority::new).toList();
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken("principal", null, authorities));
    }

    private static Member churchMember(Long id, Long churchId) {
        Member member = new Member();
        member.setId(id);
        if (churchId != null) {
            Church church = Church.builder().name("C").address("A").status("ACTIVE").build();
            church.setId(churchId);
            member.setChurch(church);
        }
        return member;
    }

    private static Member idOnlyMember(Long id) {
        Member member = new Member();
        member.setId(id);
        return member;
    }

    @Test
    void reviewAuthorityNullElementDeniedFailClosed() {
        GrantedAuthority nil = mock(GrantedAuthority.class);
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken("principal", null, List.of(nil)));
        assertThrows(MemberVerificationExceptions.VerificationAdminOnlyException.class,
                () -> reviewGuards().requireReviewAuthority());
        verifyNoInteractions(memberRepository, statusRepository);
    }

    @Test
    void revokeAuthorityNullElementDeniedFailClosed() {
        GrantedAuthority nil = mock(GrantedAuthority.class);
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken("principal", null, List.of(nil)));
        assertThrows(MemberVerificationExceptions.VerificationAdminOnlyException.class,
                () -> reviewGuards().requireRevokeAuthority());
        verifyNoInteractions(memberRepository, statusRepository);
    }

    @Test
    void revokeAuthorityAnonymousFailsClosed() {
        auth("ROLE_ANONYMOUS");
        assertThrows(MemberProfileService.UnauthenticatedException.class,
                () -> reviewGuards().requireRevokeAuthority());
        verifyNoInteractions(memberRepository, statusRepository);
    }

    @Test
    void notSelfReviewNullReviewerIdPasses() {
        when(securityUtils.getCurrentMemberOrNull()).thenReturn(idOnlyMember(null));
        assertDoesNotThrow(() -> reviewGuards().requireNotSelfReview(churchMember(7L, 1L)));
    }

    @Test
    void resubmitScopeCallerNullDeniedWithoutLeak() {
        when(memberRepository.findById(7L)).thenReturn(Optional.of(churchMember(7L, 1L)));
        when(securityUtils.getCurrentMemberOrNull()).thenReturn(null);
        var denied = assertThrows(
                MemberVerificationExceptions.VerificationCrossChurchException.class,
                () -> reviewGuards().requireResubmitScope(7L, 1L));
        assertFalse(denied.getMessage().matches("(?s).*\\d.*"), "deny must carry no identifiers");
        verify(securityUtils, never()).hasChurchScope(anyLong(), anyBoolean());
    }

    @Test
    void resubmitScopeNullCallerIdDeniedWithoutLeak() {
        when(memberRepository.findById(7L)).thenReturn(Optional.of(churchMember(7L, 1L)));
        when(securityUtils.getCurrentMemberOrNull()).thenReturn(idOnlyMember(null));
        when(securityUtils.hasChurchScope(1L, true)).thenReturn(true);
        var denied = assertThrows(
                MemberVerificationExceptions.VerificationCrossChurchException.class,
                () -> reviewGuards().requireResubmitScope(7L, 1L));
        assertFalse(denied.getMessage().matches("(?s).*\\d.*"), "deny must carry no identifiers");
    }

    @Test
    void selfResubmissionNullCallerChurchFallsBackToScope() {
        when(memberRepository.findById(7L)).thenReturn(Optional.of(churchMember(7L, 1L)));
        when(securityUtils.getCurrentMemberOrNull()).thenReturn(idOnlyMember(7L));
        when(securityUtils.hasChurchScope(1L, true)).thenReturn(true);
        assertDoesNotThrow(() -> reviewGuards().requireResubmitScope(7L, 1L));
        verify(securityUtils).hasChurchScope(1L, true);
    }

    @Test
    void idempotencyExtractorFirstRowResolvesOutcome() throws Exception {
        doAnswer(invocation -> {
            ResultSetExtractor<String> extractor = invocation.getArgument(1);
            ResultSet rows = mock(ResultSet.class);
            when(rows.next()).thenReturn(true);
            when(rows.getString(1)).thenReturn("VERIFIED");
            return extractor.extractData(rows);
        }).when(jdbcTemplate).query(anyString(), any(ResultSetExtractor.class), any());
        assertEquals(Optional.of("VERIFIED"), keys().findOutcome("k-1"));
        assertTrue(keys().isOutcome("k-1", "VERIFIED"));
    }

    @Test
    void idempotencyExtractorEmptyRowsResolvesEmpty() throws Exception {
        doAnswer(invocation -> {
            ResultSetExtractor<String> extractor = invocation.getArgument(1);
            ResultSet rows = mock(ResultSet.class);
            when(rows.next()).thenReturn(false);
            return extractor.extractData(rows);
        }).when(jdbcTemplate).query(anyString(), any(ResultSetExtractor.class), any());
        assertTrue(keys().findOutcome("k-9").isEmpty());
        assertFalse(keys().isOutcome("k-9", "VERIFIED"));
    }
}
