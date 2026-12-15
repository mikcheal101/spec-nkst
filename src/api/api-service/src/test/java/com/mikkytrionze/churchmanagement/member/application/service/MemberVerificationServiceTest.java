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
 * T019 (026-member-verification-review, FR-007): pins the rejection reason
 * rule "10 to 500 characters after trim".
 */
@ExtendWith(MockitoExtension.class)
class MemberVerificationServiceTest {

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
        pendingRow();
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    private void pendingRow() {
        MemberVerificationStatus row = MemberVerificationStatus.builder()
                .memberId(7L).status(MemberVerificationStatus.PENDING_VERIFICATION)
                .version(1).build();
        lenient().when(verificationStatusRepository.findById(7L)).thenReturn(Optional.of(row));
        lenient().when(verificationStatusRepository.saveAndFlush(any()))
                .thenAnswer(inv -> inv.getArgument(0));
    }

    @Test
    void reject_withTenCharReason_succeeds() {
        Map<String, Object> result =
                service.reject(7L, 1L, List.of("1234567890"), List.of(), "reason-key-10");

        assertEquals(MemberVerificationStatus.REJECTED, result.get("newStatus"));
        assertEquals(List.of("1234567890"), result.get("reasons"));
    }

    @Test
    void reject_withFiveHundredCharReason_succeeds() {
        String reason = "a".repeat(500);

        Map<String, Object> result =
                service.reject(7L, 1L, List.of(reason), List.of(), "reason-key-500");

        assertEquals(MemberVerificationStatus.REJECTED, result.get("newStatus"));
        assertEquals(List.of(reason), result.get("reasons"));
    }

    @Test
    void reject_withEmptyReason_failsValidation() {
        assertThrows(MemberVerificationService.VerificationValidationException.class,
                () -> service.reject(7L, 1L, List.of(), List.of(), "reason-key-empty"));

        verify(verificationStatusRepository, never()).saveAndFlush(any());
    }

    @Test
    void reject_withWhitespaceOnlyReason_failsValidation() {
        assertThrows(MemberVerificationService.VerificationValidationException.class,
                () -> service.reject(7L, 1L, List.of("    "), List.of(), "reason-key-blank"));

        verify(verificationStatusRepository, never()).saveAndFlush(any());
    }

    @Test
    void reject_withNineCharReason_failsValidation() {
        assertThrows(MemberVerificationService.VerificationValidationException.class,
                () -> service.reject(7L, 1L, 1, List.of("123456789"), List.of(), "reason-key-9"));

        verify(verificationStatusRepository, never()).saveAndFlush(any());
    }

    @Test
    void reject_withFiveHundredOneCharReason_failsValidation() {
        String reason = "a".repeat(501);

        assertThrows(MemberVerificationService.VerificationValidationException.class,
                () -> service.reject(7L, 1L, 1, List.of(reason), List.of(), "reason-key-501"));

        verify(verificationStatusRepository, never()).saveAndFlush(any());
    }

    @Test
    void reject_withPaddedTenCharReason_trimsBeforeMeasure() {
        Map<String, Object> result = service.reject(7L, 1L, List.of("   1234567890   "),
                List.of(), "reason-key-trim-ok");

        assertEquals(MemberVerificationStatus.REJECTED, result.get("newStatus"));
        assertEquals(List.of("1234567890"), result.get("reasons"));
    }

    @Test
    void reject_withPaddedNineCharReason_trimsBeforeMeasure() {
        assertThrows(MemberVerificationService.VerificationValidationException.class,
                () -> service.reject(7L, 1L, 1, List.of("   123456789   "), List.of(),
                        "reason-key-trim-short"));

        verify(verificationStatusRepository, never()).saveAndFlush(any());
    }
}
