package com.mikkytrionze.churchmanagement.member.application.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.mikkytrionze.churchmanagement.church.domain.model.Church;
import com.mikkytrionze.churchmanagement.member.application.service.MemberMediaService.PhotoUploadException;
import com.mikkytrionze.churchmanagement.member.application.service.MemberMediaService.UploadRequest;
import com.mikkytrionze.churchmanagement.member.domain.enums.Gender;
import com.mikkytrionze.churchmanagement.member.domain.model.MediaAsset;
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * T081 round-5: pins reachable misses in {@link MemberMediaService}.
 * Dead shapes (documented, not forced): idempotent-race winner at
 * lines 230-232 (sequential replays return early at line 214, so the
 * loser path needs two threads racing in the putIfAbsent window) and
 * the sanitize empty fallback at line 502 (the replacer never yields
 * an empty string; empty input maps to "photo" first).
 */
class CovPushMediaRound5AServiceTest {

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

    private static byte[] png(int size) {
        byte[] bytes = new byte[size];
        bytes[0] = (byte) 0x89;
        bytes[1] = 0x50;
        bytes[2] = 0x4E;
        bytes[3] = 0x47;
        bytes[4] = 0x0D;
        bytes[5] = 0x0A;
        bytes[6] = 0x1A;
        bytes[7] = 0x0A;
        return bytes;
    }

    private static Church church(Long id) {
        Church church = Church.builder().name("C").address("A").status("ACTIVE").build();
        if (id != null) {
            church.setId(id);
        }
        return church;
    }

    private static com.mikkytrionze.churchmanagement.member.domain.model.Member member(
            Long id, Church church) {
        com.mikkytrionze.churchmanagement.member.domain.model.Member m =
                com.mikkytrionze.churchmanagement.member.domain.model.Member.builder()
                        .tel("+234800000001").firstName("Ada").lastName("Obi")
                        .gender(Gender.FEMALE).church(church)
                        .emailAddress("a@x.test").userId(90L).build();
        if (id != null) {
            m.setId(id);
        }
        return m;
    }

    @Test
    void exceptionFieldsNullAndCopied() {
        PhotoUploadException nullFields =
                new PhotoUploadException(422, "VALIDATION_FAILED", "bad", null, "audit.evt");
        assertTrue(nullFields.getFields().isEmpty());

        Map<String, String> mutable = new HashMap<>(Map.of("consent", "required"));
        PhotoUploadException copied =
                new PhotoUploadException(422, "VALIDATION_FAILED", "bad", mutable, "audit.evt");
        mutable.put("consent", "changed");
        assertEquals("required", copied.getFields().get("consent"));
        assertThrows(UnsupportedOperationException.class,
                () -> copied.getFields().put("x", "y"));
    }

    @Test
    void rejectsEveryMissingIdentityBranch() {
        assertEquals("UNAUTHENTICATED", assertThrows(PhotoUploadException.class,
                () -> service.upload(null)).getCode());
        UploadRequest noChurch = new UploadRequest(null, 11L, "image/jpeg",
                "p.jpg", jpeg(20 * 1024), true, null, false);
        assertEquals(401, assertThrows(PhotoUploadException.class,
                () -> service.upload(noChurch)).getHttpStatus());
        UploadRequest noMember = new UploadRequest(1L, null, "image/jpeg",
                "p.jpg", jpeg(20 * 1024), true, null, false);
        PhotoUploadException thrown = assertThrows(PhotoUploadException.class,
                () -> service.upload(noMember));
        assertEquals("UNAUTHENTICATED", thrown.getCode());
        assertEquals("profile.photo.cross_church_denied", thrown.getAuditEvent());
    }

