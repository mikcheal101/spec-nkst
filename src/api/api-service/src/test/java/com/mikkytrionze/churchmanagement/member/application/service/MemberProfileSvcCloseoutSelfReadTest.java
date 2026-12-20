package com.mikkytrionze.churchmanagement.member.application.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.mikkytrionze.churchmanagement.church.domain.model.Church;
import com.mikkytrionze.churchmanagement.member.application.service.MemberProfileService.ProfileValidationException;
import com.mikkytrionze.churchmanagement.member.domain.enums.Gender;
import com.mikkytrionze.churchmanagement.member.domain.model.Member;
import com.mikkytrionze.churchmanagement.member.domain.model.MemberProfile;
import com.mikkytrionze.churchmanagement.member.domain.repository.MediaAssetRepository;
import com.mikkytrionze.churchmanagement.member.domain.repository.MemberProfileRepository;
import com.mikkytrionze.churchmanagement.member.domain.repository.MemberRepository;
import com.mikkytrionze.churchmanagement.member.domain.repository.MemberVerificationStatusRepository;
import com.mikkytrionze.churchmanagement.search.application.service.SearchOutboxService;
import com.mikkytrionze.churchmanagement.search.domain.model.SearchEntityType;
import com.mikkytrionze.churchmanagement.shared.security.SecurityUtils;
import com.mikkytrionze.churchmanagement.shared.util.PhoneNumberNormalizer;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.util.ReflectionTestUtils;

/**
 * Closeout coverage for self-service updates, reads and resume: null bodies,
 * unchanged contacts, field errors, role rendering and missing-field flags.
 */
class MemberProfileSvcCloseoutSelfReadTest {

    static final class CountJdbc extends JdbcTemplate {
        @Override
        @SuppressWarnings("unchecked")
        public <T> T queryForObject(String sql, Class<T> type, Object... args) {
            return (T) Integer.valueOf(0);
        }
    }

    private static Church church(long id) {
        Church church = Church.builder().name("C").address("A").status("ACTIVE").build();
        church.setId(id);
        return church;
    }

    private static Member member() {
        Member member = Member.builder().tel("234800000001").firstName("Ada")
                .lastName("Obi").gender(Gender.FEMALE).church(church(7L))
                .emailAddress("ada@x.test").userId(90L).build();
        member.setId(42L);
        return member;
    }

    private static MemberProfileService service(MemberProfileRepository profiles,
            MemberRepository members, Member caller) {
        MemberProfileService service = rawService(profiles, members, caller);
        ReflectionTestUtils.setField(service, "searchOutboxService",
                mock(SearchOutboxService.class));
        return service;
    }

    private static MemberProfileService rawService(MemberProfileRepository profiles,
            MemberRepository members, Member caller) {
        MemberVerificationStatusRepository statuses =
                mock(MemberVerificationStatusRepository.class);
        when(statuses.findById(42L)).thenReturn(Optional.empty());
        SecurityUtils security = mock(SecurityUtils.class);
        when(security.getLoggedInUser()).thenReturn(caller);
        MemberRepository memberRepo = members != null ? members : mock(MemberRepository.class);
        when(memberRepo.saveAndFlush(any())).thenAnswer(inv -> inv.getArgument(0));
        return new MemberProfileService(profiles, statuses, memberRepo,
                mock(MediaAssetRepository.class), mock(MemberMediaService.class),
                security, new PhoneNumberNormalizer(), new CountJdbc());
    }

    @Test
    void nullBodyTreatedAsEmpty() {
        MemberProfileRepository profiles = mock(MemberProfileRepository.class);
        Map<String, Object> view = service(profiles, null, member()).updateSelfProfile(null);
        assertEquals("234800000001", view.get("phone"));
    }

    @Test
    void unchangedContactsSkipWrites() {
        MemberProfileRepository profiles = mock(MemberProfileRepository.class);
        when(profiles.findByMemberId(42L)).thenReturn(Optional.empty());
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("phone", "234800000001");
        body.put("email", "ada@x.test");
        body.put("address", null);
        Map<String, Object> view =
                service(profiles, null, member()).updateSelfProfile(body);
        assertEquals("ada@x.test", view.get("email"));
    }

