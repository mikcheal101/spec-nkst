package com.mikkytrionze.churchmanagement.member.application.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.mikkytrionze.churchmanagement.church.domain.model.Church;
import com.mikkytrionze.churchmanagement.member.application.service.MemberMediaService.PhotoUploadException;
import com.mikkytrionze.churchmanagement.member.application.service.MemberMediaService.UploadRequest;
import com.mikkytrionze.churchmanagement.member.application.service.MemberMediaService.UploadResult;
import com.mikkytrionze.churchmanagement.member.domain.enums.Gender;
import com.mikkytrionze.churchmanagement.member.domain.model.MediaAsset;
import com.mikkytrionze.churchmanagement.member.domain.model.Member;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Behavioral coverage for the passport-photo upload rules: authentication,
 * lock, consent, type, size and idempotent replay branches.
 */
class CovPushMediaProfileRound4MediaTest {

    private MemberMediaService service;

    @BeforeEach
    void setUp() {
        service = new MemberMediaService();
    }

    private static byte[] jpeg(int size) {
        byte[] bytes = new byte[size];
        bytes[0] = (byte) 0xFF;
        bytes[1] = (byte) 0xD8;
        bytes[2] = (byte) 0xFF;
        bytes[3] = (byte) 0xE0;
        return bytes;
    }

    private static UploadRequest request(String type, String name, byte[] content,
            Boolean consent, String key, boolean locked) {
        return new UploadRequest(1L, 11L, type, name, content, consent, key, locked);
    }

    private static Church church(long id) {
        Church church = Church.builder().name("C").address("A").status("ACTIVE").build();
        church.setId(id);
        return church;
    }

    private static Member member(long id, long churchId) {
        Member member = Member.builder().tel("+234800000001").firstName("Ada")
                .lastName("Obi").gender(Gender.FEMALE).church(church(churchId))
                .emailAddress("a@x.test").userId(90L).build();
        member.setId(id);
        return member;
    }

    @Test
    void rejectsMissingIdentity() {
        UploadRequest noChurch = new UploadRequest(null, 11L, "image/jpeg",
                "p.jpg", jpeg(20 * 1024), true, null, false);
        PhotoUploadException thrown = assertThrows(PhotoUploadException.class,
                () -> service.upload(noChurch));
        assertEquals(401, thrown.getHttpStatus());
        assertEquals("UNAUTHENTICATED", thrown.getCode());
        assertThrows(PhotoUploadException.class, () -> service.upload(null));
    }

    @Test
    void rejectsLockedProfile() {
        PhotoUploadException thrown = assertThrows(PhotoUploadException.class,
                () -> service.upload(request("image/jpeg", "p.jpg",
                        jpeg(20 * 1024), true, null, true)));
        assertEquals(403, thrown.getHttpStatus());
        assertEquals("STATUS_LOCKED", thrown.getCode());
    }

    @Test
    void rejectsMissingConsent() {
        PhotoUploadException nullConsent = assertThrows(PhotoUploadException.class,
                () -> service.upload(request("image/jpeg", "p.jpg",
                        jpeg(20 * 1024), null, null, false)));
        assertEquals(422, nullConsent.getHttpStatus());
        assertEquals("consent must be true", nullConsent.getFields().get("consent"));
        PhotoUploadException refused = assertThrows(PhotoUploadException.class,
                () -> service.upload(request("image/jpeg", "p.jpg",
                        jpeg(20 * 1024), false, null, false)));
        assertEquals("profile.photo.validation_failed", refused.getAuditEvent());
    }

    @Test
    void rejectsEmptyContent() {
        PhotoUploadException nullContent = assertThrows(PhotoUploadException.class,
                () -> service.upload(request("image/jpeg", "p.jpg", null, true, null, false)));
        assertEquals("file must not be empty", nullContent.getFields().get("file"));
        PhotoUploadException empty = assertThrows(PhotoUploadException.class,
                () -> service.upload(request("image/jpeg", "p.jpg", new byte[0],
                        true, null, false)));
        assertEquals(422, empty.getHttpStatus());
    }

