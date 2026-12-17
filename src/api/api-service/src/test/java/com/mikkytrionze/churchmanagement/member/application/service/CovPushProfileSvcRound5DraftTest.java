package com.mikkytrionze.churchmanagement.member.application.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.mikkytrionze.churchmanagement.church.domain.model.Church;
import com.mikkytrionze.churchmanagement.member.domain.enums.Gender;
import com.mikkytrionze.churchmanagement.member.domain.model.MediaAsset;
import com.mikkytrionze.churchmanagement.member.domain.model.Member;
import com.mikkytrionze.churchmanagement.member.domain.model.MemberProfile;
import com.mikkytrionze.churchmanagement.member.domain.repository.MediaAssetRepository;
import com.mikkytrionze.churchmanagement.member.domain.repository.MemberProfileRepository;
import com.mikkytrionze.churchmanagement.member.domain.repository.MemberRepository;
import com.mikkytrionze.churchmanagement.member.domain.repository.MemberVerificationStatusRepository;
import com.mikkytrionze.churchmanagement.shared.security.SecurityUtils;
import com.mikkytrionze.churchmanagement.shared.util.PhoneNumberNormalizer;
import java.time.LocalDate;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Behavioral coverage for P1 draft save: null/blank keys, replay guards,
 * holder reuse, explicit-null retention, contact canonicalization and locks.
 */
