package com.mikkytrionze.churchmanagement.profile.application.service;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.mikkytrionze.churchmanagement.member.domain.enums.Gender;
import com.mikkytrionze.churchmanagement.member.domain.model.Member;
import com.mikkytrionze.churchmanagement.member.domain.repository.MemberRepository;
import com.mikkytrionze.churchmanagement.profile.api.request.ProfileRequest;
import com.mikkytrionze.churchmanagement.profile.api.response.ProfileResponse;
import com.mikkytrionze.churchmanagement.shared.exception.ConflictException;
import com.mikkytrionze.churchmanagement.shared.security.SecurityUtils;
import com.mikkytrionze.churchmanagement.shared.util.PhoneNumberNormalizer;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;

@ExtendWith(MockitoExtension.class)
class ProfileServiceImplTest {

    @Mock private SecurityUtils securityUtils;
    @Mock private MemberRepository memberRepository;
    @Mock private JdbcTemplate jdbcTemplate;
    // Real canonicalizer: formatting variants must collapse to the same digits.
    private final PhoneNumberNormalizer phoneNumberNormalizer = new PhoneNumberNormalizer();
    private ProfileServiceImpl profileService;

    @BeforeEach
    void setUp() {
        profileService = new ProfileServiceImpl(
                securityUtils, memberRepository, phoneNumberNormalizer, jdbcTemplate);
    }

    /**
     * T135: stubs the deleted-inclusive canonical lookup backing the
     * ProfileServiceImpl pre-check. The stub answers per column so phone and
     * email contention are pinned independently; the lookup intentionally
     * covers soft-deleted rows (no {@code deleted} predicate), mirroring the
     * MemberProfileService JDBC check.
     */
    private void stubCanonicalCounts(int telCount, int emailCount) {
        when(jdbcTemplate.queryForObject(anyString(), eq(Integer.class), any(), any()))
                .thenAnswer(invocation -> {
                    String sql = invocation.getArgument(0);
                    return sql.contains("canonical_email") ? emailCount : telCount;
                });
    }

    private Member member() {
        return Member.builder().id(10L).firstName("John").lastName("Doe").middleName("M")
                .emailAddress("john@test.com").tel("1234567890").gender(Gender.MALE).build();
    }

    @Test
    void shouldGetProfileWithPhoneNumberAsUsername() {
        when(securityUtils.getLoggedInUser()).thenReturn(member());
        ProfileResponse response = profileService.getProfile();
        assertEquals("1234567890", response.getUsername());
        assertEquals("john@test.com", response.getEmail());
    }

    @Test
    void shouldNotClobberUnspecifiedFieldsOnPartialSafeUpdate() {
        Member existing = member();
        when(securityUtils.getLoggedInUser()).thenReturn(existing);
        stubCanonicalCounts(0, 0);
        when(memberRepository.saveAndFlush(any(Member.class))).thenAnswer(inv -> inv.getArgument(0));

        ProfileRequest request = ProfileRequest.builder().firstName("Jane").lastName("Doe").tel("1234567890").build();
        // emailAddress/middleName intentionally omitted (null) -> must not clobber existing values
        ProfileResponse response = profileService.updateProfile(request);

        ArgumentCaptor<Member> captor = ArgumentCaptor.forClass(Member.class);
        verify(memberRepository).saveAndFlush(captor.capture());
        Member saved = captor.getValue();
        assertEquals("Jane", saved.getFirstName());
        assertEquals("Doe", saved.getLastName());
        assertEquals("M", saved.getMiddleName());
        assertEquals("john@test.com", saved.getEmailAddress());
        assertEquals("1234567890", saved.getTel());
        assertEquals("john@test.com", response.getEmail());
    }

