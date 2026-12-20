package com.mikkytrionze.churchmanagement.member.api;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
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
import com.mikkytrionze.churchmanagement.member.application.service.MemberMediaService.UploadResult;
import com.mikkytrionze.churchmanagement.member.application.service.MemberProfileService;
import com.mikkytrionze.churchmanagement.member.domain.enums.Gender;
import com.mikkytrionze.churchmanagement.member.domain.model.MediaAsset;
import com.mikkytrionze.churchmanagement.member.domain.model.Member;
import com.mikkytrionze.churchmanagement.member.domain.repository.MediaAssetRepository;
import com.mikkytrionze.churchmanagement.member.domain.repository.MemberProfileRepository;
import com.mikkytrionze.churchmanagement.member.domain.repository.MemberVerificationStatusRepository;
import com.mikkytrionze.churchmanagement.shared.security.SecurityUtils;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;

/**
 * Behavioral coverage for the keyed photo paths: legacy migration and
 * database winner arbitration.
 */
class CovPushMediaProfileRound4PhotoLedgerTest {

    static final class FindJdbc extends JdbcTemplate {
        List<Long> ids = List.of();
        List<Long> legacy = List.of();
        String current;
        int claimResult = 1;

        @Override
        @SuppressWarnings("unchecked")
        public <T> List<T> queryForList(String sql, Class<T> type, Object... args) {
            if (sql.contains("NOT LIKE")) {
                return (List<T>) legacy;
            }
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
            when(statuses.findById(42L)).thenReturn(Optional.empty());
            return new MemberProfileController(profiles, media, assets, holder,
                    statuses, security, jdbc);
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

    @Test
    void keyedMigrateHappy() {
        Fixture fixture = new Fixture();
        fixture.jdbc.legacy = List.of(5L);
        fixture.jdbc.current = "churches/7/members/42/photos/random/p.jpg";
        when(fixture.media.upload(any())).thenReturn(validated());
        when(fixture.assets.findById(5L)).thenReturn(Optional.of(asset(5L, 42L, "random")));
        var response = fixture.controller().uploadPhoto(file(), true, "k1");
        assertEquals(HttpStatus.CREATED, response.getStatusCode());
        assertEquals(5L, response.getBody().get("photoId"));
        verify(fixture.assets, never()).saveAndFlush(any());
    }

    @Test
    void keyedMigrateCohortsFallThrough() {
        Fixture fixture = new Fixture();
        when(fixture.media.upload(any())).thenReturn(validated());
        when(fixture.media.buildStagedAsset(any(), any(), any(), anyInt(), anyString()))
                .thenReturn(asset(0L, 42L, "durable"));
        when(fixture.assets.saveAndFlush(any())).thenReturn(asset(11L, 42L, "durable"));
        when(fixture.media.claimPhotoKey(any(), eq(7L), eq(42L), eq("k1"),
                eq(11L), anyString())).thenReturn(11L);
        when(fixture.assets.findById(11L)).thenReturn(Optional.of(asset(11L, 42L, "durable")));
        MemberProfileController ctl = fixture.controller();
        fixture.jdbc.legacy = List.of(5L, 6L);
        assertEquals(11L, ctl.uploadPhoto(file(), true, "k1").getBody().get("photoId"));
        fixture.jdbc.legacy = List.of(5L);
        fixture.jdbc.current = "   ";
        assertEquals(11L, ctl.uploadPhoto(file(), true, "k1").getBody().get("photoId"));
        fixture.jdbc.current = "churches/7/members/42/photos/random/p.jpg";
        fixture.jdbc.claimResult = 0;
        assertEquals(11L, ctl.uploadPhoto(file(), true, "k1").getBody().get("photoId"));
    }

    @Test
    void keyedMigrateNoSlashRef() {
        Fixture fixture = new Fixture();
        fixture.jdbc.legacy = List.of(5L);
        fixture.jdbc.current = "legacyname.jpg";
        when(fixture.media.upload(any())).thenReturn(validated());
        when(fixture.assets.findById(5L)).thenReturn(Optional.of(asset(5L, 42L, "legacyname")));
        var response = fixture.controller().uploadPhoto(file(), true, "k1");
        assertEquals(5L, response.getBody().get("photoId"));
    }

    @Test
    void keyedFreshWinnerBranches() {
        Fixture fixture = new Fixture();
        when(fixture.media.upload(any())).thenReturn(validated());
        when(fixture.media.buildStagedAsset(any(), any(), any(), anyInt(), anyString()))
                .thenReturn(asset(0L, 42L, "durable"));
        when(fixture.assets.saveAndFlush(any())).thenReturn(asset(11L, 42L, "durable"));
        when(fixture.media.claimPhotoKey(any(), eq(7L), eq(42L), eq("k1"),
                eq(11L), anyString())).thenReturn(7L);
        when(fixture.assets.findById(7L)).thenReturn(Optional.empty());
        MemberProfileController ctl = fixture.controller();
        assertEquals(11L, ctl.uploadPhoto(file(), true, "k1").getBody().get("photoId"));
        when(fixture.assets.findById(7L)).thenReturn(Optional.of(asset(7L, 42L, "winner")));
        assertEquals(7L, ctl.uploadPhoto(file(), true, "k1").getBody().get("photoId"));
    }

    @Test
    void photoBodyNullFileType() {
        Fixture fixture = new Fixture();
        fixture.jdbc.ids = List.of(7L);
        when(fixture.media.upload(any())).thenReturn(validated());
        MediaAsset typeless = asset(7L, 42L, "ledger");
        typeless.setFileType(null);
        when(fixture.assets.findById(7L)).thenReturn(Optional.of(typeless));
        when(fixture.media.claimPhotoKey(any(), eq(7L), eq(42L), eq("k1"),
                eq(7L), anyString())).thenReturn(7L);
        var response = fixture.controller().uploadPhoto(file(), true, "k1");
        assertNull(response.getBody().get("mediaType"));
        assertEquals("ledger", response.getBody().get("storageReference"));
    }
}
