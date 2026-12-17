package com.mikkytrionze.churchmanagement.member.application.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.mikkytrionze.churchmanagement.church.domain.model.Church;
import com.mikkytrionze.churchmanagement.member.application.service.MemberProfileService.ContactConflictException;
import com.mikkytrionze.churchmanagement.member.domain.enums.Gender;
import com.mikkytrionze.churchmanagement.member.domain.model.Member;
import com.mikkytrionze.churchmanagement.member.domain.model.MemberProfile;
import com.mikkytrionze.churchmanagement.member.domain.model.MemberVerificationStatus;
import com.mikkytrionze.churchmanagement.member.domain.repository.MediaAssetRepository;
import com.mikkytrionze.churchmanagement.member.domain.repository.MemberProfileRepository;
import com.mikkytrionze.churchmanagement.member.domain.repository.MemberRepository;
import com.mikkytrionze.churchmanagement.member.domain.repository.MemberVerificationStatusRepository;
import com.mikkytrionze.churchmanagement.shared.security.SecurityUtils;
import com.mikkytrionze.churchmanagement.shared.util.PhoneNumberNormalizer;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Behavioral coverage for draft save/resume: postal-code rule, replay,
 * validation, uniqueness, photo ownership and state guards.
 */
class CovPushMediaProfileRound4ProfileTest {

    static final class CountJdbc extends JdbcTemplate {
        int telCount;
        int emailCount;

        @Override
        @SuppressWarnings("unchecked")
        public <T> T queryForObject(String sql, Class<T> type, Object... args) {
            if (sql.contains("canonical_email")) {
                return (T) Integer.valueOf(emailCount);
            }
            return (T) Integer.valueOf(telCount);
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
                .emailAddress("a@x.test").userId(90L).build();
        member.setId(42L);
        return member;
    }

    private static MemberProfileService service(MemberProfileRepository profiles,
            MemberVerificationStatusRepository statuses, MemberRepository members,
            MediaAssetRepository assets, MemberMediaService media, SecurityUtils security,
            CountJdbc jdbc) {
        return new MemberProfileService(profiles, statuses, members, assets, media,
                security, new PhoneNumberNormalizer(), jdbc);
    }

    private static void editable(MemberVerificationStatusRepository statuses) {
        when(statuses.findById(42L)).thenReturn(Optional.empty());
    }

    @Test
    void postalCodeRuleMatrix() {
        assertFalse(MemberProfileService.countryUsesPostalCodes(null));
        assertFalse(MemberProfileService.countryUsesPostalCodes("  "));
        assertFalse(MemberProfileService.countryUsesPostalCodes("Hong Kong"));
        assertFalse(MemberProfileService.countryUsesPostalCodes(" hk "));
        assertFalse(MemberProfileService.countryUsesPostalCodes("GHANA"));
        assertFalse(MemberProfileService.countryUsesPostalCodes("United Arab Emirates"));
        assertFalse(MemberProfileService.countryUsesPostalCodes("  united   arab  emirates "));
        assertTrue(MemberProfileService.countryUsesPostalCodes("Nigeria"));
        assertTrue(MemberProfileService.countryUsesPostalCodes("Atlantis"));
    }

    @Test
    void resumeEmptyState() {
        MemberProfileRepository profiles = mock(MemberProfileRepository.class);
        MemberVerificationStatusRepository statuses = mock(MemberVerificationStatusRepository.class);
        SecurityUtils security = mock(SecurityUtils.class);
        when(security.getLoggedInUser()).thenReturn(member());
        when(profiles.findByMemberId(42L)).thenReturn(Optional.empty());
        Map<String, Object> view = service(profiles, statuses, mock(MemberRepository.class),
                mock(MediaAssetRepository.class), mock(MemberMediaService.class),
                security, new CountJdbc()).resumeDraft();
        assertEquals("incomplete", view.get("completionState"));
        assertEquals("234800000001", view.get("phone"));
        assertTrue(((List<String>) view.get("missingFields")).contains("displayName"));
        assertTrue(((List<String>) view.get("missingFields")).contains("photoId"));
    }

    @Test
    void resumeEchoesStored() {
        MemberProfileRepository profiles = mock(MemberProfileRepository.class);
        SecurityUtils security = mock(SecurityUtils.class);
        when(security.getLoggedInUser()).thenReturn(member());
        MemberProfile profile = new MemberProfile();
        profile.setDisplayName("Ada Obi");
        profile.setStreet("1 Main");
        profile.setCity("Lagos");
        profile.setStateOrRegion("LA");
        profile.setCountry("Nigeria");
        profile.setPostalCode("100001");
        profile.setBaptismStatus(MemberProfile.BaptismStatus.BAPTIZED);
        profile.setBaptismDate(java.time.LocalDate.of(2020, 5, 1));
        profile.setBaptismPlace("Chapel");
        profile.setCommunicantStatus(MemberProfile.CommunicantStatus.COMMUNICANT);
        profile.setCommunicantDate(java.time.LocalDate.of(2021, 6, 1));
        profile.setCommunicantPlace("Chapel");
        profile.setPhotoAssetId(5L);
        when(profiles.findByMemberId(42L)).thenReturn(Optional.of(profile));
        Map<String, Object> view = service(profiles, mock(MemberVerificationStatusRepository.class),
                mock(MemberRepository.class), mock(MediaAssetRepository.class),
                mock(MemberMediaService.class), security, new CountJdbc()).resumeDraft();
        assertEquals("complete", view.get("completionState"));
        assertEquals(List.of(), view.get("missingFields"));
        assertEquals("Ada Obi", view.get("displayName"));
    }

