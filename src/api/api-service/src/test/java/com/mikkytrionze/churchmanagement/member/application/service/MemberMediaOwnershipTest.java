package com.mikkytrionze.churchmanagement.member.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.mikkytrionze.churchmanagement.church.domain.model.Church;
import com.mikkytrionze.churchmanagement.member.application.service.MemberMediaService.PhotoUploadException;
import com.mikkytrionze.churchmanagement.member.application.service.MemberMediaService.UploadRequest;
import com.mikkytrionze.churchmanagement.member.application.service.MemberMediaService.UploadResult;
import com.mikkytrionze.churchmanagement.member.domain.enums.Gender;
import com.mikkytrionze.churchmanagement.member.domain.model.MediaAsset;
import com.mikkytrionze.churchmanagement.member.domain.model.Member;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * T113 (019-member-mobile-onboarding, FR-109/FR-110): pins the media ownership
 * guards. Every media read must pass {@link MemberMediaService#requireOwnershipForRead}
 * and every write {@link MemberMediaService#requireOwnershipForWrite}/
 * {@link MemberMediaService#attachOwnedPhoto}: a foreign owner or a foreign
 * church is denied with {@code 403 CROSS_CHURCH_DENIED}, a missing asset with
 * {@code 404 NOT_FOUND}. Also pins the T115 same-process idempotency ledger:
 * {@code lookupPhotoId} replays the first {@code photoId} for a completed key
 * within the same process (cross-restart durability belongs to the controller
 * persisted-asset ledger, see the service javadoc).
 */
class MemberMediaOwnershipTest {

    private MemberMediaService mediaService;
    private Church churchA;
    private Church churchB;
    private Member owner;
    private Member stranger;
    private MediaAsset asset;

    @BeforeEach
    void setUp() {
        mediaService = new MemberMediaService();
        churchA = Church.builder().name("Ownership A").address("1 Own Way")
                .status("ACTIVE").churchType("PARENT").build();
        churchA.setId(1L);
        churchB = Church.builder().name("Ownership B").address("2 Own Way")
                .status("ACTIVE").churchType("PARENT").build();
        churchB.setId(2L);
        owner = Member.builder().tel("+234800000001").firstName("Own").lastName("Er")
                .emailAddress("owner@example.test").gender(Gender.MALE)
                .church(churchA).userId(11L).build();
        owner.setId(11L);
        stranger = Member.builder().tel("+234800000002").firstName("Stran").lastName("Ger")
                .emailAddress("stranger@example.test").gender(Gender.FEMALE)
                .church(churchA).userId(12L).build();
        stranger.setId(12L);
        asset = MediaAsset.builder().ownerMember(owner).church(churchA)
                .fileType(MediaAsset.FileType.JPEG).fileSizeBytes(64 * 1024)
                .storageReference("churches/1/members/11/photos/asset/passport.jpg")
                .consentFlag(true).build();
    }

    @Test
    void readGuard_allowsOwnerInOwnChurch() {
        assertThat(mediaService.requireOwnershipForRead(asset, 1L, 11L)).isSameAs(asset);
    }

    @Test
    void readGuard_deniesForeignOwnerWith403() {
        assertThatThrownBy(
                () -> mediaService.requireOwnershipForRead(asset, 1L, stranger.getId()))
                .isInstanceOf(PhotoUploadException.class)
                .satisfies(thrown -> {
                    PhotoUploadException denied = (PhotoUploadException) thrown;
                    assertThat(denied.getHttpStatus()).isEqualTo(403);
                    assertThat(denied.getCode()).isEqualTo("CROSS_CHURCH_DENIED");
                });
    }

    @Test
    void readGuard_deniesForeignChurchWith403() {
        assertThatThrownBy(() -> mediaService.requireOwnershipForRead(asset, 2L, 11L))
                .isInstanceOf(PhotoUploadException.class)
                .satisfies(thrown -> {
                    PhotoUploadException denied = (PhotoUploadException) thrown;
                    assertThat(denied.getHttpStatus()).isEqualTo(403);
                    assertThat(denied.getCode()).isEqualTo("CROSS_CHURCH_DENIED");
                });
    }

    @Test
    void readGuard_missingAssetIs404() {
        assertThatThrownBy(() -> mediaService.requireOwnershipForRead(null, 1L, 11L))
                .isInstanceOf(PhotoUploadException.class)
                .satisfies(thrown -> assertThat(
                        ((PhotoUploadException) thrown).getHttpStatus()).isEqualTo(404));
    }

    @Test
    void writeGuard_deniesForeignOwnerWith403() {
        assertThatThrownBy(
                () -> mediaService.requireOwnershipForWrite(asset, 1L, stranger.getId()))
                .isInstanceOf(PhotoUploadException.class)
                .satisfies(thrown -> {
                    PhotoUploadException denied = (PhotoUploadException) thrown;
                    assertThat(denied.getHttpStatus()).isEqualTo(403);
                    assertThat(denied.getCode()).isEqualTo("CROSS_CHURCH_DENIED");
                });
    }

    @Test
    void attachOwnedPhoto_attachesOwnedAndDeniesForeign() {
        assertThat(asset.isAttached()).isFalse();
        assertThat(mediaService.attachOwnedPhoto(asset, 1L, 11L)).isSameAs(asset);
        assertThat(asset.isAttached()).isTrue();

        MediaAsset foreign = MediaAsset.builder().ownerMember(owner).church(churchA)
                .fileType(MediaAsset.FileType.JPEG).fileSizeBytes(64 * 1024)
                .storageReference("churches/1/members/11/photos/other/passport.jpg")
                .consentFlag(true).build();
        assertThatThrownBy(() -> mediaService.attachOwnedPhoto(foreign, 1L, stranger.getId()))
                .isInstanceOf(PhotoUploadException.class)
                .satisfies(thrown -> assertThat(
                        ((PhotoUploadException) thrown).getCode())
                        .isEqualTo("CROSS_CHURCH_DENIED"));
        assertThat(foreign.isAttached()).isFalse();
    }

    @Test
    void serviceLedger_replaysFirstPhotoIdForCompletedKeySameProcess() {
        UploadRequest request = new UploadRequest(1L, 11L, "image/jpeg", "passport.jpg",
                jpegBytes(20 * 1024), true, "ledger-key-001", false);
        UploadResult first = mediaService.upload(request);
        assertThat(first.replayed()).isFalse();

        UploadResult replayed = mediaService.upload(request);
        assertThat(replayed.replayed()).isTrue();
        assertThat(replayed.photoId()).isEqualTo(first.photoId());

        Optional<String> lookedUp = mediaService.lookupPhotoId(1L, 11L, "ledger-key-001");
        assertThat(lookedUp).contains(first.photoId());

        assertThat(mediaService.lookupPhotoId(1L, stranger.getId(), "ledger-key-001"))
                .as("ledger is tenant-scoped: another owner replays nothing")
                .isEmpty();
    }

    private byte[] jpegBytes(int size) {
        byte[] bytes = new byte[size];
        bytes[0] = (byte) 0xFF;
        bytes[1] = (byte) 0xD8;
        bytes[2] = (byte) 0xFF;
        bytes[3] = (byte) 0xE0;
        return bytes;
    }
}
