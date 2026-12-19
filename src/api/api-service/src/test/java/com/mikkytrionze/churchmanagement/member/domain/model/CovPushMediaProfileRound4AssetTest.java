package com.mikkytrionze.churchmanagement.member.domain.model;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.mikkytrionze.churchmanagement.church.domain.model.Church;
import com.mikkytrionze.churchmanagement.member.domain.enums.Gender;
import org.junit.jupiter.api.Test;

/**
 * Behavioral coverage for media-asset ownership, lifecycle and invariants.
 */
class CovPushMediaProfileRound4AssetTest {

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

    private static MediaAsset asset(Member owner, Church church, int size, String ref) {
        return MediaAsset.builder().ownerMember(owner).church(church)
                .fileType(MediaAsset.FileType.JPEG).fileSizeBytes(size)
                .storageReference(ref).consentFlag(true).build();
    }

    @Test
    void constantsPinContractBounds() {
        assertEquals(10 * 1024, MediaAsset.MIN_FILE_SIZE_BYTES);
        assertEquals(5 * 1024 * 1024, MediaAsset.MAX_FILE_SIZE_BYTES);
        assertEquals(4, MediaAsset.ACCEPTED_FILE_TYPES.size());
        assertTrue(MediaAsset.ACCEPTED_FILE_TYPES.contains("JPEG"));
    }

    @Test
    void belongsToHappyPath() {
        assertTrue(asset(member(11L, 1L), church(1L), 64 * 1024, "ref").belongsTo(1L, 11L));
    }

    @Test
    void belongsToRejectsNulls() {
        MediaAsset full = asset(member(11L, 1L), church(1L), 64 * 1024, "ref");
        assertFalse(full.belongsTo(null, 11L));
        assertFalse(full.belongsTo(1L, null));
        MediaAsset noChurch = asset(member(11L, 1L), church(1L), 64 * 1024, "ref");
        noChurch.setChurch(null);
        assertFalse(noChurch.belongsTo(1L, 11L));
        MediaAsset noOwner = asset(member(11L, 1L), church(1L), 64 * 1024, "ref");
        noOwner.setOwnerMember(null);
        assertFalse(noOwner.belongsTo(1L, 11L));
    }

    @Test
    void belongsToRejectsMismatch() {
        MediaAsset full = asset(member(11L, 1L), church(1L), 64 * 1024, "ref");
        assertFalse(full.belongsTo(2L, 11L));
        assertFalse(full.belongsTo(1L, 12L));
    }

    @Test
    void attachIsIdempotent() {
        MediaAsset staged = asset(member(11L, 1L), church(1L), 64 * 1024, "ref");
        assertEquals(MediaAsset.UploadState.STAGED, staged.getUploadState());
        assertFalse(staged.isAttached());
        staged.attach();
        assertTrue(staged.isAttached());
        staged.attach();
        assertTrue(staged.isAttached());
    }

    @Test
    void defaultsPinShape() {
        MediaAsset staged = asset(member(11L, 1L), church(1L), 64 * 1024, "ref");
        assertEquals(MediaAsset.AssetType.PASSPORT_PHOTO, staged.getAssetType());
        assertEquals(MediaAsset.UploadState.STAGED, staged.getUploadState());
    }

    @Test
    void invariantsRejectMissingOwnerAndChurch() {
        MediaAsset noOwner = asset(member(11L, 1L), church(1L), 64 * 1024, "ref");
        noOwner.setOwnerMember(null);
        assertThrows(IllegalStateException.class, noOwner::validateInvariants);
        MediaAsset noChurch = asset(member(11L, 1L), church(1L), 64 * 1024, "ref");
        noChurch.setChurch(null);
        assertThrows(IllegalStateException.class, noChurch::validateInvariants);
    }

    @Test
    void invariantsRejectMissingTypeAndBadSize() {
        MediaAsset noType = asset(member(11L, 1L), church(1L), 64 * 1024, "ref");
        noType.setFileType(null);
        assertThrows(IllegalStateException.class, noType::validateInvariants);
        MediaAsset noSize = asset(member(11L, 1L), church(1L), 64 * 1024, "ref");
        noSize.setFileSizeBytes(null);
        assertThrows(IllegalStateException.class, noSize::validateInvariants);
        MediaAsset small = asset(member(11L, 1L), church(1L), 100, "ref");
        assertThrows(IllegalStateException.class, small::validateInvariants);
        MediaAsset big = asset(member(11L, 1L), church(1L),
                MediaAsset.MAX_FILE_SIZE_BYTES + 1, "ref");
        assertThrows(IllegalStateException.class, big::validateInvariants);
    }

    @Test
    void invariantsRejectBadReference() {
        MediaAsset nullRef = asset(member(11L, 1L), church(1L), 64 * 1024, "ref");
        nullRef.setStorageReference(null);
        assertThrows(IllegalStateException.class, nullRef::validateInvariants);
        MediaAsset blankRef = asset(member(11L, 1L), church(1L), 64 * 1024, "ref");
        blankRef.setStorageReference("   ");
        assertThrows(IllegalStateException.class, blankRef::validateInvariants);
    }

    @Test
    void invariantsAcceptValid() {
        assertDoesNotThrow(
                () -> asset(member(11L, 1L), church(1L), 64 * 1024, "ref")
                        .validateInvariants());
    }
}