    @Test
    void rejectsUnknownMime() {
        PhotoUploadException gif = assertThrows(PhotoUploadException.class,
                () -> service.upload(request("image/gif", "p.gif",
                        jpeg(20 * 1024), true, null, false)));
        assertEquals(415, gif.getHttpStatus());
        assertEquals("UNSUPPORTED_MEDIA_TYPE", gif.getCode());
        assertTrue(gif.getMessage().contains("JPG"));
        PhotoUploadException nullType = assertThrows(PhotoUploadException.class,
                () -> service.upload(request(null, "p.jpg",
                        jpeg(20 * 1024), true, null, false)));
        assertTrue(nullType.getMessage().contains("unknown"));
    }

    @Test
    void rejectsExtensionMismatch() {
        PhotoUploadException thrown = assertThrows(PhotoUploadException.class,
                () -> service.upload(request("image/jpeg", "photo.png",
                        jpeg(20 * 1024), true, null, false)));
        assertEquals(415, thrown.getHttpStatus());
        assertEquals("profile.photo.type_denied", thrown.getAuditEvent());
    }

    @Test
    void rejectsMagicMismatch() {
        byte[] text = "not a photo at all, just text".getBytes();
        PhotoUploadException thrown = assertThrows(PhotoUploadException.class,
                () -> service.upload(request("image/jpeg", "photo.jpg", text,
                        true, null, false)));
        assertEquals(415, thrown.getHttpStatus());
    }

    @Test
    void rejectsUnknowableExtension() {
        assertThrows(PhotoUploadException.class, () -> service.upload(
                request("image/jpeg", null, jpeg(20 * 1024), true, null, false)));
        assertThrows(PhotoUploadException.class, () -> service.upload(
                request("image/jpeg", "noext", jpeg(20 * 1024), true, null, false)));
        assertThrows(PhotoUploadException.class, () -> service.upload(
                request("image/jpeg", "trailing.", jpeg(20 * 1024), true, null, false)));
    }

    @Test
    void rejectsOversize() {
        PhotoUploadException thrown = assertThrows(PhotoUploadException.class,
                () -> service.upload(request("image/jpeg", "photo.jpg",
                        jpeg(MediaAsset.MAX_FILE_SIZE_BYTES + 1), true, null, false)));
        assertEquals(413, thrown.getHttpStatus());
        assertEquals("FILE_TOO_LARGE", thrown.getCode());
    }

    @Test
    void rejectsUndersize() {
        PhotoUploadException thrown = assertThrows(PhotoUploadException.class,
                () -> service.upload(request("image/jpeg", "photo.jpg",
                        jpeg(100), true, null, false)));
        assertEquals(422, thrown.getHttpStatus());
        assertEquals("profile.photo.size_denied", thrown.getAuditEvent());
    }

    @Test
    void acceptsJpgAliasWithCharset() {
        UploadResult result = service.upload(new UploadRequest(1L, 11L,
                "image/jpg; charset=utf-8", "PHOTO.JPG", jpeg(20 * 1024),
                true, null, false));
        assertFalse(result.replayed());
        assertEquals("JPEG", result.mediaType());
        assertEquals(20 * 1024, result.sizeBytes());
        assertEquals("profile.photo.uploaded", result.auditEvent());
        assertTrue(result.storageReference().startsWith("churches/1/members/11/photos/"));
    }