    @Test
    void selfUpdateEnqueuesSearchUpsertWithCorrelationId() {
        MemberProfileRepository profiles = mock(MemberProfileRepository.class);
        when(profiles.findByMemberId(42L)).thenReturn(Optional.empty());
        MemberProfileService service = service(profiles, null, member());
        SearchOutboxService search = mock(SearchOutboxService.class);
        ReflectionTestUtils.setField(service, "searchOutboxService", search);
        org.slf4j.MDC.put("correlationId", "corr-self-update");
        try {
            service.updateSelfProfile(Map.of("phone", "234800000099"));
        } finally {
            org.slf4j.MDC.remove("correlationId");
        }
        verify(search).enqueueUpsert(eq(SearchEntityType.MEMBER), eq(42L), anyLong(),
                eq("corr-self-update"));
    }

    @Test
    void unchangedSelfUpdateSkipsTheSearchUpsert() {
        MemberProfileRepository profiles = mock(MemberProfileRepository.class);
        when(profiles.findByMemberId(42L)).thenReturn(Optional.empty());
        MemberRepository memberRepo = mock(MemberRepository.class);
        MemberProfileService service = service(profiles, memberRepo, member());
        SearchOutboxService search = mock(SearchOutboxService.class);
        ReflectionTestUtils.setField(service, "searchOutboxService", search);

        service.updateSelfProfile(Map.of("phone", "234800000001"));

        verify(search, org.mockito.Mockito.never()).enqueueUpsert(
                org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any(),
                anyLong(), org.mockito.ArgumentMatchers.any());
        // Unchanged contacts must not flush a write either.
        verify(memberRepo, org.mockito.Mockito.never()).saveAndFlush(any());
    }

    @Test
    void changedSelfUpdateWithoutOutboxFailsLoudly() {
        MemberProfileRepository profiles = mock(MemberProfileRepository.class);
        when(profiles.findByMemberId(42L)).thenReturn(Optional.empty());
        MemberProfileService service =
                rawService(profiles, mock(MemberRepository.class), member());

        IllegalStateException failure = assertThrows(IllegalStateException.class,
                () -> service.updateSelfProfile(Map.of("phone", "234800000099")));

        assertTrue(failure.getMessage().contains("SearchOutboxService is required"));
    }

    @Test
    void nullEmailAndAddressStoredAsNull() {
        MemberProfileRepository profiles = mock(MemberProfileRepository.class);
        when(profiles.findByMemberId(42L)).thenReturn(Optional.empty());
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("phone", "234800000001");
        body.put("email", null);
        body.put("address", null);
        Map<String, Object> view =
                service(profiles, null, member()).updateSelfProfile(body);
        assertNull(view.get("email"));
    }

    @Test
    void phoneErrorsRejected() {
        MemberProfileRepository profiles = mock(MemberProfileRepository.class);
        MemberProfileService service = service(profiles, null, member());
        assertEquals("phone is required", assertThrows(ProfileValidationException.class,
                () -> service.updateSelfProfile(Map.of("phone", "  "))).getFields()
                .get("phone"));
        assertEquals("phone is required", assertThrows(ProfileValidationException.class,
                () -> {
                    Map<String, Object> body = new LinkedHashMap<>();
                    body.put("phone", null);
                    service.updateSelfProfile(body);
                }).getFields().get("phone"));
        assertEquals("phone must be a string", assertThrows(ProfileValidationException.class,
                () -> service.updateSelfProfile(Map.of("phone", 42))).getFields()
                .get("phone"));
        assertEquals("phone must be 7 to 50 digits",
                assertThrows(ProfileValidationException.class,
                        () -> service.updateSelfProfile(Map.of("phone", "123")))
                        .getFields().get("phone"));
        assertEquals("phone must be 7 to 50 digits",
                assertThrows(ProfileValidationException.class, () -> service
                        .updateSelfProfile(Map.of("phone", "9".repeat(60))))
                        .getFields().get("phone"));
    }

    @Test
    void emailErrorsRejected() {
        MemberProfileRepository profiles = mock(MemberProfileRepository.class);
        MemberProfileService service = service(profiles, null, member());
        assertEquals("email must be a string or null",
                assertThrows(ProfileValidationException.class,
                        () -> service.updateSelfProfile(Map.of("email", 42))).getFields()
                        .get("email"));
        assertEquals("email must be a valid email address",
                assertThrows(ProfileValidationException.class,
                        () -> service.updateSelfProfile(Map.of("email", "not-an-email")))
                        .getFields().get("email"));
        assertEquals("email must be a valid email address",
                assertThrows(ProfileValidationException.class, () -> service
                        .updateSelfProfile(Map.of("email",
                                "x".repeat(400) + "@example.test")))
                        .getFields().get("email"));
    }

