package com.mikkytrionze.churchmanagement.member.api;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.mikkytrionze.churchmanagement.church.domain.model.Church;
import com.mikkytrionze.churchmanagement.member.application.service.MemberMediaService;
import com.mikkytrionze.churchmanagement.member.application.service.MemberMediaService.PhotoUploadException;
import com.mikkytrionze.churchmanagement.member.application.service.MemberMediaService.UploadResult;
import com.mikkytrionze.churchmanagement.member.application.service.MemberProfileService;
import com.mikkytrionze.churchmanagement.member.domain.enums.Gender;
import com.mikkytrionze.churchmanagement.member.domain.model.MediaAsset;
import com.mikkytrionze.churchmanagement.member.domain.model.Member;
import com.mikkytrionze.churchmanagement.member.domain.model.MemberVerificationStatus;
import com.mikkytrionze.churchmanagement.member.domain.repository.MediaAssetRepository;
import com.mikkytrionze.churchmanagement.member.domain.repository.MemberProfileRepository;
import com.mikkytrionze.churchmanagement.member.domain.repository.MemberVerificationStatusRepository;
import com.mikkytrionze.churchmanagement.shared.security.SecurityUtils;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.web.multipart.MultipartFile;

/**
 * Behavioral coverage for the photo upload edge: lock, byte handling,
 * persisted replay, legacy migration and winner arbitration.
 */
class CovPushMediaProfileRound4PhotoTest {

    static final class FindJdbc extends JdbcTemplate {
        List<Long> ids = List.of();
        List<Long> legacy = List.of();
        String current;
        int claimResult = 1;
        String lastPrefix;

        @Override
        @SuppressWarnings("unchecked")
        public <T> List<T> queryForList(String sql, Class<T> type, Object... args) {
            if (sql.contains("NOT LIKE")) {
                return (List<T>) legacy;
            }
            lastPrefix = String.valueOf(args[2]);
            return (List<T>) ids;
        }

        @Override
        @SuppressWarnings("unchecked")
        public <T> T queryForObject(String sql, Class<T> type, Object... args) {
            return (T) current;
        }

        @Override
        public int update(String sql, Object... args) {
            return claimResult;
        }
    }

    static final class Fixture {
        final MemberProfileService profiles = mock(MemberProfileService.class);
        final MemberMediaService media = mock(MemberMediaService.class);
        final MediaAssetRepository assets = mock(MediaAssetRepository.class);
        final MemberProfileRepository holder = mock(MemberProfileRepository.class);
        final MemberVerificationStatusRepository statuses =
                mock(MemberVerificationStatusRepository.class);
        final SecurityUtils security = mock(SecurityUtils.class);
        final FindJdbc jdbc = new FindJdbc();
        final Member member = member();

        MemberProfileController controller() {
            when(security.getLoggedInUser()).thenReturn(member);
            when(media.requireOwnershipForRead(any(), any(), any()))
                    .thenAnswer(inv -> inv.getArgument(0));
            return new MemberProfileController(profiles, media, assets, holder,
                    statuses, security, jdbc);
        }

        void unlocked() {
            when(statuses.findById(42L)).thenReturn(Optional.empty());
        }

