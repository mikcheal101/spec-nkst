package com.mikkytrionze.churchmanagement.member.application.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.mikkytrionze.churchmanagement.church.domain.model.Church;
import com.mikkytrionze.churchmanagement.member.application.service.MemberMediaService.PhotoUploadException;
import com.mikkytrionze.churchmanagement.member.application.service.MemberProfileService.ContactConflictException;
import com.mikkytrionze.churchmanagement.member.application.service.MemberProfileService.ProfileValidationException;
import com.mikkytrionze.churchmanagement.member.domain.enums.Gender;
import com.mikkytrionze.churchmanagement.member.domain.model.MediaAsset;
import com.mikkytrionze.churchmanagement.member.domain.model.Member;
import com.mikkytrionze.churchmanagement.member.domain.model.MemberProfile;
import com.mikkytrionze.churchmanagement.member.domain.model.MemberVerificationStatus;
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
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.PreparedStatementCreator;
import org.springframework.jdbc.support.KeyHolder;

/**
 * Behavioral coverage for profile submit: replay, validation, postal rule,
 * ownership, audit write and conflict attribution.
 */
class CovPushMediaProfileRound4SubmitTest {

    static final class SubmitJdbc extends JdbcTemplate {
        int attachResult = 1;

        @Override
        public int update(String sql, Object... args) {
            return attachResult;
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

    static final class Fixture {
        final MemberProfileRepository profiles = mock(MemberProfileRepository.class);
        final MemberVerificationStatusRepository statuses =
                mock(MemberVerificationStatusRepository.class);
        final MemberRepository members = mock(MemberRepository.class);
        final MediaAssetRepository assets = mock(MediaAssetRepository.class);
        final MemberMediaService media = mock(MemberMediaService.class);
        final SecurityUtils security = mock(SecurityUtils.class);
        final SubmitJdbc jdbc = new SubmitJdbc();
        final Member member = member();

        MemberProfileService svc() {
            return new MemberProfileService(profiles, statuses, members, assets,
                    media, security, new PhoneNumberNormalizer(), jdbc);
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

    private static Fixture ready(String key, LocalDateTime updatedAt) {
        Fixture fixture = new Fixture();
        when(fixture.security.getLoggedInUser()).thenReturn(fixture.member);
        when(fixture.statuses.findById(42L)).thenReturn(Optional.empty());
        when(fixture.profiles.findByMemberId(42L)).thenReturn(Optional.empty());
        MediaAsset asset = MediaAsset.builder().ownerMember(fixture.member)
                .church(church(7L)).fileType(MediaAsset.FileType.JPEG)
                .fileSizeBytes(64 * 1024).storageReference("ref")
                .consentFlag(true).build();
        when(fixture.assets.findById(5L)).thenReturn(Optional.of(asset));
        when(fixture.media.attachOwnedPhoto(any(), eq(7L), eq(42L))).thenReturn(asset);
        when(fixture.statuses.saveAndFlush(any())).thenAnswer(inv -> inv.getArgument(0));
        when(fixture.members.saveAndFlush(any())).thenAnswer(inv -> inv.getArgument(0));
        MemberProfile saved = new MemberProfile();
        saved.setId(9L);
        saved.setIdempotencyKey(key);
        saved.setCompletionFlag(true);
        saved.setUpdatedAt(updatedAt);
        when(fixture.profiles.saveAndFlush(any())).thenAnswer(inv -> saved);
        return fixture;
    }

    @Test
    void requiresKey() {
        Fixture fixture = new Fixture();
        when(fixture.security.getLoggedInUser()).thenReturn(fixture.member);
        when(fixture.statuses.findById(42L)).thenReturn(Optional.empty());
        ProfileValidationException missing = assertThrows(ProfileValidationException.class,
                () -> fixture.svc().submitProfile(Map.<String, Object>of()));
        assertTrue(missing.getFields().containsKey("idempotencyKey"));
        ProfileValidationException blank = assertThrows(ProfileValidationException.class,
                () -> fixture.svc().submitProfile(Map.<String, Object>of("idempotencyKey", "  ")));
        assertTrue(blank.getFields().containsKey("idempotencyKey"));
    }

    @Test
    void replayReturnsStored() {
        Fixture fixture = new Fixture();
        when(fixture.security.getLoggedInUser()).thenReturn(fixture.member);
        MemberProfile existing = new MemberProfile();
        existing.setId(9L);
        existing.setMemberId(42L);
        existing.setIdempotencyKey("k-1");
        existing.setCompletionFlag(true);
        existing.setUpdatedAt(LocalDateTime.of(2026, 1, 2, 3, 4, 5));
        when(fixture.profiles.findByMemberId(42L)).thenReturn(Optional.of(existing));
        MemberVerificationStatus pending = MemberVerificationStatus.builder()
                .memberId(42L).status(MemberVerificationStatus.PENDING_VERIFICATION).build();
        when(fixture.statuses.findById(42L)).thenReturn(Optional.of(pending));
        Map<String, Object> result = fixture.svc().submitProfile(Map.<String, Object>of("idempotencyKey", "k-1"));
        assertEquals(9L, result.get("profileId"));
        assertEquals("pending_verification", result.get("verificationStatus"));
        assertEquals("2026-01-02T03:04:05", result.get("submittedAt"));
        verify(fixture.profiles, never()).saveAndFlush(any());
    }

    @Test
    void keyTakenByAnother() {
        Fixture fixture = new Fixture();
        when(fixture.security.getLoggedInUser()).thenReturn(fixture.member);
        when(fixture.statuses.findById(42L)).thenReturn(Optional.empty());
        when(fixture.profiles.findByMemberId(42L)).thenReturn(Optional.empty());
        MemberProfile holder = new MemberProfile();
        holder.setMemberId(43L);
        when(fixture.profiles.findByIdempotencyKey("k-1")).thenReturn(Optional.of(holder));
        assertThrows(ContactConflictException.class,
                () -> fixture.svc().submitProfile(fullBody("k-1")));
    }

    @Test
    void missingPhotoAndPostal() {
        Fixture fixture = ready("k-1", LocalDateTime.now());
        Map<String, Object> noPhoto = fullBody("k-1");
        noPhoto.remove("photoId");
        ProfileValidationException photo = assertThrows(ProfileValidationException.class,
                () -> fixture.svc().submitProfile(noPhoto));
        assertTrue(photo.getFields().containsKey("photoId"));
        Map<String, Object> noPostal = fullBody("k-1");
        noPostal.remove("postalCode");
        ProfileValidationException postal = assertThrows(ProfileValidationException.class,
                () -> fixture.svc().submitProfile(noPostal));
        assertTrue(postal.getFields().containsKey("postalCode"));
    }

    @Test
    void successFirstCommit() {
        Fixture fixture = ready("k-1", LocalDateTime.of(2026, 1, 2, 3, 4, 5));
        Map<String, Object> result = fixture.svc().submitProfile(fullBody("k-1"));
        assertEquals(9L, result.get("profileId"));
        assertEquals("pending_verification", result.get("verificationStatus"));
        assertEquals("2026-01-02T03:04:05", result.get("submittedAt"));
        assertEquals(42L, result.get("memberId"));
        assertEquals(7L, result.get("churchId"));
        assertEquals("234800000001", fixture.member.getTel());
        verify(fixture.statuses).saveAndFlush(any());
    }

    @Test
    void ugandaSkipsPostal() {
        Fixture fixture = ready("k-9", LocalDateTime.of(2026, 1, 2, 3, 4, 5));
        Map<String, Object> body = fullBody("k-9");
        body.remove("postalCode");
        body.put("country", "Uganda");
        Map<String, Object> result = fixture.svc().submitProfile(body);
        assertEquals(9L, result.get("profileId"));
    }

    @Test
    void notBaptizedSkipsDates() {
        Fixture fixture = ready("k-2", LocalDateTime.of(2026, 1, 2, 3, 4, 5));
        fixture.member.setTel("000");
        fixture.member.setEmailAddress("old@x.test");
        Map<String, Object> body = fullBody("k-2");
        body.put("baptismStatus", "not_baptized");
        body.remove("baptismDate");
        body.remove("baptismPlace");
        body.put("communicantStatus", "not_communicant");
        body.remove("communicantDate");
        body.remove("communicantPlace");
        Map<String, Object> result = fixture.svc().submitProfile(body);
        assertEquals(9L, result.get("profileId"));
        assertEquals("234800000001", fixture.member.getTel());
    }

    @Test
    void attachLostUpdateFailsClosed() {
        Fixture fixture = ready("k-1", LocalDateTime.now());
        fixture.jdbc.attachResult = 0;
        assertThrows(MemberProfileService.CrossChurchException.class,
                () -> fixture.svc().submitProfile(fullBody("k-1")));
    }

    @Test
    void flushConflictAttributesEmail() {
        Fixture fixture = ready("k-1", LocalDateTime.now());
        when(fixture.profiles.saveAndFlush(any())).thenThrow(
                new DataIntegrityViolationException("flush",
                        new RuntimeException("uq_members_canonical_email dup")));
        ContactConflictException thrown = assertThrows(ContactConflictException.class,
                () -> fixture.svc().submitProfile(fullBody("k-1")));
        assertEquals("EMAIL_CONFLICT", thrown.getCode());
    }

    @Test
    void nullTimesYieldNullSubmittedAt() {
        Fixture fixture = ready("k-1", null);
        Map<String, Object> result = fixture.svc().submitProfile(fullBody("k-1"));
        assertNull(result.get("submittedAt"));
    }

    @Test
    void baptizedRequiresDate() {
        Fixture fixture = ready("k-1", LocalDateTime.now());
        Map<String, Object> body = fullBody("k-1");
        body.remove("baptismDate");
        body.remove("baptismPlace");
        ProfileValidationException thrown = assertThrows(ProfileValidationException.class,
                () -> fixture.svc().submitProfile(body));
        assertTrue(thrown.getFields().containsKey("baptismDate"));
    }

    @Test
    void foreignPhotoMapsToValidation() {
        Fixture fixture = ready("k-1", LocalDateTime.now());
        doThrow(new PhotoUploadException(403, "CROSS_CHURCH_DENIED", "denied",
                Map.<String, String>of(), "profile.photo.cross_church_denied")).when(fixture.media)
                .attachOwnedPhoto(any(), any(), any());
        ProfileValidationException thrown = assertThrows(ProfileValidationException.class,
                () -> fixture.svc().submitProfile(fullBody("k-1")));
        assertTrue(thrown.getFields().containsKey("photoId"));
    }
}
