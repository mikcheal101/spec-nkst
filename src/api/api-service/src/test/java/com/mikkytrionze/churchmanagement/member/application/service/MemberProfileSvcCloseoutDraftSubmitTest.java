package com.mikkytrionze.churchmanagement.member.application.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.mikkytrionze.churchmanagement.church.domain.model.Church;
import com.mikkytrionze.churchmanagement.member.application.service.MemberProfileService.ProfileValidationException;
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
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.PreparedStatementCreator;
import org.springframework.jdbc.support.KeyHolder;

/**
 * Closeout coverage for draft replay guards, the explicit-null photo edge,
 * non-scalar photo ids and changed-contact submits.
 */
class MemberProfileSvcCloseoutDraftSubmitTest {

    static final class SubmitJdbc extends JdbcTemplate {
        @Override
        public int update(String sql, Object... args) {
            return 1;
        }

        @Override
        public int update(PreparedStatementCreator creator, KeyHolder keys) {
            keys.getKeyList().add(Map.<String, Object>of("GENERATED_KEY", 77L));
            return 1;
        }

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
            MemberVerificationStatusRepository statuses, MemberRepository members,
            MediaAssetRepository assets, MemberMediaService media, SecurityUtils security,
            JdbcTemplate jdbc) {
        return new MemberProfileService(profiles, statuses, members, assets, media,
                security, new PhoneNumberNormalizer(), jdbc);
    }

