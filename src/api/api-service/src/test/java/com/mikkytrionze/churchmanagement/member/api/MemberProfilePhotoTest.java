package com.mikkytrionze.churchmanagement.member.api;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.mikkytrionze.churchmanagement.member.MemberTestData;
import com.mikkytrionze.churchmanagement.member.application.service.MemberMediaService;
import com.mikkytrionze.churchmanagement.member.application.service.MemberMediaService.PhotoUploadException;
import com.mikkytrionze.churchmanagement.member.application.service.MemberProfileService;
import com.mikkytrionze.churchmanagement.member.domain.model.MediaAsset;
import com.mikkytrionze.churchmanagement.member.domain.model.Member;
import com.mikkytrionze.churchmanagement.member.domain.model.MemberProfile;
import com.mikkytrionze.churchmanagement.member.domain.repository.MediaAssetRepository;
import com.mikkytrionze.churchmanagement.member.domain.repository.MemberProfileRepository;
import com.mikkytrionze.churchmanagement.member.domain.repository.MemberVerificationStatusRepository;
import com.mikkytrionze.churchmanagement.shared.security.SecurityUtils;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;

/**
 * T019 contract test for {@code POST /api/v1/members/me/profile/photo}.
 *
 * <p>Pins the member-profile OpenAPI contract for the multipart endpoint:
 * accepted types are JPG, JPEG, PNG, and WEBP with matching extension and
 * magic bytes, the size window is 10 KB to 5 MB, and a stored asset is scoped
 * to the principal's church and member. The upload replaces the profile photo
 * reference. Scope comes from server claims only.
 */
class MemberProfilePhotoTest {

    private MemberMediaService media;
    private MediaAssetRepository assets;
    private MemberProfileRepository profiles;
    private MemberVerificationStatusRepository statuses;
    private SecurityUtils security;
    private JdbcTemplate jdbc;
    private MemberProfileController controller;
    private Member member;
    private MemberProfile profile;

    @BeforeEach
    void setUp() {
        media = new MemberMediaService();
        assets = mock(MediaAssetRepository.class);
        profiles = mock(MemberProfileRepository.class);
        statuses = mock(MemberVerificationStatusRepository.class);
        security = mock(SecurityUtils.class);
        jdbc = mock(JdbcTemplate.class);
        MemberTestData.Seed seed = MemberTestData.standardMember().build();
        member = seed.member();
        profile = seed.profile();
        when(security.getLoggedInUser()).thenReturn(member);
        when(statuses.findById(member.getId())).thenReturn(Optional.empty());
        when(profiles.findByMemberId(member.getId())).thenReturn(Optional.of(profile));
        when(profiles.saveAndFlush(any())).thenAnswer(inv -> inv.getArgument(0));
        when(assets.saveAndFlush(any())).thenAnswer(inv -> {
            MediaAsset asset = inv.getArgument(0);
            asset.setId(55L);
            return asset;
        });
        controller = new MemberProfileController(mock(MemberProfileService.class), media,
                assets, profiles, statuses, security, jdbc);
    }

    private static byte[] jpeg(int size) {
        byte[] bytes = new byte[size];
        bytes[0] = (byte) 0xFF;
        bytes[1] = (byte) 0xD8;
        bytes[2] = (byte) 0xFF;
        bytes[3] = (byte) 0xE0;
        return bytes;
    }

    private static MockMultipartFile jpg(int size) {
        return new MockMultipartFile("file", "passport.jpg", "image/jpeg", jpeg(size));
    }

    @Test
    void validJpegIsStoredInTenantScopeAndLinkedToTheProfile() {
        var response = controller.uploadPhoto(jpg(20 * 1024), true, null);

        assertEquals(HttpStatus.CREATED, response.getStatusCode());
        assertEquals(55L, response.getBody().get("photoId"));
        assertEquals(20 * 1024, response.getBody().get("sizeBytes"));
        assertEquals("JPEG", response.getBody().get("mediaType"));
        ArgumentCaptor<MediaAsset> saved = ArgumentCaptor.forClass(MediaAsset.class);
        verify(assets).saveAndFlush(saved.capture());
        MediaAsset asset = saved.getValue();
        assertEquals(MemberTestData.CHURCH_ID, asset.getChurch().getId());
        assertEquals(member.getId(), asset.getOwnerMember().getId());
        assertTrue(asset.getStorageReference()
                .startsWith("churches/1/members/1001/photos/"));
        assertEquals(MediaAsset.UploadState.STAGED, asset.getUploadState());
        assertEquals(55L, profile.getPhotoAssetId());
        verify(profiles).saveAndFlush(profile);
    }