    @Test
    void shouldRejectCanonicalPhoneFormattingVariantsWithExactPhoneSignal() {
        // T118 (FR-121): "+234 803-123-4567" canonicalizes to "2348031234567"; a literal
        // existsByTel comparison would miss it, the canonical pre-check must not.
        Member existing = member();
        existing.setTel("2348031234567");
        when(securityUtils.getLoggedInUser()).thenReturn(existing);
        stubCanonicalCounts(1, 0);

        ProfileRequest request = ProfileRequest.builder()
                .firstName("Jane").lastName("Smith").tel("+234 803-123-4567").build();
        ConflictException ex = assertThrows(ConflictException.class,
                () -> profileService.updateProfile(request));
        assertEquals("PHONE_CONFLICT", ex.getCode());
        assertEquals("phone already exists", ex.getMessage());
        verify(memberRepository, never()).saveAndFlush(any());
    }

    @Test
    void shouldRejectCaseVariantEmailWithExactEmailSignal() {
        // T118 (FR-121): "JOHN@TEST.COM" canonicalizes to the stored "john@test.com".
        when(securityUtils.getLoggedInUser()).thenReturn(member());
        stubCanonicalCounts(0, 1);

        ProfileRequest request = ProfileRequest.builder().firstName("Jane").lastName("Smith")
                .tel("1234567890").emailAddress("  JOHN@TEST.COM ").build();
        ConflictException ex = assertThrows(ConflictException.class,
                () -> profileService.updateProfile(request));
        assertEquals("EMAIL_CONFLICT", ex.getCode());
        assertEquals("email already exists", ex.getMessage());
        verify(memberRepository, never()).saveAndFlush(any());
    }

    @Test
    void shouldAllowSameUserExistingContactValues() {
        Member existing = member();
        when(securityUtils.getLoggedInUser()).thenReturn(existing);
        stubCanonicalCounts(0, 0);
        when(memberRepository.saveAndFlush(any(Member.class))).thenAnswer(inv -> inv.getArgument(0));

        ProfileRequest request = ProfileRequest.builder()
                .firstName("John").lastName("Doe").tel("1234567890").emailAddress("john@test.com").build();
        assertDoesNotThrow(() -> profileService.updateProfile(request));
        verify(memberRepository).saveAndFlush(any(Member.class));
    }

    @Test
    void shouldApplyLastSaveWinsForSequentialUpdates() {
        Member existing = member();
        when(securityUtils.getLoggedInUser()).thenReturn(existing);
        stubCanonicalCounts(0, 0);
        when(memberRepository.saveAndFlush(any(Member.class))).thenAnswer(inv -> inv.getArgument(0));

        ProfileRequest first = ProfileRequest.builder().firstName("Jane").lastName("Doe").tel("1234567890").emailAddress("jane1@test.com").build();
        ProfileRequest second = ProfileRequest.builder().firstName("Janet").lastName("Doe").tel("1234567890").emailAddress("jane2@test.com").build();

        profileService.updateProfile(first);
        ProfileResponse latest = profileService.updateProfile(second);

        assertEquals("Janet", existing.getFirstName());
        assertEquals("jane2@test.com", existing.getEmailAddress());
        assertEquals("Janet", latest.getFirstName());
        assertEquals("jane2@test.com", latest.getEmail());
        verify(memberRepository, times(2)).saveAndFlush(any(Member.class));
    }

    @Test
    void updateProfile_skipsConflictChecksAndMutationsForNullOrBlankFields() {
        Member m = member();
        when(securityUtils.getLoggedInUser()).thenReturn(m);
        when(memberRepository.saveAndFlush(any(Member.class))).thenAnswer(inv -> inv.getArgument(0));

        ProfileRequest request = new ProfileRequest();
        request.setFirstName("  ");
        request.setLastName(null);
        request.setMiddleName("  ");
        request.setEmailAddress(" ");
        request.setTel(" ");

        ProfileResponse response = profileService.updateProfile(request);

        verify(jdbcTemplate, never()).queryForObject(anyString(), eq(Integer.class), any(), any());
        assertEquals("John", response.getFirstName());
        assertEquals("Doe", response.getLastName());
        assertNull(response.getEmail());
        assertEquals("1234567890", response.getPhoneNumber());
    }

