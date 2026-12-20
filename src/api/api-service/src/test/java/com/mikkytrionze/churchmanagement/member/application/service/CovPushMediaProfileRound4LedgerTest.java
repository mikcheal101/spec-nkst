package com.mikkytrionze.churchmanagement.member.application.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.mikkytrionze.churchmanagement.member.application.service.MemberMediaService.UploadRequest;
import com.mikkytrionze.churchmanagement.member.application.service.MemberMediaService.UploadResult;
import com.mikkytrionze.churchmanagement.member.domain.model.MediaAsset;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Behavioral coverage for the photo idempotency ledger, filename handling,
 * magic-byte sniffing and the accepted-type vocabulary.
 */
class CovPushMediaProfileRound4LedgerTest {

    private MemberMediaService service;

    @BeforeEach
    void setUp() {
        service = new MemberMediaService();
    }

    static final class LedgerJdbc extends JdbcTemplate {
        boolean failFirstInsert;
        List<Long> winners = List.of();
        List<String> refs = List.of();
        int deletes;
        int ledgerUpdates;

        @Override
        public int update(String sql, Object... args) {
            if (failFirstInsert && sql.contains("member_photo_idempotency_keys")) {
                failFirstInsert = false;
                throw new DataIntegrityViolationException("duplicate key");
            }
            if (sql.startsWith("DELETE")) {
                deletes++;
            }
            if (sql.startsWith("UPDATE member_photo")) {
                ledgerUpdates++;
            }
            return 1;
        }

        @Override
        @SuppressWarnings("unchecked")
        public <T> List<T> queryForList(String sql, Class<T> type, Object... args) {
            if (type == Long.class) {
                return (List<T>) winners;
            }
            return (List<T>) refs;
        }
    }

    private static byte[] jpeg(int size) {
        byte[] bytes = new byte[size];
        bytes[0] = (byte) 0xFF;
        bytes[1] = (byte) 0xD8;
        bytes[2] = (byte) 0xFF;
        bytes[3] = (byte) 0xE0;
        return bytes;
    }

    @Test
    void insertWinsLedger() {
        LedgerJdbc jdbc = new LedgerJdbc();
        assertEquals(9L, service.claimPhotoKey(jdbc, 1L, 2L, "k", 9L, "idem-t"));
        assertEquals(0, jdbc.deletes);
    }

    @Test
    void duplicateWithoutWinnerFallsBack() {
        LedgerJdbc jdbc = new LedgerJdbc();
        jdbc.failFirstInsert = true;
        jdbc.winners = List.of();
        assertEquals(9L, service.claimPhotoKey(jdbc, 1L, 2L, "k", 9L, "idem-t"));
    }

    @Test
    void duplicateWithSameAssetReplays() {
        LedgerJdbc jdbc = new LedgerJdbc();
        jdbc.failFirstInsert = true;
        jdbc.winners = List.of(9L);
        jdbc.refs = List.of("churches/1/members/2/photos/idem-t/p.jpg");
        assertEquals(9L, service.claimPhotoKey(jdbc, 1L, 2L, "k", 9L, "idem-t"));
        assertEquals(0, jdbc.deletes);
    }

    @Test
    void duplicateWithTokenRowReplaysWinner() {
        LedgerJdbc jdbc = new LedgerJdbc();
        jdbc.failFirstInsert = true;
        jdbc.winners = List.of(5L);
        jdbc.refs = List.of("churches/1/members/2/photos/idem-t/p.jpg");
        assertEquals(5L, service.claimPhotoKey(jdbc, 1L, 2L, "k", 9L, "idem-t"));
        assertEquals(1, jdbc.deletes);
        assertEquals(0, jdbc.ledgerUpdates);
    }

    @Test
    void duplicateWithoutTokenHealsLedger() {
        LedgerJdbc jdbc = new LedgerJdbc();
        jdbc.failFirstInsert = true;
        jdbc.winners = List.of(5L);
        jdbc.refs = List.of("churches/1/members/2/photos/random/p.jpg");
        assertEquals(9L, service.claimPhotoKey(jdbc, 1L, 2L, "k", 9L, "idem-t"));
        assertEquals(0, jdbc.deletes);
        assertEquals(1, jdbc.ledgerUpdates);
    }