    @Test
    void unsupportedTypeIsRejected415ListingAcceptedTypes() {
        MockMultipartFile text = new MockMultipartFile("file", "notes.txt", "text/plain",
                "not a photo".getBytes());

        PhotoUploadException thrown = assertThrows(PhotoUploadException.class,
                () -> controller.uploadPhoto(text, true, null));

        assertEquals(415, thrown.getHttpStatus());
        assertEquals("UNSUPPORTED_MEDIA_TYPE", thrown.getCode());
        assertTrue(thrown.getMessage().contains("JPG"));
        verify(assets, never()).saveAndFlush(any());
    }

    @Test
    void extensionAndMagicBytesMustMatchTheDeclaredType() {
        MockMultipartFile wrongExtension = new MockMultipartFile("file", "passport.jpg",
                "image/png", jpeg(20 * 1024));
        MockMultipartFile wrongMagic = new MockMultipartFile("file", "passport.jpg",
                "image/jpeg", "plain text body".getBytes());

        assertEquals(415, assertThrows(PhotoUploadException.class,
                () -> controller.uploadPhoto(wrongExtension, true, null)).getHttpStatus());
        assertEquals(415, assertThrows(PhotoUploadException.class,
                () -> controller.uploadPhoto(wrongMagic, true, null)).getHttpStatus());
        verify(assets, never()).saveAndFlush(any());
    }

    @Test
    void oversizedFileIsRejected413() {
        PhotoUploadException thrown = assertThrows(PhotoUploadException.class,
                () -> controller.uploadPhoto(jpg(MediaAsset.MAX_FILE_SIZE_BYTES + 1), true,
                        null));

        assertEquals(413, thrown.getHttpStatus());
        assertEquals("FILE_TOO_LARGE", thrown.getCode());
        assertTrue(thrown.getMessage().contains("5 MB"));
        verify(assets, never()).saveAndFlush(any());
    }

    @Test
    void undersizedFileIsRejected422() {
        PhotoUploadException thrown = assertThrows(PhotoUploadException.class,
                () -> controller.uploadPhoto(jpg(1024), true, null));

        assertEquals(422, thrown.getHttpStatus());
        assertEquals("VALIDATION_FAILED", thrown.getCode());
        assertTrue(thrown.getMessage().contains("10 KB"));
        verify(assets, never()).saveAndFlush(any());
    }

    @Test
    void consentIsRequiredBeforeStorage() {
        PhotoUploadException thrown = assertThrows(PhotoUploadException.class,
                () -> controller.uploadPhoto(jpg(20 * 1024), false, null));

        assertEquals(422, thrown.getHttpStatus());
        assertTrue(thrown.getFields().containsKey("consent"));
        verify(assets, never()).saveAndFlush(any());
    }

    @Test
    void foreignChurchProfileIsNeverLinked() {
        profile.setChurchId(MemberTestData.OTHER_CHURCH_ID);

        var response = controller.uploadPhoto(jpg(20 * 1024), true, null);

        assertEquals(HttpStatus.CREATED, response.getStatusCode());
        assertNull(profile.getPhotoAssetId());
        verify(profiles, never()).saveAndFlush(any());
    }

    @Test
    void uploadSucceedsWhenTheMemberHasNoProfileRow() {
        when(profiles.findByMemberId(member.getId())).thenReturn(Optional.empty());

        var response = controller.uploadPhoto(jpg(20 * 1024), true, null);

        assertEquals(HttpStatus.CREATED, response.getStatusCode());
        assertEquals(55L, response.getBody().get("photoId"));
        verify(profiles, never()).saveAndFlush(any());
    }
}
