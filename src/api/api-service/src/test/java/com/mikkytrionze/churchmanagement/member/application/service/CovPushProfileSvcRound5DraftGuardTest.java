package com.mikkytrionze.churchmanagement.member.application.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.mikkytrionze.churchmanagement.church.domain.model.Church;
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
import java.time.LocalDate;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Behavioral coverage for draft guards: explicit-null retention, lock and
 * status matrix, and fail-closed identity checks.
 */
class CovPushProfileSvcRound5DraftGuardTest {

    static final class CountJdbc extends JdbcTemplate {
        @Override
        @SuppressWarnings("unchecked")
        public <T> T queryForObject(String sql, Class<T> type, Object... args) {
            return (T) Integer.valueOf(0);
        }
    }

    private static Church church(Long id) {
        Church church = Church.builder().name("C").address("A").status("ACTIVE").build();
        if (id != null) {
            church.setId(id);
        }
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
            SecurityUtils security) {
        return new MemberProfileService(profiles, statuses, members,
                mock(MediaAssetRepository.class), mock(MemberMediaService.class), security,
                new PhoneNumberNormalizer(), new CountJdbc());
    }

    private static void editable(MemberVerificationStatusRepository statuses) {
        when(statuses.findById(42L)).thenReturn(Optional.empty());
    }

    private static MemberProfile storedProfile() {
        MemberProfile profile = new MemberProfile();
        profile.setMemberId(42L);
        profile.setChurchId(7L);
        profile.setIdempotencyKey("k-1");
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
        profile.setCommunicantPlace("Chapel");
        profile.setPhotoAssetId(5L);
        profile.setCompletionFlag(true);
        return profile;
    }

    @Test
    void explicitNullsKeepStoredValues() {
        MemberProfileRepository profiles = mock(MemberProfileRepository.class);
        MemberVerificationStatusRepository statuses = mock(MemberVerificationStatusRepository.class);
        SecurityUtils security = mock(SecurityUtils.class);
        Member self = member();
        when(security.getLoggedInUser()).thenReturn(self);
        editable(statuses);
        MemberProfile existing = storedProfile();
        when(profiles.findByMemberId(42L)).thenReturn(Optional.of(existing));
        when(profiles.saveAndFlush(any())).thenAnswer(inv -> inv.getArgument(0));
        MemberRepository members = mock(MemberRepository.class);
        when(members.saveAndFlush(any())).thenAnswer(inv -> inv.getArgument(0));
        Map<String, Object> body = new HashMap<>();
        body.put("postalCode", null);
        body.put("baptismStatus", null);
        body.put("baptismDate", null);
        body.put("baptismPlace", null);
        body.put("communicantStatus", null);
        body.put("communicantDate", null);
        body.put("communicantPlace", null);
        body.put("phone", null);
        body.put("email", null);
        Map<String, Object> view = service(profiles, statuses, members, security)
                .saveDraft(body);
        assertEquals("100001", existing.getPostalCode());
        assertEquals(MemberProfile.BaptismStatus.BAPTIZED, existing.getBaptismStatus());
        assertEquals(LocalDate.of(2020, 5, 1), existing.getBaptismDate());
        assertEquals("Chapel", existing.getBaptismPlace());
        assertEquals(MemberProfile.CommunicantStatus.COMMUNICANT, existing.getCommunicantStatus());
        assertEquals("234800000001", self.getTel());
        assertEquals("a@x.test", self.getEmailAddress());
        assertEquals("100001", view.get("postalCode"));
    }

    @Test
    void verifiedStatusLocksDraft() {
        MemberVerificationStatusRepository statuses = mock(MemberVerificationStatusRepository.class);
        SecurityUtils security = mock(SecurityUtils.class);
        when(security.getLoggedInUser()).thenReturn(member());
        MemberVerificationStatus verified = MemberVerificationStatus.builder()
                .memberId(42L).status(MemberVerificationStatus.VERIFIED).build();
        when(statuses.findById(42L)).thenReturn(Optional.of(verified));
        MemberProfileService.ProfileLockedException thrown = assertThrows(
                MemberProfileService.ProfileLockedException.class, () -> service(
                        mock(MemberProfileRepository.class), statuses,
                        mock(MemberRepository.class), security)
                        .saveDraft(Map.of("displayName", "Ada")));
        assertTrue(thrown.getMessage().contains("verified"));
    }

    @Test
    void onboardingAndRejectedStayEditable() {
        for (String status : new String[] {MemberVerificationStatus.ONBOARDING_INCOMPLETE,
                MemberVerificationStatus.REJECTED}) {
            MemberProfileRepository profiles = mock(MemberProfileRepository.class);
            MemberVerificationStatusRepository statuses = mock(MemberVerificationStatusRepository.class);
            SecurityUtils security = mock(SecurityUtils.class);
            when(security.getLoggedInUser()).thenReturn(member());
            MemberVerificationStatus row = MemberVerificationStatus.builder()
                    .memberId(42L).status(status).build();
            when(statuses.findById(42L)).thenReturn(Optional.of(row));
            when(profiles.findByMemberId(42L)).thenReturn(Optional.empty());
            when(profiles.saveAndFlush(any())).thenAnswer(inv -> inv.getArgument(0));
            MemberRepository members = mock(MemberRepository.class);
            when(members.saveAndFlush(any())).thenAnswer(inv -> inv.getArgument(0));
            Map<String, Object> view = service(profiles, statuses, members, security)
                    .saveDraft(Map.of("displayName", "Ada"));
            assertEquals("Ada", view.get("displayName"));
        }
    }

    @Test
    void identityGuardsFailClosed() {
        SecurityUtils nullMember = mock(SecurityUtils.class);
        when(nullMember.getLoggedInUser()).thenReturn(null);
        assertThrows(MemberProfileService.UnauthenticatedException.class, () -> service(
                mock(MemberProfileRepository.class), mock(MemberVerificationStatusRepository.class),
                mock(MemberRepository.class), nullMember).saveDraft(Map.of()));
        Member noChurch = member();
        noChurch.setChurch(null);
        SecurityUtils noChurchSec = mock(SecurityUtils.class);
        when(noChurchSec.getLoggedInUser()).thenReturn(noChurch);
        assertThrows(MemberProfileService.UnauthenticatedException.class, () -> service(
                mock(MemberProfileRepository.class), mock(MemberVerificationStatusRepository.class),
                mock(MemberRepository.class), noChurchSec).saveDraft(Map.of()));
        Member noChurchId = member();
        noChurchId.setChurch(church(null));
        SecurityUtils noChurchIdSec = mock(SecurityUtils.class);
        when(noChurchIdSec.getLoggedInUser()).thenReturn(noChurchId);
        assertThrows(MemberProfileService.UnauthenticatedException.class, () -> service(
                mock(MemberProfileRepository.class), mock(MemberVerificationStatusRepository.class),
                mock(MemberRepository.class), noChurchIdSec).saveDraft(Map.of()));
    }
}