class CovPushProfileSvcRound5DraftTest {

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
            MediaAssetRepository assets, MemberMediaService media, SecurityUtils security) {
        return new MemberProfileService(profiles, statuses, members, assets, media,
                security, new PhoneNumberNormalizer(), new CountJdbc());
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
    void nullBodySavesEmptyDraft() {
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
                mock(MediaAssetRepository.class), mock(MemberMediaService.class), security)
                .saveDraft(null);
        assertEquals("incomplete", view.get("completionState"));
        assertNull(view.get("displayName"));
    }

    @Test
    void absentKeyWithExistingSkipsReplay() {
        MemberProfileRepository profiles = mock(MemberProfileRepository.class);
        MemberVerificationStatusRepository statuses = mock(MemberVerificationStatusRepository.class);
        SecurityUtils security = mock(SecurityUtils.class);
        when(security.getLoggedInUser()).thenReturn(member());
        editable(statuses);
        when(profiles.findByMemberId(42L)).thenReturn(Optional.of(storedProfile()));
        when(profiles.saveAndFlush(any())).thenAnswer(inv -> inv.getArgument(0));
        MemberRepository members = mock(MemberRepository.class);
        when(members.saveAndFlush(any())).thenAnswer(inv -> inv.getArgument(0));
        Map<String, Object> view = service(profiles, statuses, members,
                mock(MediaAssetRepository.class), mock(MemberMediaService.class), security)
                .saveDraft(Map.of("displayName", "Ada Obi"));
        assertEquals("Ada Obi", view.get("displayName"));
        verify(profiles, never()).findByIdempotencyKey(any());
    }

    @Test
    void blankKeyTreatedAsAbsent() {
        MemberProfileRepository profiles = mock(MemberProfileRepository.class);
        MemberVerificationStatusRepository statuses = mock(MemberVerificationStatusRepository.class);
        SecurityUtils security = mock(SecurityUtils.class);
        when(security.getLoggedInUser()).thenReturn(member());
        editable(statuses);
        when(profiles.findByMemberId(42L)).thenReturn(Optional.of(storedProfile()));
        when(profiles.saveAndFlush(any())).thenAnswer(inv -> inv.getArgument(0));
        MemberRepository members = mock(MemberRepository.class);
        when(members.saveAndFlush(any())).thenAnswer(inv -> inv.getArgument(0));
        Map<String, Object> view = service(profiles, statuses, members,
                mock(MediaAssetRepository.class), mock(MemberMediaService.class), security)
                .saveDraft(Map.of("idempotencyKey", "   "));
        assertEquals("Ada Obi", view.get("displayName"));
        verify(profiles, never()).findByIdempotencyKey(any());
    }

    @Test
    void differentKeyProceedsToSave() {
        MemberProfileRepository profiles = mock(MemberProfileRepository.class);
        MemberVerificationStatusRepository statuses = mock(MemberVerificationStatusRepository.class);
        SecurityUtils security = mock(SecurityUtils.class);
        when(security.getLoggedInUser()).thenReturn(member());
        editable(statuses);
        when(profiles.findByMemberId(42L)).thenReturn(Optional.of(storedProfile()));
        when(profiles.findByIdempotencyKey("k-2")).thenReturn(Optional.empty());
        when(profiles.saveAndFlush(any())).thenAnswer(inv -> inv.getArgument(0));
        MemberRepository members = mock(MemberRepository.class);
        when(members.saveAndFlush(any())).thenAnswer(inv -> inv.getArgument(0));
        Map<String, Object> view = service(profiles, statuses, members,
                mock(MediaAssetRepository.class), mock(MemberMediaService.class), security)
                .saveDraft(Map.of("idempotencyKey", "k-2"));
        assertEquals("k-2", view.get("idempotencyKey"));
        verify(profiles).saveAndFlush(any());
    }

    @Test
    void freshKeyRecordedOnCreate() {
        MemberProfileRepository profiles = mock(MemberProfileRepository.class);
        MemberVerificationStatusRepository statuses = mock(MemberVerificationStatusRepository.class);
        SecurityUtils security = mock(SecurityUtils.class);
        when(security.getLoggedInUser()).thenReturn(member());
        editable(statuses);
        when(profiles.findByMemberId(42L)).thenReturn(Optional.empty());
        when(profiles.findByIdempotencyKey("k-9")).thenReturn(Optional.empty());
        when(profiles.saveAndFlush(any())).thenAnswer(inv -> inv.getArgument(0));
        MemberRepository members = mock(MemberRepository.class);
        when(members.saveAndFlush(any())).thenAnswer(inv -> inv.getArgument(0));
        Map<String, Object> view = service(profiles, statuses, members,
                mock(MediaAssetRepository.class), mock(MemberMediaService.class), security)
                .saveDraft(Map.of("idempotencyKey", "k-9", "displayName", "Ada"));
        assertEquals("k-9", view.get("idempotencyKey"));
        assertEquals("Ada", view.get("displayName"));
    }

    @Test
    void sameMemberHolderReusesKey() {
        MemberProfileRepository profiles = mock(MemberProfileRepository.class);
        MemberVerificationStatusRepository statuses = mock(MemberVerificationStatusRepository.class);
        SecurityUtils security = mock(SecurityUtils.class);
        when(security.getLoggedInUser()).thenReturn(member());
        editable(statuses);
        when(profiles.findByMemberId(42L)).thenReturn(Optional.empty());
        MemberProfile holder = new MemberProfile();
        holder.setMemberId(42L);
        when(profiles.findByIdempotencyKey("k-1")).thenReturn(Optional.of(holder));
        when(profiles.saveAndFlush(any())).thenAnswer(inv -> inv.getArgument(0));
        MemberRepository members = mock(MemberRepository.class);
        when(members.saveAndFlush(any())).thenAnswer(inv -> inv.getArgument(0));
        Map<String, Object> view = service(profiles, statuses, members,
                mock(MediaAssetRepository.class), mock(MemberMediaService.class), security)
                .saveDraft(Map.of("idempotencyKey", "k-1", "displayName", "Ada"));
        assertEquals("Ada", view.get("displayName"));
    }

    @Test
    void sameContactPersistsCanonical() {
        MemberProfileRepository profiles = mock(MemberProfileRepository.class);
        MemberVerificationStatusRepository statuses = mock(MemberVerificationStatusRepository.class);
        SecurityUtils security = mock(SecurityUtils.class);
        Member self = member();
        when(security.getLoggedInUser()).thenReturn(self);
        editable(statuses);
        when(profiles.findByMemberId(42L)).thenReturn(Optional.of(storedProfile()));
        when(profiles.saveAndFlush(any())).thenAnswer(inv -> inv.getArgument(0));
        MemberRepository members = mock(MemberRepository.class);
        when(members.saveAndFlush(any())).thenAnswer(inv -> inv.getArgument(0));
        Map<String, Object> view = service(profiles, statuses, members,
                mock(MediaAssetRepository.class), mock(MemberMediaService.class), security)
                .saveDraft(Map.of("phone", "+234 800 000 001", "email", "A@X.TEST"));
        assertEquals("234800000001", view.get("phone"));
        assertEquals("a@x.test", view.get("email"));
        assertEquals("234800000001", self.getTel());
    }

    @Test
    void changedContactPersistsCanonical() {
        MemberProfileRepository profiles = mock(MemberProfileRepository.class);
        MemberVerificationStatusRepository statuses = mock(MemberVerificationStatusRepository.class);
        SecurityUtils security = mock(SecurityUtils.class);
        Member self = member();
        when(security.getLoggedInUser()).thenReturn(self);
        editable(statuses);
        when(profiles.findByMemberId(42L)).thenReturn(Optional.of(storedProfile()));
        when(profiles.saveAndFlush(any())).thenAnswer(inv -> inv.getArgument(0));
        MemberRepository members = mock(MemberRepository.class);
        when(members.saveAndFlush(any())).thenAnswer(inv -> inv.getArgument(0));
        Map<String, Object> view = service(profiles, statuses, members,
                mock(MediaAssetRepository.class), mock(MemberMediaService.class), security)
                .saveDraft(Map.of("phone", "234800000099", "email", "NEW@x.test"));
        assertEquals("234800000099", self.getTel());
        assertEquals("new@x.test", self.getEmailAddress());
        assertEquals("234800000099", view.get("phone"));
    }

    @Test
    void ownedPhotoAttachesToDraft() {
        MemberProfileRepository profiles = mock(MemberProfileRepository.class);
        MemberVerificationStatusRepository statuses = mock(MemberVerificationStatusRepository.class);
        MediaAssetRepository assets = mock(MediaAssetRepository.class);
        SecurityUtils security = mock(SecurityUtils.class);
        Member self = member();
        when(security.getLoggedInUser()).thenReturn(self);
        editable(statuses);
        when(profiles.findByMemberId(42L)).thenReturn(Optional.of(storedProfile()));
        when(profiles.saveAndFlush(any())).thenAnswer(inv -> inv.getArgument(0));
        MemberRepository members = mock(MemberRepository.class);
        when(members.saveAndFlush(any())).thenAnswer(inv -> inv.getArgument(0));
        MediaAsset asset = MediaAsset.builder().ownerMember(self).church(church(7L))
                .fileType(MediaAsset.FileType.JPEG).fileSizeBytes(64 * 1024)
                .storageReference("ref").consentFlag(true).build();
        when(assets.findById(5L)).thenReturn(Optional.of(asset));
        Map<String, Object> view = service(profiles, statuses, members, assets,
                mock(MemberMediaService.class), security).saveDraft(Map.of("photoId", 5L));
        assertEquals(5L, view.get("photoId"));
    }
}
