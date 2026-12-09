package com.mikkytrionze.churchmanagement.profile.application.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.mikkytrionze.churchmanagement.member.domain.enums.Gender;
import com.mikkytrionze.churchmanagement.member.domain.model.Member;
import com.mikkytrionze.churchmanagement.member.domain.repository.MemberRepository;
import com.mikkytrionze.churchmanagement.profile.api.request.ProfileRequest;
import com.mikkytrionze.churchmanagement.shared.exception.ConflictException;
import com.mikkytrionze.churchmanagement.shared.security.SecurityUtils;
import com.mikkytrionze.churchmanagement.shared.util.PhoneNumberNormalizer;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * T081 round-5: pins the reachable {@code ProfileServiceImpl} attribution and
 * constraint-hint branches missed in JaCoCo (lines 150, 170/171, 173-175,
 * 177/178, 185, 188, 206/207, 209-211). Defensive null guards that production
 * can never take (COUNT(*) null, null most-specific cause) are documented as
 * dead in the round report instead of forced.
 */
class CovPushProfSearchRound5ProfileTest {

    private SecurityUtils securityUtils;
    private MemberRepository memberRepository;
    private JdbcTemplate jdbcTemplate;
    private ProfileServiceImpl service;

    @BeforeEach
    void setUp() {
        securityUtils = mock(SecurityUtils.class);
        memberRepository = mock(MemberRepository.class);
        jdbcTemplate = mock(JdbcTemplate.class);
        service = new ProfileServiceImpl(
                securityUtils, memberRepository, new PhoneNumberNormalizer(), jdbcTemplate);
    }

    private Member member() {
        return Member.builder().id(10L).firstName("John").lastName("Doe").middleName("M")
                .emailAddress("john@test.com").tel("1234567890").gender(Gender.MALE).build();
    }

    private DataIntegrityViolationException violation(String causeMessage) {
        return new DataIntegrityViolationException(
                "could not execute statement", new RuntimeException(causeMessage));
    }

    private ProfileRequest contactRequest(String tel, String email) {
        return ProfileRequest.builder().firstName("Jane").lastName("Smith")
                .tel(tel).emailAddress(email).build();
    }

    @Test
    void nullCountIsTreatedAsNotTaken() {
        when(securityUtils.getLoggedInUser()).thenReturn(member());
        when(jdbcTemplate.queryForObject(anyString(), eq(Integer.class), any(), any()))
                .thenReturn(null);
        when(memberRepository.saveAndFlush(any(Member.class)))
                .thenAnswer(inv -> inv.getArgument(0));

        ProfileRequest request = contactRequest("1234567890", "jane@test.com");

        var response = service.updateProfile(request);

        verify(memberRepository).saveAndFlush(any(Member.class));
        assertEquals("1234567890", response.getPhoneNumber());
        assertEquals("jane@test.com", response.getEmail());
    }

    @Test
    void unattributedRaceWithOnlyEmailFallsBackToEmailSignal() {
        when(securityUtils.getLoggedInUser()).thenReturn(member());
        when(jdbcTemplate.queryForObject(anyString(), eq(Integer.class), any(), any()))
                .thenReturn(0, 1);
        when(memberRepository.saveAndFlush(any(Member.class)))
                .thenThrow(violation("integrity violated without a named key"));

        ConflictException ex = assertThrows(ConflictException.class,
                () -> service.updateProfile(contactRequest(null, "jane@test.com")));

        assertEquals("EMAIL_CONFLICT", ex.getCode());
        assertEquals("email already exists", ex.getMessage());
    }

    @Test
    void unattributedRaceWithTelClearButEmailTakenFallsBackToEmailSignal() {
        when(securityUtils.getLoggedInUser()).thenReturn(member());
        when(jdbcTemplate.queryForObject(anyString(), eq(Integer.class), any(), any()))
                .thenReturn(0, 0, 0, 1);
        when(memberRepository.saveAndFlush(any(Member.class)))
                .thenThrow(violation("integrity violated without a named key"));

        ConflictException ex = assertThrows(ConflictException.class,
                () -> service.updateProfile(contactRequest("1234567890", "jane@test.com")));

        assertEquals("EMAIL_CONFLICT", ex.getCode());
        assertEquals("email already exists", ex.getMessage());
    }

