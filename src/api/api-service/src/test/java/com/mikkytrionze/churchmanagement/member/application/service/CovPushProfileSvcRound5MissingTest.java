package com.mikkytrionze.churchmanagement.member.application.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.mikkytrionze.churchmanagement.church.domain.model.Church;
import com.mikkytrionze.churchmanagement.member.domain.enums.Gender;
import com.mikkytrionze.churchmanagement.member.domain.model.Member;
import com.mikkytrionze.churchmanagement.member.domain.model.MemberProfile;
import com.mikkytrionze.churchmanagement.member.domain.repository.MediaAssetRepository;
import com.mikkytrionze.churchmanagement.member.domain.repository.MemberProfileRepository;
import com.mikkytrionze.churchmanagement.member.domain.repository.MemberRepository;
import com.mikkytrionze.churchmanagement.member.domain.repository.MemberVerificationStatusRepository;
import com.mikkytrionze.churchmanagement.shared.security.SecurityUtils;
import com.mikkytrionze.churchmanagement.shared.util.PhoneNumberNormalizer;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Behavioral coverage for the draft completion matrix: blank versus null
 * scalars, the postal-code rule, conditional sacrament details and rendering.
 */
class CovPushProfileSvcRound5MissingTest {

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

    private static MemberProfile completeProfile() {
        MemberProfile profile = new MemberProfile();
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
        return profile;
    }

    private static Map<String, Object> resume(Member self, MemberProfile profile) {
        MemberProfileRepository profiles = mock(MemberProfileRepository.class);
        SecurityUtils security = mock(SecurityUtils.class);
        when(security.getLoggedInUser()).thenReturn(self);
        when(profiles.findByMemberId(42L)).thenReturn(Optional.ofNullable(profile));
        return new MemberProfileService(profiles,
                mock(MemberVerificationStatusRepository.class), mock(MemberRepository.class),
                mock(MediaAssetRepository.class), mock(MemberMediaService.class), security,
                new PhoneNumberNormalizer(), mock(JdbcTemplate.class)).resumeDraft();
    }

    @Test
    @SuppressWarnings("unchecked")
    void blankScalarsListEveryField() {
        Member self = member();
        self.setTel("  ");
        self.setEmailAddress("  ");
        MemberProfile profile = completeProfile();
        profile.setDisplayName("  ");
        profile.setStreet("  ");
        profile.setCity("  ");
        profile.setStateOrRegion("  ");
        profile.setCountry("  ");
        List<String> missing = (List<String>) resume(self, profile).get("missingFields");
        assertTrue(missing.contains("displayName"));
        assertTrue(missing.contains("phone"));
        assertTrue(missing.contains("email"));
        assertTrue(missing.contains("street"));
        assertTrue(missing.contains("city"));
        assertTrue(missing.contains("state"));
        assertTrue(missing.contains("country"));
    }

    @Test
    @SuppressWarnings("unchecked")
    void nullContactAndAddressListFields() {
        Member self = member();
        self.setTel(null);
        self.setEmailAddress(null);
        MemberProfile profile = completeProfile();
        profile.setStreet(null);
        profile.setCity(null);
        profile.setStateOrRegion(null);
        profile.setCountry(null);
        List<String> missing = (List<String>) resume(self, profile).get("missingFields");
        assertTrue(missing.contains("phone"));
        assertTrue(missing.contains("email"));
        assertTrue(missing.contains("street"));
        assertTrue(missing.contains("city"));
        assertTrue(missing.contains("state"));
        assertTrue(missing.contains("country"));
    }

    @Test
    @SuppressWarnings("unchecked")
    void postalRuleContrastsUgandaAndBlank() {
        MemberProfile uganda = completeProfile();
        uganda.setCountry("Uganda");
        uganda.setPostalCode(null);
        List<String> ugandaMissing =
                (List<String>) resume(member(), uganda).get("missingFields");
        assertFalse(ugandaMissing.contains("postalCode"));
        MemberProfile blankPostal = completeProfile();
        blankPostal.setPostalCode("   ");
        List<String> blankMissing =
                (List<String>) resume(member(), blankPostal).get("missingFields");
        assertTrue(blankMissing.contains("postalCode"));
    }

    @Test
    @SuppressWarnings("unchecked")
    void baptizedMissingDateAndBlankPlace() {
        MemberProfile profile = completeProfile();
        profile.setBaptismDate(null);
        profile.setBaptismPlace("  ");
        List<String> missing = (List<String>) resume(member(), profile).get("missingFields");
        assertTrue(missing.contains("baptismDate"));
        assertTrue(missing.contains("baptismPlace"));
        assertFalse(missing.contains("baptismStatus"));
    }

    @Test
    void notBaptizedOmitsDetailsAndRenders() {
        MemberProfile profile = completeProfile();
        profile.setBaptismStatus(MemberProfile.BaptismStatus.NOT_BAPTIZED);
        profile.setBaptismDate(null);
        profile.setBaptismPlace(null);
        Map<String, Object> view = resume(member(), profile);
        assertEquals("not_baptized", view.get("baptismStatus"));
        assertFalse(((List<String>) view.get("missingFields")).contains("baptismDate"));
        assertFalse(((List<String>) view.get("missingFields")).contains("baptismPlace"));
    }

    @Test
    @SuppressWarnings("unchecked")
    void communicantMissingDateAndBlankPlace() {
        MemberProfile profile = completeProfile();
        profile.setCommunicantDate(null);
        profile.setCommunicantPlace(" ");
        List<String> missing = (List<String>) resume(member(), profile).get("missingFields");
        assertTrue(missing.contains("communicantDate"));
        assertTrue(missing.contains("communicantPlace"));
        assertFalse(missing.contains("communicantStatus"));
    }

    @Test
    void notCommunicantOmitsDetailsAndRenders() {
        MemberProfile profile = completeProfile();
        profile.setCommunicantStatus(MemberProfile.CommunicantStatus.NOT_COMMUNICANT);
        profile.setCommunicantDate(null);
        profile.setCommunicantPlace(null);
        Map<String, Object> view = resume(member(), profile);
        assertEquals("not_communicant", view.get("communicantStatus"));
        assertFalse(((List<String>) view.get("missingFields")).contains("communicantDate"));
        assertFalse(((List<String>) view.get("missingFields")).contains("communicantPlace"));
    }
}
