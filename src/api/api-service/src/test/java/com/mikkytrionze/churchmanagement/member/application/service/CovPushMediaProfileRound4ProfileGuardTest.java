package com.mikkytrionze.churchmanagement.member.application.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.mikkytrionze.churchmanagement.church.domain.model.Church;
import com.mikkytrionze.churchmanagement.member.application.service.MemberProfileService.ContactConflictException;
import com.mikkytrionze.churchmanagement.member.application.service.MemberProfileService.ProfileValidationException;
import com.mikkytrionze.churchmanagement.member.domain.enums.Gender;
import com.mikkytrionze.churchmanagement.member.domain.model.MediaAsset;
import com.mikkytrionze.churchmanagement.member.domain.model.Member;
import com.mikkytrionze.churchmanagement.member.domain.repository.MediaAssetRepository;
import com.mikkytrionze.churchmanagement.member.domain.repository.MemberProfileRepository;
import com.mikkytrionze.churchmanagement.member.domain.repository.MemberRepository;
import com.mikkytrionze.churchmanagement.member.domain.repository.MemberVerificationStatusRepository;
import com.mikkytrionze.churchmanagement.shared.security.SecurityUtils;
import com.mikkytrionze.churchmanagement.shared.util.PhoneNumberNormalizer;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Behavioral coverage for draft guards: field validation, global uniqueness,
 * photo ownership and flush conflict attribution.
 */
class CovPushMediaProfileRound4ProfileGuardTest {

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
    void draftValidation() {
        MemberProfileRepository profiles = mock(MemberProfileRepository.class);
        MemberVerificationStatusRepository statuses = mock(MemberVerificationStatusRepository.class);
        SecurityUtils security = mock(SecurityUtils.class);
        when(security.getLoggedInUser()).thenReturn(member());
        editable(statuses);
        when(profiles.findByMemberId(42L)).thenReturn(Optional.empty());
        MemberProfileService svc = service(profiles, statuses, mock(MemberRepository.class),
                mock(MediaAssetRepository.class), mock(MemberMediaService.class),
                security, new CountJdbc());
        ProfileValidationException longName = assertThrows(ProfileValidationException.class,
                () -> svc.saveDraft(Map.<String, Object>of("displayName", "x".repeat(300))));
        assertTrue(longName.getFields().containsKey("displayName"));
        ProfileValidationException badPhone = assertThrows(ProfileValidationException.class,
                () -> svc.saveDraft(Map.<String, Object>of("phone", "12-AB")));
        assertTrue(badPhone.getFields().containsKey("phone"));
        ProfileValidationException badEmail = assertThrows(ProfileValidationException.class,
                () -> svc.saveDraft(Map.<String, Object>of("email", "not-an-email")));
        assertTrue(badEmail.getFields().containsKey("email"));
    }

    @Test
    void draftDateAndStatusValidation() {
        MemberProfileRepository profiles = mock(MemberProfileRepository.class);
        MemberVerificationStatusRepository statuses = mock(MemberVerificationStatusRepository.class);
        SecurityUtils security = mock(SecurityUtils.class);
        when(security.getLoggedInUser()).thenReturn(member());
        editable(statuses);
        when(profiles.findByMemberId(42L)).thenReturn(Optional.empty());
        MemberProfileService svc = service(profiles, statuses, mock(MemberRepository.class),
                mock(MediaAssetRepository.class), mock(MemberMediaService.class),
                security, new CountJdbc());
        String tomorrow = java.time.LocalDate.now().plusDays(1).toString();
        ProfileValidationException future = assertThrows(ProfileValidationException.class,
                () -> svc.saveDraft(Map.<String, Object>of("baptismDate", tomorrow)));
        assertTrue(future.getFields().containsKey("baptismDate"));
        ProfileValidationException badStatus = assertThrows(ProfileValidationException.class,
                () -> svc.saveDraft(Map.<String, Object>of("baptismStatus", "maybe")));
        assertTrue(badStatus.getFields().containsKey("baptismStatus"));
    }

    @Test
    void draftUniqueness() {
        CountJdbc jdbc = new CountJdbc();
        jdbc.telCount = 1;
        MemberProfileRepository profiles = mock(MemberProfileRepository.class);
        MemberVerificationStatusRepository statuses = mock(MemberVerificationStatusRepository.class);
        SecurityUtils security = mock(SecurityUtils.class);
        when(security.getLoggedInUser()).thenReturn(member());
        editable(statuses);
        when(profiles.findByMemberId(42L)).thenReturn(Optional.empty());
        MemberRepository members = mock(MemberRepository.class);
        ContactConflictException phone = assertThrows(ContactConflictException.class,
                () -> service(profiles, statuses, members, mock(MediaAssetRepository.class),
                        mock(MemberMediaService.class), security, jdbc)
                        .saveDraft(Map.<String, Object>of("phone", "+234800000001")));
        assertEquals("PHONE_CONFLICT", phone.getCode());
        assertEquals("phone", phone.getConflictingField());
        verify(members, never()).saveAndFlush(any());
    }