    @Test
    void updateProfile_setsNullWhenOptionalFieldsExplicitlyCleared() {
        Member m = member();
        m.setMiddleName("X");
        m.setEmailAddress("old@test.com");
        when(securityUtils.getLoggedInUser()).thenReturn(m);
        when(memberRepository.saveAndFlush(any(Member.class))).thenAnswer(inv -> inv.getArgument(0));

        ProfileRequest request = new ProfileRequest();
        request.setMiddleName("");
        request.setEmailAddress("");

        ProfileResponse response = profileService.updateProfile(request);

        ArgumentCaptor<Member> captor = ArgumentCaptor.forClass(Member.class);
        verify(memberRepository).saveAndFlush(captor.capture());
        assertNull(captor.getValue().getMiddleName());
        assertNull(captor.getValue().getEmailAddress());
        assertNull(response.getMiddleName());
        assertNull(response.getEmail());
    }

    @Test
    void updateProfile_storesCanonicalContactValues() {
        Member m = member();
        when(securityUtils.getLoggedInUser()).thenReturn(m);
        stubCanonicalCounts(0, 0);
        when(memberRepository.saveAndFlush(any(Member.class))).thenAnswer(inv -> inv.getArgument(0));

        ProfileRequest request = new ProfileRequest();
        request.setTel("+234 803-123-4567");
        request.setEmailAddress("  Jane@TEST.com ");

        profileService.updateProfile(request);

        ArgumentCaptor<Member> captor = ArgumentCaptor.forClass(Member.class);
        verify(memberRepository).saveAndFlush(captor.capture());
        assertEquals("2348031234567", captor.getValue().getTel());
        assertEquals("jane@test.com", captor.getValue().getEmailAddress());
    }

    @Test
    void updateProfile_mapsPhoneRaceToExactPhoneSignal() {
        // T118 (FR-121): both requests pass the pre-check; the canonical_tel unique
        // arbitrates and the loser keeps the exact 409 shape.
        Member m = member();
        when(securityUtils.getLoggedInUser()).thenReturn(m);
        stubCanonicalCounts(0, 0);
        when(memberRepository.saveAndFlush(any(Member.class))).thenThrow(new DataIntegrityViolationException(
                "Unique index or primary key violation",
                new RuntimeException("Unique index or primary key violation: "
                        + "\"PUBLIC.UQ_MEMBERS_CANONICAL_TEL_INDEX ON PUBLIC.MEMBERS(CANONICAL_TEL)\"")));

        ProfileRequest request = ProfileRequest.builder()
                .firstName("Jane").lastName("Smith").tel("9999999999").build();
        ConflictException ex = assertThrows(ConflictException.class,
                () -> profileService.updateProfile(request));
        assertEquals("PHONE_CONFLICT", ex.getCode());
        assertEquals("phone already exists", ex.getMessage());
    }

    @Test
    void updateProfile_mapsEmailRaceToExactEmailSignal() {
        Member m = member();
        when(securityUtils.getLoggedInUser()).thenReturn(m);
        stubCanonicalCounts(0, 0);
        when(memberRepository.saveAndFlush(any(Member.class))).thenThrow(new DataIntegrityViolationException(
                "Unique index or primary key violation",
                new RuntimeException("Unique index or primary key violation: "
                        + "\"PUBLIC.UQ_MEMBERS_CANONICAL_EMAIL_INDEX ON PUBLIC.MEMBERS(CANONICAL_EMAIL)\"")));

        ProfileRequest request = ProfileRequest.builder().firstName("Jane").lastName("Smith")
                .tel("1234567890").emailAddress("jane@test.com").build();
        ConflictException ex = assertThrows(ConflictException.class,
                () -> profileService.updateProfile(request));
        assertEquals("EMAIL_CONFLICT", ex.getCode());
        assertEquals("email already exists", ex.getMessage());
    }