    @Test
    void rejectsSniffedMismatchBothFamilies() {
        PhotoUploadException jpegDeclaredPngContent = assertThrows(PhotoUploadException.class,
                () -> service.upload(new UploadRequest(1L, 11L, "image/jpeg",
                        "photo.jpg", png(20 * 1024), true, null, false)));
        assertEquals(415, jpegDeclaredPngContent.getHttpStatus());
        PhotoUploadException pngDeclaredJpegContent = assertThrows(PhotoUploadException.class,
                () -> service.upload(new UploadRequest(1L, 11L, "image/png",
                        "photo.png", jpeg(20 * 1024), true, null, false)));
        assertEquals("UNSUPPORTED_MEDIA_TYPE", pngDeclaredJpegContent.getCode());
        PhotoUploadException nullSniff = assertThrows(PhotoUploadException.class,
                () -> service.upload(new UploadRequest(1L, 11L, "image/jpeg",
                        "photo.jpg", "plain text, not a photo".getBytes(), true, null, false)));
        assertEquals(415, nullSniff.getHttpStatus());
    }

    @Test
    void stagedAssetNullBranches() {
        assertEquals(401, assertThrows(PhotoUploadException.class,
                () -> service.buildStagedAsset(member(null, church(1L)), church(1L),
                        MediaAsset.FileType.JPEG, 20 * 1024, "ref")).getHttpStatus());
        assertEquals(401, assertThrows(PhotoUploadException.class,
                () -> service.buildStagedAsset(member(11L, church(1L)), null,
                        MediaAsset.FileType.JPEG, 20 * 1024, "ref")).getHttpStatus());
        assertEquals(401, assertThrows(PhotoUploadException.class,
                () -> service.buildStagedAsset(member(11L, church(1L)), church(null),
                        MediaAsset.FileType.JPEG, 20 * 1024, "ref")).getHttpStatus());
    }

    @Test
    void stagedAssetNullOwnerChurchSkipsMismatch() {
        com.mikkytrionze.churchmanagement.member.domain.model.Member churchless = member(11L, null);
        assertNull(churchless.getChurch());
        MediaAsset staged = service.buildStagedAsset(churchless, church(1L),
                MediaAsset.FileType.JPEG, 20 * 1024, "ref");
        assertEquals(MediaAsset.UploadState.STAGED, staged.getUploadState());
        assertTrue(staged.isConsentFlag());
    }

    @Test
    void requireOwnedEveryBranch() {
        com.mikkytrionze.churchmanagement.member.domain.model.Member owner = member(11L, church(1L));
        MediaAsset asset = MediaAsset.builder().ownerMember(owner).church(church(1L))
                .fileType(MediaAsset.FileType.JPEG).fileSizeBytes(20 * 1024)
                .storageReference("r").consentFlag(true).build();
        assertSame(asset, service.requireOwnershipForRead(asset, 1L, 11L));
        assertEquals(404, assertThrows(PhotoUploadException.class,
                () -> service.requireOwnershipForRead(null, 1L, 11L)).getHttpStatus());
        assertEquals(403, assertThrows(PhotoUploadException.class,
                () -> service.requireOwnershipForRead(asset, null, 11L)).getHttpStatus());
        assertEquals(403, assertThrows(PhotoUploadException.class,
                () -> service.requireOwnershipForWrite(asset, 1L, null)).getHttpStatus());
        PhotoUploadException foreign = assertThrows(PhotoUploadException.class,
                () -> service.requireOwnershipForRead(asset, 2L, 11L));
        assertEquals("CROSS_CHURCH_DENIED", foreign.getCode());
        PhotoUploadException wrongOwner = assertThrows(PhotoUploadException.class,
                () -> service.requireOwnershipForWrite(asset, 1L, 99L));
        assertEquals(403, wrongOwner.getHttpStatus());
    }

    @Test
    void extensionWithDirectorySeparators() {
        var result = service.upload(new UploadRequest(1L, 11L, "image/jpeg",
                "dir/sub/photo.jpg", jpeg(20 * 1024), true, null, false));
        assertEquals("JPEG", result.mediaType());
        var win = service.upload(new UploadRequest(1L, 11L, "image/jpeg",
                "C:\\photos\\pic.JPG", jpeg(20 * 1024), true, null, false));
        assertEquals("JPEG", win.mediaType());
    }