    @Test
    void emailConflictPrecheck() {
        CountJdbc jdbc = new CountJdbc();
        jdbc.emailCount = 1;
        MemberProfileRepository profiles = mock(MemberProfileRepository.class);
        MemberVerificationStatusRepository statuses = mock(MemberVerificationStatusRepository.class);
        SecurityUtils security = mock(SecurityUtils.class);
        when(security.getLoggedInUser()).thenReturn(member());
        editable(statuses);
        when(profiles.findByMemberId(42L)).thenReturn(Optional.empty());
        ContactConflictException thrown = assertThrows(ContactConflictException.class,
                () -> service(profiles, statuses, mock(MemberRepository.class),
                        mock(MediaAssetRepository.class), mock(MemberMediaService.class),
                        security, jdbc).saveDraft(Map.<String, Object>of("email", "B@x.test")));
        assertEquals("EMAIL_CONFLICT", thrown.getCode());
    }

    @Test
    void draftPhotoGuards() {
        MemberProfileRepository profiles = mock(MemberProfileRepository.class);
        MemberVerificationStatusRepository statuses = mock(MemberVerificationStatusRepository.class);
        MediaAssetRepository assets = mock(MediaAssetRepository.class);
        SecurityUtils security = mock(SecurityUtils.class);
        when(security.getLoggedInUser()).thenReturn(member());
        editable(statuses);
        when(profiles.findByMemberId(42L)).thenReturn(Optional.empty());
        when(assets.findById(999L)).thenReturn(Optional.empty());
        MemberProfileService svc = service(profiles, statuses, mock(MemberRepository.class),
                assets, mock(MemberMediaService.class), security, new CountJdbc());
        ProfileValidationException nonNumeric = assertThrows(ProfileValidationException.class,
                () -> svc.saveDraft(Map.<String, Object>of("photoId", "nope")));
        assertTrue(nonNumeric.getFields().containsKey("photoId"));
        ProfileValidationException missing = assertThrows(ProfileValidationException.class,
                () -> svc.saveDraft(Map.<String, Object>of("photoId", 999L)));
        assertTrue(missing.getFields().containsKey("photoId"));
    }

    @Test
    void foreignPhotoMapsToValidation() {
        MemberProfileRepository profiles = mock(MemberProfileRepository.class);
        MemberVerificationStatusRepository statuses = mock(MemberVerificationStatusRepository.class);
        MediaAssetRepository assets = mock(MediaAssetRepository.class);
        MemberMediaService media = mock(MemberMediaService.class);
        SecurityUtils security = mock(SecurityUtils.class);
        when(security.getLoggedInUser()).thenReturn(member());
        editable(statuses);
        when(profiles.findByMemberId(42L)).thenReturn(Optional.empty());
        MediaAsset asset = MediaAsset.builder().ownerMember(member()).church(church(7L))
                .fileType(MediaAsset.FileType.JPEG).fileSizeBytes(64 * 1024)
                .storageReference("ref").consentFlag(true).build();
        when(assets.findById(5L)).thenReturn(Optional.of(asset));
        doThrow(new MemberMediaService.PhotoUploadException(403, "CROSS_CHURCH_DENIED",
                "denied", Map.<String, String>of(), "profile.photo.cross_church_denied"))
                .when(media).requireOwnershipForRead(any(), any(), any());
        MemberProfileService svc = service(profiles, statuses, mock(MemberRepository.class),
                assets, media, security, new CountJdbc());
        ProfileValidationException thrown = assertThrows(ProfileValidationException.class,
                () -> svc.saveDraft(Map.<String, Object>of("photoId", 5L)));
        assertTrue(thrown.getFields().containsKey("photoId"));
    }

    @Test
    void draftFlushConflicts() {
        MemberProfileRepository profiles = mock(MemberProfileRepository.class);
        MemberVerificationStatusRepository statuses = mock(MemberVerificationStatusRepository.class);
        SecurityUtils security = mock(SecurityUtils.class);
        when(security.getLoggedInUser()).thenReturn(member());
        editable(statuses);
        when(profiles.findByMemberId(42L)).thenReturn(Optional.empty());
        MemberProfileService svc = service(profiles, statuses, mock(MemberRepository.class),
                mock(MediaAssetRepository.class), mock(MemberMediaService.class),
                security, new CountJdbc());
        when(profiles.saveAndFlush(any())).thenThrow(new DataIntegrityViolationException(
                "flush", new RuntimeException("uq_members_canonical_tel dup")));
        ContactConflictException phone = assertThrows(ContactConflictException.class,
                () -> svc.saveDraft(Map.<String, Object>of("displayName", "Ada")));
        assertEquals("PHONE_CONFLICT", phone.getCode());
    }
}