    @Test
    void addressErrorsRejected() {
        MemberProfileRepository profiles = mock(MemberProfileRepository.class);
        MemberProfileService service = service(profiles, null, member());
        assertEquals("address must be a string or null",
                assertThrows(ProfileValidationException.class,
                        () -> service.updateSelfProfile(Map.of("address", 42))).getFields()
                        .get("address"));
        assertEquals("address must be at most 500 characters",
                assertThrows(ProfileValidationException.class, () -> service
                        .updateSelfProfile(Map.of("address", "a".repeat(501))))
                        .getFields().get("address"));
    }

    @Test
    void blankAddressStoredAsNull() {
        MemberProfileRepository profiles = mock(MemberProfileRepository.class);
        when(profiles.findByMemberId(42L)).thenReturn(Optional.empty());
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("phone", "234800000001");
        body.put("address", "   ");
        Map<String, Object> view =
                service(profiles, null, member()).updateSelfProfile(body);
        assertNull(view.get("address"));
    }

    @Test
    void nullTierAndNamedUserTypeRendered() {
        Member caller = member();
        caller.setTier(null);
        caller.setUserType("Pastor ");
        MemberProfileRepository profiles = mock(MemberProfileRepository.class);
        Map<String, Object> view = service(profiles, null, caller).getSelfProfile();
        assertNull(view.get("memberClass"));
        assertEquals("PASTOR", view.get("role"));
    }

    @Test
    void blankUserTypeFallsBackToAdmin() {
        Member caller = member();
        caller.setUserType("  ");
        caller.setAdmin(true);
        MemberProfileRepository profiles = mock(MemberProfileRepository.class);
        Map<String, Object> view = service(profiles, null, caller).getSelfProfile();
        assertEquals("ADMIN", view.get("role"));
    }

    @Test
    void resumeFlagsBlankPlaceAndMissingPostal() {
        MemberProfile profile = new MemberProfile();
        profile.setMemberId(42L);
        profile.setChurchId(7L);
        profile.setDisplayName("Ada Obi");
        profile.setStreet("1 Main");
        profile.setCity("Lagos");
        profile.setStateOrRegion("LA");
        profile.setCountry("Nigeria");
        profile.setBaptismStatus(MemberProfile.BaptismStatus.BAPTIZED);
        profile.setBaptismDate(LocalDate.of(2020, 5, 1));
        profile.setBaptismPlace("Chapel");
        profile.setCommunicantStatus(MemberProfile.CommunicantStatus.COMMUNICANT);
        profile.setCommunicantDate(LocalDate.of(2021, 6, 1));
        profile.setCommunicantPlace("  ");
        MemberProfileRepository profiles = mock(MemberProfileRepository.class);
        when(profiles.findByMemberId(42L)).thenReturn(Optional.of(profile));
        Map<String, Object> view = service(profiles, null, member()).resumeDraft();
        assertTrue(((List<?>) view.get("missingFields")).contains("postalCode"));
        assertTrue(((List<?>) view.get("missingFields"))
                .contains("communicantPlace"));
    }

    @Test
    void resumeFlagsNullCommunicantPlace() {
        MemberProfile profile = new MemberProfile();
        profile.setMemberId(42L);
        profile.setChurchId(7L);
        profile.setDisplayName("Ada Obi");
        profile.setStreet("1 Main");
        profile.setCity("Lagos");
        profile.setStateOrRegion("LA");
        profile.setCountry("Nigeria");
        profile.setPostalCode("100001");
        profile.setBaptismStatus(MemberProfile.BaptismStatus.BAPTIZED);
        profile.setBaptismDate(LocalDate.of(2020, 5, 1));
        profile.setBaptismPlace("Chapel");
        profile.setCommunicantStatus(MemberProfile.CommunicantStatus.COMMUNICANT);
        profile.setCommunicantDate(LocalDate.of(2021, 6, 1));
        MemberProfileRepository profiles = mock(MemberProfileRepository.class);
        when(profiles.findByMemberId(42L)).thenReturn(Optional.of(profile));
        Map<String, Object> view = service(profiles, null, member()).resumeDraft();
        assertTrue(((List<?>) view.get("missingFields"))
                .contains("communicantPlace"));
    }
}