    @Test
    void duplicateWithMissingRowHealsLedger() {
        LedgerJdbc jdbc = new LedgerJdbc();
        jdbc.failFirstInsert = true;
        jdbc.winners = List.of(5L);
        jdbc.refs = List.of();
        assertEquals(9L, service.claimPhotoKey(jdbc, 1L, 2L, "k", 9L, "idem-t"));
        assertEquals(1, jdbc.ledgerUpdates);
    }

    @Test
    void lookupNeedsCompleteKey() {
        assertTrue(service.lookupPhotoId(null, 2L, "k").isEmpty());
        assertTrue(service.lookupPhotoId(1L, null, "k").isEmpty());
        assertTrue(service.lookupPhotoId(1L, 2L, null).isEmpty());
        assertTrue(service.lookupPhotoId(1L, 2L, "   ").isEmpty());
    }

    @Test
    void storageReferenceSanitizes() {
        assertTrue(service.buildStorageReference(1L, 2L, "t", null)
                .endsWith("/photo"));
        assertTrue(service.buildStorageReference(1L, 2L, "t", "a\\b/c.jpg")
                .endsWith("/c.jpg"));
        assertTrue(service.buildStorageReference(1L, 2L, "t", "   ")
                .endsWith("/photo"));
        assertTrue(service.buildStorageReference(1L, 2L, "t", "my photo!.jpg")
                .endsWith("/my_photo_.jpg"));
        String longName = "a".repeat(200) + ".jpg";
        String ref = service.buildStorageReference(1L, 2L, "t", longName);
        String segment = ref.substring(ref.lastIndexOf('/') + 1);
        assertEquals(128, segment.length());
        assertEquals("churches/1/members/2/photos/t/" + segment, ref);
    }

    @Test
    void acceptedTypesVocabulary() {
        Map<String, String> types = MemberMediaService.acceptedTypes();
        assertEquals("JPG, JPEG, PNG, WEBP", types.get("types"));
        assertEquals("10 KB", types.get("minimum"));
        assertEquals("5 MB", types.get("maximum"));
    }

    @Test
    void sniffMatrix() {
        assertNull(MemberMediaService.sniffContentType(null));
        assertNull(MemberMediaService.sniffContentType(new byte[3]));
        assertNull(MemberMediaService.sniffContentType("plain text".getBytes()));
        assertEquals(MediaAsset.FileType.JPEG,
                MemberMediaService.sniffContentType(jpeg(20)));
        byte[] shortWebp = new byte[11];
        shortWebp[0] = 0x52;
        assertNull(MemberMediaService.sniffContentType(shortWebp));
    }

    @Test
    void familyMatrix() {
        assertTrue(MemberMediaService.sameFamily(
                MediaAsset.FileType.JPG, MediaAsset.FileType.JPEG));
        assertTrue(MemberMediaService.sameFamily(
                MediaAsset.FileType.JPEG, MediaAsset.FileType.JPG));
        assertTrue(MemberMediaService.sameFamily(
                MediaAsset.FileType.PNG, MediaAsset.FileType.PNG));
        assertFalse(MemberMediaService.sameFamily(
                MediaAsset.FileType.JPEG, MediaAsset.FileType.PNG));
        assertFalse(MemberMediaService.sameFamily(
                MediaAsset.FileType.PNG, MediaAsset.FileType.WEBP));
    }

    @Test
    void uploadSniffsPngAndWebpPaths() {
        byte[] png = new byte[20 * 1024];
        png[0] = (byte) 0x89;
        png[1] = 0x50;
        png[2] = 0x4E;
        png[3] = 0x47;
        png[4] = 0x0D;
        png[5] = 0x0A;
        png[6] = 0x1A;
        png[7] = 0x0A;
        UploadResult pngResult = service.upload(new UploadRequest(1L, 2L,
                "image/png", "p.png", png, true, "png-k", false));
        assertEquals("PNG", pngResult.mediaType());
        UploadResult replayed = service.upload(new UploadRequest(1L, 2L,
                "image/png", "p.png", png, true, "png-k", false));
        assertTrue(replayed.replayed());
    }
}
