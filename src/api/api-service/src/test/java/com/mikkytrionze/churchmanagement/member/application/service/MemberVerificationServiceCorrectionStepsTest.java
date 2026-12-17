package com.mikkytrionze.churchmanagement.member.application.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.mikkytrionze.churchmanagement.church.domain.model.Church;
import com.mikkytrionze.churchmanagement.member.domain.model.Member;
import com.mikkytrionze.churchmanagement.member.domain.model.MemberVerificationStatus;
import com.mikkytrionze.churchmanagement.member.domain.repository.MemberRepository;
import com.mikkytrionze.churchmanagement.member.domain.repository.MemberVerificationStatusRepository;
import com.mikkytrionze.churchmanagement.shared.security.SecurityUtils;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;

/**
 * T121 (019-member-mobile-onboarding, SC-005): pins the recorded reading that rejection
 * reasons are mandatory while correction steps are optional (empty allowed).
 */
@ExtendWith(MockitoExtension.class)
class MemberVerificationServiceCorrectionStepsTest {

    @Mock private MemberRepository memberRepository;
    @Mock private MemberVerificationStatusRepository verificationStatusRepository;
    @Mock private MemberProfileService memberProfileService;
    @Mock private SecurityUtils securityUtils;
    @Mock private JdbcTemplate jdbcTemplate;

    private MemberVerificationService service;

    @BeforeEach
    void setUp() {
        service = new MemberVerificationService(memberRepository, verificationStatusRepository,
                memberProfileService, securityUtils, jdbcTemplate);
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken("admin", null,
                        List.of(new SimpleGrantedAuthority("ROLE_ADMIN"))));
        when(memberRepository.findById(7L)).thenReturn(Optional.of(Member.builder()
                .id(7L).firstName("Grace").lastName("Member")
                .church(Church.builder().id(1L).name("Central").build()).build()));
        lenient().when(securityUtils.getCurrentUserIdOrNull()).thenReturn(99L);
        lenient().when(jdbcTemplate.update(
                        any(org.springframework.jdbc.core.PreparedStatementCreator.class),
                        any(org.springframework.jdbc.support.KeyHolder.class)))
                .thenAnswer(inv -> {
                    ((GeneratedKeyHolder) inv.getArgument(1)).getKeyList()
                            .add(Collections.singletonMap("id", 1L));
                    return 1;
                });
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    private void pendingRow() {
        MemberVerificationStatus row = MemberVerificationStatus.builder()
                .memberId(7L).status(MemberVerificationStatus.PENDING_VERIFICATION).build();
        lenient().when(verificationStatusRepository.findById(7L)).thenReturn(Optional.of(row));
        lenient().when(verificationStatusRepository.saveAndFlush(any())).thenAnswer(inv -> inv.getArgument(0));
    }

    @Test
    void reject_withNullCorrectionSteps_succeedsWithEmptySteps() {
        pendingRow();

        Map<String, Object> result =
                service.reject(7L, 1L, List.of("Photo unreadable"), null, "step-key-1");

        assertEquals(MemberVerificationStatus.REJECTED, result.get("newStatus"));
        assertEquals(List.of("Photo unreadable"), result.get("reasons"));
        assertEquals(List.of(), result.get("correctionSteps"));
        verify(verificationStatusRepository).saveAndFlush(any());
    }

    @Test
    void reject_withEmptyCorrectionSteps_succeedsWithEmptySteps() {
        pendingRow();

        Map<String, Object> result =
                service.reject(7L, 1L, List.of("Photo unreadable"), List.of(), "step-key-2");

        assertEquals(MemberVerificationStatus.REJECTED, result.get("newStatus"));
        assertEquals(List.of(), result.get("correctionSteps"));
        verify(verificationStatusRepository).saveAndFlush(any());
    }

    @Test
    void reject_withBlankOnlyReasons_failsReasonsMandatory() {
        pendingRow();

        MemberVerificationService.VerificationValidationException ex = assertThrows(
                MemberVerificationService.VerificationValidationException.class,
                () -> service.reject(7L, 1L, List.of("   "),
                        List.of("Upload a clear photo"), "step-key-3"));

        assertEquals("at least one rejection reason is required", ex.getFields().get("reasons"));
        verify(verificationStatusRepository, never()).saveAndFlush(any());
        verify(jdbcTemplate, never()).update(
                any(org.springframework.jdbc.core.PreparedStatementCreator.class),
                any(org.springframework.jdbc.support.KeyHolder.class));
    }
}