    @Test
    void draftReplayReturnsStored() {
        MemberProfileRepository profiles = mock(MemberProfileRepository.class);
        MemberVerificationStatusRepository statuses = mock(MemberVerificationStatusRepository.class);
        SecurityUtils security = mock(SecurityUtils.class);
        when(security.getLoggedInUser()).thenReturn(member());
        editable(statuses);
        MemberProfile existing = new MemberProfile();
        existing.setIdempotencyKey("k-1");
        existing.setDisplayName("Ada Obi");
        when(profiles.findByMemberId(42L)).thenReturn(Optional.of(existing));
        Map<String, Object> view = service(profiles, statuses, mock(MemberRepository.class),
                mock(MediaAssetRepository.class), mock(MemberMediaService.class),
                security, new CountJdbc()).saveDraft(Map.<String, Object>of("idempotencyKey", "k-1"));
        assertEquals("Ada Obi", view.get("displayName"));
        verify(profiles, never()).saveAndFlush(any());
    }

    @Test
    void draftKeyTakenByAnother() {
        MemberProfileRepository profiles = mock(MemberProfileRepository.class);
        MemberVerificationStatusRepository statuses = mock(MemberVerificationStatusRepository.class);
        SecurityUtils security = mock(SecurityUtils.class);
        when(security.getLoggedInUser()).thenReturn(member());
        editable(statuses);
        when(profiles.findByMemberId(42L)).thenReturn(Optional.empty());
        MemberProfile holder = new MemberProfile();
        holder.setMemberId(43L);
        when(profiles.findByIdempotencyKey("k-1")).thenReturn(Optional.of(holder));
        ContactConflictException thrown = assertThrows(ContactConflictException.class,
                () -> service(profiles, statuses, mock(MemberRepository.class),
                        mock(MediaAssetRepository.class), mock(MemberMediaService.class),
                        security, new CountJdbc()).saveDraft(Map.<String, Object>of("idempotencyKey", "k-1")));
        assertEquals("IDEMPOTENCY_CONFLICT", thrown.getCode());
    }

    @Test
    void draftSuccess() {
        MemberProfileRepository profiles = mock(MemberProfileRepository.class);
        MemberVerificationStatusRepository statuses = mock(MemberVerificationStatusRepository.class);
        MemberRepository members = mock(MemberRepository.class);
        SecurityUtils security = mock(SecurityUtils.class);
        when(security.getLoggedInUser()).thenReturn(member());
        editable(statuses);
        when(profiles.findByMemberId(42L)).thenReturn(Optional.empty());
        when(profiles.saveAndFlush(any())).thenAnswer(inv -> inv.getArgument(0));
        when(members.saveAndFlush(any())).thenAnswer(inv -> inv.getArgument(0));
        Map<String, Object> view = service(profiles, statuses, members,
                mock(MediaAssetRepository.class), mock(MemberMediaService.class),
                security, new CountJdbc()).saveDraft(Map.<String, Object>of("displayName", "Ada Obi"));
        assertEquals("Ada Obi", view.get("displayName"));
        assertEquals("incomplete", view.get("completionState"));
    }

    @Test
    void lockedDeniesDraft() {
        MemberVerificationStatusRepository statuses = mock(MemberVerificationStatusRepository.class);
        SecurityUtils security = mock(SecurityUtils.class);
        when(security.getLoggedInUser()).thenReturn(member());
        MemberVerificationStatus pending = MemberVerificationStatus.builder()
                .memberId(42L).status(MemberVerificationStatus.PENDING_VERIFICATION).build();
        when(statuses.findById(42L)).thenReturn(Optional.of(pending));
        MemberProfileService svc = service(mock(MemberProfileRepository.class), statuses,
                mock(MemberRepository.class), mock(MediaAssetRepository.class),
                mock(MemberMediaService.class), security, new CountJdbc());
        MemberProfileService.ProfileLockedException thrown = assertThrows(
                MemberProfileService.ProfileLockedException.class,
                () -> svc.saveDraft(Map.<String, Object>of()));
        assertTrue(thrown.getMessage().contains("pending_verification"));
    }

    @Test
    void unauthenticatedFailsClosed() {
        SecurityUtils security = mock(SecurityUtils.class);
        when(security.getLoggedInUser()).thenThrow(new RuntimeException("gone"));
        MemberProfileService svc = service(mock(MemberProfileRepository.class),
                mock(MemberVerificationStatusRepository.class), mock(MemberRepository.class),
                mock(MediaAssetRepository.class), mock(MemberMediaService.class),
                security, new CountJdbc());
        assertThrows(MemberProfileService.UnauthenticatedException.class, svc::resumeDraft);
    }

    @Test
    void unknownStatusStaysEditable() {
        MemberVerificationStatusRepository statuses = mock(MemberVerificationStatusRepository.class);
        MemberProfileRepository profiles = mock(MemberProfileRepository.class);
        SecurityUtils security = mock(SecurityUtils.class);
        when(security.getLoggedInUser()).thenReturn(member());
        MemberVerificationStatus legacy = MemberVerificationStatus.builder()
                .memberId(42L).status("archived_legacy").build();
        when(statuses.findById(42L)).thenReturn(Optional.of(legacy));
        when(profiles.findByMemberId(42L)).thenReturn(Optional.empty());
        when(profiles.saveAndFlush(any())).thenAnswer(inv -> inv.getArgument(0));
        MemberRepository members = mock(MemberRepository.class);
        when(members.saveAndFlush(any())).thenAnswer(inv -> inv.getArgument(0));
        Map<String, Object> view = service(profiles, statuses, members,
                mock(MediaAssetRepository.class), mock(MemberMediaService.class),
                security, new CountJdbc()).saveDraft(Map.<String, Object>of("displayName", "Ada"));
        assertEquals("Ada", view.get("displayName"));
    }
}