    @Test
    void acceptsPngAndWebp() {
        byte[] png = new byte[20 * 1024];
        png[0] = (byte) 0x89;
        png[1] = 0x50;
        png[2] = 0x4E;
        png[3] = 0x47;
        png[4] = 0x0D;
        png[5] = 0x0A;
        png[6] = 0x1A;
        png[7] = 0x0A;
        UploadResult pngResult = service.upload(
                request("image/png", "photo.png", png, true, null, false));
        assertEquals("PNG", pngResult.mediaType());
        byte[] webp = new byte[20 * 1024];
        webp[0] = 0x52;
        webp[1] = 0x49;
        webp[2] = 0x46;
        webp[3] = 0x46;
        webp[8] = 0x57;
        webp[9] = 0x45;
        webp[10] = 0x42;
        webp[11] = 0x50;
        UploadResult webpResult = service.upload(
                request("image/webp", "photo.webp", webp, true, null, false));
        assertEquals("WEBP", webpResult.mediaType());
    }

    @Test
    void sameProcessReplay() {
        UploadRequest first = request("image/jpeg", "p.jpg", jpeg(20 * 1024),
                true, "replay-1", false);
        UploadResult created = service.upload(first);
        UploadResult replayed = service.upload(first);
        assertTrue(replayed.replayed());
        assertEquals(created.photoId(), replayed.photoId());
        assertEquals("profile.photo.replayed", replayed.auditEvent());
        assertTrue(service.lookupPhotoId(1L, 11L, "replay-1").isPresent());
        assertTrue(service.lookupPhotoId(1L, 12L, "replay-1").isEmpty());
        UploadRequest unkeyed = request("image/jpeg", "p.jpg", jpeg(20 * 1024),
                true, "   ", false);
        assertNotEquals(service.upload(unkeyed).photoId(),
                service.upload(unkeyed).photoId());
    }

    @Test
    void ownershipGuards() {
        Member owner = member(11L, 1L);
        MediaAsset asset = MediaAsset.builder().ownerMember(owner).church(church(1L))
                .fileType(MediaAsset.FileType.JPEG).fileSizeBytes(64 * 1024)
                .storageReference("churches/1/members/11/photos/a/p.jpg")
                .consentFlag(true).build();
        assertSame(asset, service.requireOwnershipForRead(asset, 1L, 11L));
        assertSame(asset, service.requireOwnershipForWrite(asset, 1L, 11L));
        assertEquals(404, assertThrows(PhotoUploadException.class,
                () -> service.requireOwnershipForRead(null, 1L, 11L)).getHttpStatus());
        assertEquals(403, assertThrows(PhotoUploadException.class,
                () -> service.requireOwnershipForRead(asset, null, 11L)).getHttpStatus());
        assertFalse(asset.isAttached());
        service.attachOwnedPhoto(asset, 1L, 11L);
        assertTrue(asset.isAttached());
    }

    @Test
    void stagedAssetGuards() {
        PhotoUploadException noOwner = assertThrows(PhotoUploadException.class,
                () -> service.buildStagedAsset(null, church(1L),
                        MediaAsset.FileType.JPEG, 20 * 1024, "ref"));
        assertEquals(401, noOwner.getHttpStatus());
        PhotoUploadException mismatch = assertThrows(PhotoUploadException.class,
                () -> service.buildStagedAsset(member(11L, 1L), church(2L),
                        MediaAsset.FileType.JPEG, 20 * 1024, "ref"));
        assertEquals(403, mismatch.getHttpStatus());
        MediaAsset staged = service.buildStagedAsset(member(11L, 1L), church(1L),
                MediaAsset.FileType.JPEG, 20 * 1024, "ref");
        assertEquals(MediaAsset.UploadState.STAGED, staged.getUploadState());
        assertTrue(staged.isConsentFlag());
    }

    @Test
    void exceptionCarriesContractShape() {
        PhotoUploadException thrown = new PhotoUploadException(422, "VALIDATION_FAILED",
                "bad", Map.of("consent", "required"), "profile.photo.validation_failed");
        assertEquals(422, thrown.getHttpStatus());
        assertEquals("VALIDATION_FAILED", thrown.getCode());
        assertEquals("required", thrown.getFields().get("consent"));
        assertEquals("profile.photo.validation_failed", thrown.getAuditEvent());
    }
}