    @Test
    void sniffContentTypeEveryBranch() {
        assertNull(MemberMediaService.sniffContentType(null));
        assertNull(MemberMediaService.sniffContentType(new byte[3]));
        assertEquals(MediaAsset.FileType.JPEG,
                MemberMediaService.sniffContentType(jpeg(20 * 1024)));
        assertEquals(MediaAsset.FileType.PNG,
                MemberMediaService.sniffContentType(png(20 * 1024)));
        byte[] webp = new byte[20 * 1024];
        webp[0] = 0x52;
        webp[1] = 0x49;
        webp[2] = 0x46;
        webp[3] = 0x46;
        webp[8] = 0x57;
        webp[9] = 0x45;
        webp[10] = 0x42;
        webp[11] = 0x50;
        assertEquals(MediaAsset.FileType.WEBP, MemberMediaService.sniffContentType(webp));
        assertNull(MemberMediaService.sniffContentType("hello world, not magic".getBytes()));
        byte[] truncatedPng = new byte[]{(byte) 0x89, 0x50, 0x4E, 0x47, 0x0D};
        assertNull(MemberMediaService.sniffContentType(truncatedPng));
        byte[] truncatedWebp = new byte[10];
        truncatedWebp[0] = 0x52;
        truncatedWebp[1] = 0x49;
        assertNull(MemberMediaService.sniffContentType(truncatedWebp));
    }

    @Test
    void sameFamilyEveryBranch() {
        assertTrue(MemberMediaService.sameFamily(
                MediaAsset.FileType.PNG, MediaAsset.FileType.PNG));
        assertTrue(MemberMediaService.sameFamily(
                MediaAsset.FileType.JPG, MediaAsset.FileType.JPEG));
        assertTrue(MemberMediaService.sameFamily(
                MediaAsset.FileType.JPEG, MediaAsset.FileType.JPG));
        assertFalse(MemberMediaService.sameFamily(
                MediaAsset.FileType.JPEG, MediaAsset.FileType.PNG));
        assertFalse(MemberMediaService.sameFamily(
                MediaAsset.FileType.PNG, MediaAsset.FileType.WEBP));
    }

    @Test
    void storageReferenceSanitizes() {
        assertTrue(service.buildStorageReference(1L, 11L, "tok", null)
                .endsWith("/photo"));
        assertTrue(service.buildStorageReference(1L, 11L, "tok", "   ")
                .endsWith("/photo"));
        assertTrue(service.buildStorageReference(1L, 11L, "tok", "a/b/c.jpg")
                .endsWith("/c.jpg"));
        assertTrue(service.buildStorageReference(1L, 11L, "tok", "a!b@c.jpg")
                .endsWith("/a_b_c.jpg"));
        String longName = "x".repeat(200) + ".jpg";
        String ref = service.buildStorageReference(1L, 11L, "tok", longName);
        String tail = ref.substring(ref.lastIndexOf('/') + 1);
        assertEquals(128, tail.length());
        assertFalse(ref.endsWith("/photo") && tail.equals("photo"));
    }

    @Test
    void scopedKeyAndLookupBranches() {
        assertTrue(service.lookupPhotoId(null, 11L, "k").isEmpty());
        assertTrue(service.lookupPhotoId(1L, null, "k").isEmpty());
        assertTrue(service.lookupPhotoId(1L, 11L, null).isEmpty());
        assertTrue(service.lookupPhotoId(1L, 11L, "   ").isEmpty());
        var created = service.upload(new UploadRequest(1L, 11L, "image/jpeg",
                "p.jpg", jpeg(20 * 1024), true, "round5-lookup", false));
        assertEquals(created.photoId(),
                service.lookupPhotoId(1L, 11L, "round5-lookup").orElseThrow());
        assertTrue(service.lookupPhotoId(1L, 11L, "round5-other").isEmpty());
    }
}