    /**
     * T135 (FR-121): a phone held by a soft-deleted row is caught by the
     * deleted-inclusive pre-check with the exact {@code PHONE_CONFLICT} signal.
     * The lookup covers every row (no {@code deleted} predicate) because the
     * database uniques do too; derived repository checks inherit
     * {@code deleted = false} and would miss it.
     */
    @Test
    void updateProfile_deletedHeldPhone_returnsExactPhoneSignalFromPreCheck() {
        Member m = member();
        when(securityUtils.getLoggedInUser()).thenReturn(m);
        stubCanonicalCounts(1, 0);

        ProfileRequest request = ProfileRequest.builder()
                .firstName("Jane").lastName("Smith").tel("+234 803-777-8888").build();
        ConflictException ex = assertThrows(ConflictException.class,
                () -> profileService.updateProfile(request));
        assertEquals("PHONE_CONFLICT", ex.getCode());
        assertEquals("phone already exists", ex.getMessage());
        verify(memberRepository, never()).saveAndFlush(any(Member.class));
    }

    /**
     * T135 (FR-121): email mirror of
     * {@link #updateProfile_deletedHeldPhone_returnsExactPhoneSignalFromPreCheck}.
     */
    @Test
    void updateProfile_deletedHeldEmail_returnsExactEmailSignalFromPreCheck() {
        Member m = member();
        when(securityUtils.getLoggedInUser()).thenReturn(m);
        stubCanonicalCounts(0, 1);

        ProfileRequest request = ProfileRequest.builder().firstName("Jane").lastName("Smith")
                .tel("1234567890").emailAddress("  Gone.Holder@EXAMPLE.test ").build();
        ConflictException ex = assertThrows(ConflictException.class,
                () -> profileService.updateProfile(request));
        assertEquals("EMAIL_CONFLICT", ex.getCode());
        assertEquals("email already exists", ex.getMessage());
        verify(memberRepository, never()).saveAndFlush(any(Member.class));
    }

    /**
     * T135 (FR-121): when the database error text names no constraint, the
     * write-path attribution falls back to the same deleted-inclusive lookup
     * (not the deleted-filtered derived check). Simulates a race: the
     * pre-check passes, the flush loses to a concurrent commit, and the
     * fallback re-check then sees the winner and keeps the exact signal
     * instead of escaping as generic {@code CONFLICT}.
     */
    @Test
    void updateProfile_unrecognizedRaceTextFallsBackToDeletedInclusiveLookup() {
        Member m = member();
        when(securityUtils.getLoggedInUser()).thenReturn(m);
        when(jdbcTemplate.queryForObject(anyString(), eq(Integer.class), any(), any()))
                .thenReturn(0, 1);
        when(memberRepository.saveAndFlush(any(Member.class))).thenThrow(new DataIntegrityViolationException(
                "could not execute statement",
                new RuntimeException("integrity constraint violated without a named key")));

        ProfileRequest request = ProfileRequest.builder()
                .firstName("Jane").lastName("Smith").tel("9999999999").build();
        ConflictException ex = assertThrows(ConflictException.class,
                () -> profileService.updateProfile(request));
        assertEquals("PHONE_CONFLICT", ex.getCode());
        assertEquals("phone already exists", ex.getMessage());
    }

    @Test
    void toResponse_usesEmailAsUsernameWhenTelMissing() {
        Member m = member();
        m.setTel(null);
        m.setEmailAddress("user@test.com");
        when(securityUtils.getLoggedInUser()).thenReturn(m);

        ProfileResponse response = profileService.getProfile();

        assertNull(response.getPhoneNumber());
        assertEquals("user@test.com", response.getEmail());
        assertEquals("user@test.com", response.getUsername());
    }
}