        void locked(String status) {
            MemberVerificationStatus row = MemberVerificationStatus.builder()
                    .memberId(42L).status(status).build();
            when(statuses.findById(42L)).thenReturn(Optional.of(row));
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

    private static byte[] jpeg(int size) {
        byte[] bytes = new byte[size];
        bytes[0] = (byte) 0xFF;
        bytes[1] = (byte) 0xD8;
        bytes[2] = (byte) 0xFF;
        bytes[3] = (byte) 0xE0;
        return bytes;
    }

    private static MockMultipartFile file() {
        return new MockMultipartFile("file", "passport.jpg", "image/jpeg", jpeg(20 * 1024));
    }

    private static MediaAsset asset(long id, long ownerId, String ref) {
        Member owner = member();
        owner.setId(ownerId);
        MediaAsset asset = MediaAsset.builder().ownerMember(owner).church(church(7L))
                .fileType(MediaAsset.FileType.JPEG).fileSizeBytes(20 * 1024)
                .storageReference(ref).consentFlag(true).build();
        asset.setId(id);
        return asset;
    }

    private static UploadResult validated() {
        return new UploadResult("photo-a", 20 * 1024L, "JPEG", "ref-a", "ref-a",
                false, "profile.photo.uploaded");
    }

    private static PhotoUploadException denied() {
        return new PhotoUploadException(403, "CROSS_CHURCH_DENIED", "denied",
                Map.of(), "profile.photo.cross_church_denied");
    }

    @Test
    void unkeyedUpload() {
        Fixture fixture = new Fixture();
        fixture.unlocked();
        when(fixture.media.upload(any())).thenReturn(validated());
        MediaAsset staged = asset(0L, 42L, "ref-a");
        when(fixture.media.buildStagedAsset(any(), any(), any(), anyInt(), anyString()))
                .thenReturn(staged);
        MediaAsset saved = asset(3L, 42L, "ref-a");
        when(fixture.assets.saveAndFlush(any())).thenReturn(saved);
        var response = fixture.controller().uploadPhoto(file(), true, null);
        assertEquals(HttpStatus.CREATED, response.getStatusCode());
        assertEquals(3L, response.getBody().get("photoId"));
        assertEquals(20 * 1024, response.getBody().get("sizeBytes"));
        assertEquals("JPEG", response.getBody().get("mediaType"));
        assertEquals("ref-a", response.getBody().get("storageReference"));
        assertEquals("ref-a", response.getBody().get("previewReference"));
    }

    @Test
    void unkeyedLockedDenied() {
        Fixture fixture = new Fixture();
        MemberProfileController ctl = new MemberProfileController(fixture.profiles,
                new MemberMediaService(), fixture.assets, fixture.holder,
                fixture.statuses, fixture.security, fixture.jdbc);
        when(fixture.security.getLoggedInUser()).thenReturn(fixture.member);
        fixture.locked(MemberVerificationStatus.PENDING_VERIFICATION);
        PhotoUploadException pending = assertThrows(PhotoUploadException.class,
                () -> ctl.uploadPhoto(file(), true, null));
        assertEquals(403, pending.getHttpStatus());
        assertEquals("STATUS_LOCKED", pending.getCode());
        fixture.locked(MemberVerificationStatus.VERIFIED);
        assertThrows(PhotoUploadException.class, () -> ctl.uploadPhoto(file(), true, null));
    }

    @Test
    void readBytesBranches() {
        Fixture fixture = new Fixture();
        fixture.unlocked();
        ArgumentCaptor<MemberMediaService.UploadRequest> captor =
                ArgumentCaptor.forClass(MemberMediaService.UploadRequest.class);
        when(fixture.media.upload(captor.capture())).thenReturn(validated());
        MediaAsset staged = asset(0L, 42L, "ref-a");
        when(fixture.media.buildStagedAsset(any(), any(), any(), anyInt(), anyString()))
                .thenReturn(staged);
        when(fixture.assets.saveAndFlush(any())).thenAnswer(inv -> {
            MediaAsset saved = asset(3L, 42L, "ref-a");
            return saved;
        });
        MemberProfileController ctl = fixture.controller();
        ctl.uploadPhoto(null, true, null);
        assertNull(captor.getValue().content());
        MockMultipartFile empty = new MockMultipartFile("file", "p.jpg",
                "image/jpeg", new byte[0]);
        ctl.uploadPhoto(empty, true, null);
        assertNull(captor.getAllValues().get(1).content());
    }

    @Test
    void readBytesFailure() throws Exception {
        Fixture fixture = new Fixture();
        fixture.unlocked();
        MultipartFile broken = mock(MultipartFile.class);
        when(broken.isEmpty()).thenReturn(false);
        when(broken.getBytes()).thenThrow(new java.io.IOException("boom"));
        PhotoUploadException thrown = assertThrows(PhotoUploadException.class,
                () -> fixture.controller().uploadPhoto(broken, true, null));
        assertEquals(422, thrown.getHttpStatus());
    }

    @Test
    void keyedLockedDenied() {
        Fixture fixture = new Fixture();
        fixture.locked(MemberVerificationStatus.PENDING_VERIFICATION);
        PhotoUploadException thrown = assertThrows(PhotoUploadException.class,
                () -> fixture.controller().uploadPhoto(file(), true, "k1"));
        assertEquals("STATUS_LOCKED", thrown.getCode());
        verify(fixture.media, never()).upload(any());
    }

    @Test
    void keyedReplayHit() {
        Fixture fixture = new Fixture();
        fixture.unlocked();
        fixture.jdbc.ids = List.of(7L);
        when(fixture.media.upload(any())).thenReturn(validated());
        when(fixture.assets.findById(7L)).thenReturn(Optional.of(asset(7L, 42L, "ledger")));
        when(fixture.media.claimPhotoKey(any(), eq(7L), eq(42L), eq("k1"),
                eq(7L), anyString())).thenReturn(7L);
        var response = fixture.controller().uploadPhoto(file(), true, "k1");
        assertEquals(HttpStatus.CREATED, response.getStatusCode());
        assertEquals(7L, response.getBody().get("photoId"));
        verify(fixture.assets, never()).saveAndFlush(any());
        assertTrue(fixture.jdbc.lastPrefix.startsWith("churches/7/members/42/photos/idem-"));
        assertTrue(fixture.jdbc.lastPrefix.endsWith("%"));
    }

    @Test
    void keyedForeignFilteredToFresh() {
        Fixture fixture = new Fixture();
        fixture.unlocked();
        fixture.jdbc.ids = List.of(9L);
        when(fixture.media.requireOwnershipForRead(any(), any(), any()))
                .thenAnswer(inv -> {
                    MediaAsset candidate = inv.getArgument(0);
                    if (candidate != null && Long.valueOf(9L).equals(candidate.getId())) {
                        throw denied();
                    }
                    return candidate;
                });
        when(fixture.assets.findById(9L)).thenReturn(Optional.of(asset(9L, 99L, "foreign")));
        when(fixture.media.upload(any())).thenReturn(validated());
        when(fixture.media.buildStagedAsset(any(), any(), any(), anyInt(), anyString()))
                .thenReturn(asset(0L, 42L, "durable"));
        when(fixture.assets.saveAndFlush(any())).thenReturn(asset(11L, 42L, "durable"));
        when(fixture.media.claimPhotoKey(any(), eq(7L), eq(42L), eq("k1"),
                eq(11L), anyString())).thenReturn(11L);
        when(fixture.assets.findById(11L)).thenReturn(Optional.of(asset(11L, 42L, "durable")));
        var response = fixture.controller().uploadPhoto(file(), true, "k1");
        assertEquals(9L, response.getBody().get("photoId"));
    }
}