    @Test
    void unattributedRaceWithNoContactsFallsBackToGenericConflict() {
        when(securityUtils.getLoggedInUser()).thenReturn(member());
        when(memberRepository.saveAndFlush(any(Member.class)))
                .thenThrow(violation("integrity violated without a named key"));

        ConflictException ex = assertThrows(ConflictException.class,
                () -> service.updateProfile(contactRequest(null, null)));

        assertEquals("CONFLICT", ex.getCode());
        assertEquals("Request conflicts with existing data", ex.getMessage());
        verify(jdbcTemplate, never()).queryForObject(anyString(), eq(Integer.class), any(), any());
    }

    @Test
    void attributionLookupFailureKeepsGenericConflict() {
        when(securityUtils.getLoggedInUser()).thenReturn(member());
        when(jdbcTemplate.queryForObject(anyString(), eq(Integer.class), any(), any()))
                .thenReturn(0).thenThrow(new IllegalStateException("db down"));
        when(memberRepository.saveAndFlush(any(Member.class)))
                .thenThrow(violation("integrity violated without a named key"));

        ConflictException ex = assertThrows(ConflictException.class,
                () -> service.updateProfile(contactRequest("1234567890", null)));

        assertEquals("CONFLICT", ex.getCode());
        assertEquals("Request conflicts with existing data", ex.getMessage());
    }

    @Test
    void legacyEmailAddressConstraintMapsToEmailSignal() {
        when(securityUtils.getLoggedInUser()).thenReturn(member());
        when(jdbcTemplate.queryForObject(anyString(), eq(Integer.class), any(), any()))
                .thenReturn(0);
        when(memberRepository.saveAndFlush(any(Member.class))).thenThrow(
                violation("Duplicate entry 'j@test.com' for key 'email_address'"));

        ConflictException ex = assertThrows(ConflictException.class,
                () -> service.updateProfile(contactRequest("1234567890", "jane@test.com")));

        assertEquals("EMAIL_CONFLICT", ex.getCode());
        assertEquals("email already exists", ex.getMessage());
    }

    @Test
    void membersTelConstraintMapsToPhoneSignal() {
        when(securityUtils.getLoggedInUser()).thenReturn(member());
        when(jdbcTemplate.queryForObject(anyString(), eq(Integer.class), any(), any()))
                .thenReturn(0);
        when(memberRepository.saveAndFlush(any(Member.class))).thenThrow(
                violation("Duplicate entry '1' for key 'members(tel_idx)'"));

        ConflictException ex = assertThrows(ConflictException.class,
                () -> service.updateProfile(contactRequest("1234567890", null)));

        assertEquals("PHONE_CONFLICT", ex.getCode());
        assertEquals("phone already exists", ex.getMessage());
    }

    @Test
    void membersSpacedTelConstraintMapsToPhoneSignal() {
        when(securityUtils.getLoggedInUser()).thenReturn(member());
        when(jdbcTemplate.queryForObject(anyString(), eq(Integer.class), any(), any()))
                .thenReturn(0);
        when(memberRepository.saveAndFlush(any(Member.class))).thenThrow(
                violation("Duplicate entry '1' for key 'members (tel)'"));

        ConflictException ex = assertThrows(ConflictException.class,
                () -> service.updateProfile(contactRequest("1234567890", null)));

        assertEquals("PHONE_CONFLICT", ex.getCode());
        assertEquals("phone already exists", ex.getMessage());
    }

    @Test
    void backtickTelConstraintMapsToPhoneSignal() {
        when(securityUtils.getLoggedInUser()).thenReturn(member());
        when(jdbcTemplate.queryForObject(anyString(), eq(Integer.class), any(), any()))
                .thenReturn(0);
        when(memberRepository.saveAndFlush(any(Member.class))).thenThrow(
                violation("Duplicate entry '1' for key `tel`"));

        ConflictException ex = assertThrows(ConflictException.class,
                () -> service.updateProfile(contactRequest("1234567890", null)));

        assertEquals("PHONE_CONFLICT", ex.getCode());
        assertEquals("phone already exists", ex.getMessage());
    }

    @Test
    void quotedTelConstraintMapsToPhoneSignal() {
        when(securityUtils.getLoggedInUser()).thenReturn(member());
        when(jdbcTemplate.queryForObject(anyString(), eq(Integer.class), any(), any()))
                .thenReturn(0);
        when(memberRepository.saveAndFlush(any(Member.class))).thenThrow(
                violation("Duplicate entry '1' for key 'tel'"));

        ConflictException ex = assertThrows(ConflictException.class,
                () -> service.updateProfile(contactRequest("1234567890", null)));

        assertEquals("PHONE_CONFLICT", ex.getCode());
        assertEquals("phone already exists", ex.getMessage());
    }
}