    private static Map<String, Object> fullBody(String key) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("idempotencyKey", key);
        body.put("displayName", "Ada Obi");
        body.put("phone", "+234800000001");
        body.put("email", "Ada@X.test");
        body.put("street", "1 Main");
        body.put("city", "Lagos");
        body.put("state", "LA");
        body.put("country", "Nigeria");
        body.put("postalCode", "100001");
        body.put("baptismStatus", "baptized");
        body.put("baptismDate", "2020-05-01");
        body.put("baptismPlace", "Chapel");
        body.put("communicantStatus", "communicant");
        body.put("communicantDate", "2021-06-01");
        body.put("communicantPlace", "Chapel");
        body.put("photoId", 5L);
        return body;
    }

    private static MemberProfile storedProfile(String key) {
        MemberProfile profile = new MemberProfile();
        profile.setMemberId(42L);
        profile.setChurchId(7L);
        profile.setIdempotencyKey(key);
        profile.setDisplayName("Ada Obi");
        return profile;
    }

    @Test
    void mismatchedDraftKeyFallsThroughToSave() {
        MemberProfileRepository profiles = mock(MemberProfileRepository.class);
        MemberVerificationStatusRepository statuses = mock(MemberVerificationStatusRepository.class);
        MemberRepository members = mock(MemberRepository.class);
        SecurityUtils security = mock(SecurityUtils.class);
        when(security.getLoggedInUser()).thenReturn(member());
        when(statuses.findById(42L)).thenReturn(Optional.empty());
        when(profiles.findByMemberId(42L)).thenReturn(Optional.of(storedProfile("k-1")));
        when(profiles.saveAndFlush(any())).thenAnswer(inv -> inv.getArgument(0));
        when(members.saveAndFlush(any())).thenAnswer(inv -> inv.getArgument(0));
        Map<String, Object> view = service(profiles, statuses, members,
                mock(MediaAssetRepository.class), mock(MemberMediaService.class),
                security, new SubmitJdbc()).saveDraft(Map.of("idempotencyKey", "k-2"));
        assertEquals("k-2", view.get("idempotencyKey"));
    }

    @Test
    void explicitNullPhotoIdSkipsOwnership() {
        MemberProfileRepository profiles = mock(MemberProfileRepository.class);
        MemberVerificationStatusRepository statuses = mock(MemberVerificationStatusRepository.class);
        MemberRepository members = mock(MemberRepository.class);
        MediaAssetRepository assets = mock(MediaAssetRepository.class);
        SecurityUtils security = mock(SecurityUtils.class);
        when(security.getLoggedInUser()).thenReturn(member());
        when(statuses.findById(42L)).thenReturn(Optional.empty());
        when(profiles.findByMemberId(42L)).thenReturn(Optional.empty());
        when(profiles.saveAndFlush(any())).thenAnswer(inv -> inv.getArgument(0));
        when(members.saveAndFlush(any())).thenAnswer(inv -> inv.getArgument(0));
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("photoId", null);
        service(profiles, statuses, members, assets, mock(MemberMediaService.class),
                security, new SubmitJdbc()).saveDraft(body);
        verify(assets, never()).findById(any());
    }

    @Test
    void submitBlankStringPhotoIdRejected() {
        MemberProfileRepository profiles = mock(MemberProfileRepository.class);
        MemberVerificationStatusRepository statuses = mock(MemberVerificationStatusRepository.class);
        SecurityUtils security = mock(SecurityUtils.class);
        when(security.getLoggedInUser()).thenReturn(member());
        when(statuses.findById(42L)).thenReturn(Optional.empty());
        Map<String, Object> body = fullBody("k-1");
        body.put("photoId", "  ");
        ProfileValidationException rejected = assertThrows(ProfileValidationException.class,
                () -> service(profiles, statuses, mock(MemberRepository.class),
                        mock(MediaAssetRepository.class), mock(MemberMediaService.class),
                        security, new SubmitJdbc()).submitProfile(body));
        assertTrue(rejected.getFields().containsKey("photoId"));
    }

    @Test
    void submitNonScalarPhotoIdRejected() {
        MemberProfileRepository profiles = mock(MemberProfileRepository.class);
        MemberVerificationStatusRepository statuses = mock(MemberVerificationStatusRepository.class);
        SecurityUtils security = mock(SecurityUtils.class);
        when(security.getLoggedInUser()).thenReturn(member());
        when(statuses.findById(42L)).thenReturn(Optional.empty());
        Map<String, Object> body = fullBody("k-1");
        body.put("photoId", Boolean.TRUE);
        ProfileValidationException rejected = assertThrows(ProfileValidationException.class,
                () -> service(profiles, statuses, mock(MemberRepository.class),
                        mock(MediaAssetRepository.class), mock(MemberMediaService.class),
                        security, new SubmitJdbc()).submitProfile(body));
        assertTrue(rejected.getFields().containsKey("photoId"));
    }

    @Test
    void submitNumericStringPhotoIdResolves() {
        MemberProfileRepository profiles = mock(MemberProfileRepository.class);
        MemberVerificationStatusRepository statuses = mock(MemberVerificationStatusRepository.class);
        MemberRepository members = mock(MemberRepository.class);
        MediaAssetRepository assets = mock(MediaAssetRepository.class);
        MemberMediaService media = mock(MemberMediaService.class);
        SecurityUtils security = mock(SecurityUtils.class);
        Member caller = member();
        when(security.getLoggedInUser()).thenReturn(caller);
        when(statuses.findById(42L)).thenReturn(Optional.empty());
        when(profiles.findByMemberId(42L)).thenReturn(Optional.empty());
        MediaAsset asset = MediaAsset.builder().ownerMember(caller).church(church(7L))
                .fileType(MediaAsset.FileType.JPEG).fileSizeBytes(64 * 1024)
                .storageReference("ref").consentFlag(true).build();
        asset.setId(5L);
        when(assets.findById(5L)).thenReturn(Optional.of(asset));
        when(members.saveAndFlush(any())).thenAnswer(inv -> inv.getArgument(0));
        when(statuses.saveAndFlush(any())).thenAnswer(inv -> inv.getArgument(0));
        MemberProfile saved = new MemberProfile();
        saved.setId(9L);
        saved.setIdempotencyKey("k-7");
        saved.setCompletionFlag(true);
        when(profiles.saveAndFlush(any())).thenAnswer(inv -> saved);
        Map<String, Object> body = fullBody("k-7");
        body.put("photoId", "5");
        Map<String, Object> result = service(profiles, statuses, members, assets,
                media, security, new SubmitJdbc()).submitProfile(body);
        assertEquals("pending_verification", result.get("verificationStatus"));
    }

    @Test
    void submitChangedContactPersists() {
        MemberProfileRepository profiles = mock(MemberProfileRepository.class);
        MemberVerificationStatusRepository statuses = mock(MemberVerificationStatusRepository.class);
        MemberRepository members = mock(MemberRepository.class);
        MediaAssetRepository assets = mock(MediaAssetRepository.class);
        MemberMediaService media = mock(MemberMediaService.class);
        SecurityUtils security = mock(SecurityUtils.class);
        Member caller = member();
        when(security.getLoggedInUser()).thenReturn(caller);
        when(statuses.findById(42L)).thenReturn(Optional.empty());
        when(profiles.findByMemberId(42L)).thenReturn(Optional.empty());
        MediaAsset asset = MediaAsset.builder().ownerMember(caller).church(church(7L))
                .fileType(MediaAsset.FileType.JPEG).fileSizeBytes(64 * 1024)
                .storageReference("ref").consentFlag(true).build();
        when(assets.findById(5L)).thenReturn(Optional.of(asset));
        when(media.attachOwnedPhoto(any(), eq(7L), eq(42L))).thenReturn(asset);
        when(statuses.saveAndFlush(any())).thenAnswer(inv -> inv.getArgument(0));
        when(members.saveAndFlush(any())).thenAnswer(inv -> inv.getArgument(0));
        MemberProfile saved = new MemberProfile();
        saved.setId(9L);
        saved.setIdempotencyKey("k-9");
        saved.setCompletionFlag(true);
        saved.setUpdatedAt(LocalDateTime.of(2026, 3, 4, 5, 6, 7));
        when(profiles.saveAndFlush(any())).thenAnswer(inv -> saved);
        Map<String, Object> body = fullBody("k-9");
        body.put("phone", "+234800000002");
        body.put("email", "new@x.test");
        Map<String, Object> result = service(profiles, statuses, members, assets,
                media, security, new SubmitJdbc()).submitProfile(body);
        assertEquals("pending_verification", result.get("verificationStatus"));
        assertEquals("234800000002", caller.getTel());
        assertEquals("new@x.test", caller.getEmailAddress());
    }
}
