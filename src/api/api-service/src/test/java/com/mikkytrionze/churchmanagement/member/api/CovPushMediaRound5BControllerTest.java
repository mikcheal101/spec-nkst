package com.mikkytrionze.churchmanagement.member.api;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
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
import java.lang.reflect.Method;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;

/**
 * T081 round-5: pins reachable {@link MemberProfileController} misses.
 * The SHA-256 catch (lines 464-465) is documented dead: the JDK always
 * provides SHA-256, so {@code NoSuchAlgorithmException} cannot be forced
 * without bytecode manipulation.
 */
class CovPushMediaRound5BControllerTest {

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
    void requireMemberNullAndChurchlessDenied() {
        Fixture fixture = new Fixture();
        when(fixture.security.getLoggedInUser()).thenReturn(null);
        MemberProfileController ctl = new MemberProfileController(fixture.profiles,
                fixture.media, fixture.assets, fixture.holder, fixture.statuses,
                fixture.security, fixture.jdbc);
        assertThrows(MemberProfileService.UnauthenticatedException.class,
                () -> ctl.uploadPhoto(file(), true, null));

        Member churchless = member();
        churchless.setChurch(null);
        when(fixture.security.getLoggedInUser()).thenReturn(churchless);
        assertThrows(MemberProfileService.UnauthenticatedException.class,
                () -> ctl.uploadPhoto(file(), true, null));

        Member noChurchId = member();
        noChurchId.setChurch(new Church());
        when(fixture.security.getLoggedInUser()).thenReturn(noChurchId);
        assertThrows(MemberProfileService.UnauthenticatedException.class,
                () -> ctl.uploadPhoto(file(), true, null));
    }

    @Test
    void requireMemberRuntimeFailureDenied() {
        Fixture fixture = new Fixture();
        when(fixture.security.getLoggedInUser()).thenThrow(new RuntimeException("db down"));
        MemberProfileController ctl = new MemberProfileController(fixture.profiles,
                fixture.media, fixture.assets, fixture.holder, fixture.statuses,
                fixture.security, fixture.jdbc);
        assertThrows(MemberProfileService.UnauthenticatedException.class,
                () -> ctl.uploadPhoto(file(), true, null));
    }

    @Test
    void migrateNullCurrentFallsThroughToFresh() {
        Fixture fixture = new Fixture();
        fixture.jdbc.legacy = List.of(5L);
        fixture.jdbc.current = null;
        when(fixture.media.upload(any())).thenReturn(validated());
        when(fixture.media.buildStagedAsset(any(), any(), any(), anyInt(), anyString()))
                .thenReturn(asset(0L, 42L, "durable"));
        when(fixture.assets.saveAndFlush(any())).thenReturn(asset(11L, 42L, "durable"));
        when(fixture.media.claimPhotoKey(any(), eq(7L), eq(42L), eq("k1"),
                eq(11L), anyString())).thenReturn(11L);
        when(fixture.assets.findById(11L)).thenReturn(Optional.of(asset(11L, 42L, "durable")));
        var response = fixture.controller().uploadPhoto(file(), true, "k1");
        assertEquals(HttpStatus.CREATED, response.getStatusCode());
        assertEquals(11L, response.getBody().get("photoId"));
    }

    @Test
    void migrateSlashOnlyReferenceUsesPhotoFallback() {
        Fixture fixture = new Fixture();
        fixture.jdbc.legacy = List.of(5L);
        fixture.jdbc.current = "/";
        when(fixture.media.upload(any())).thenReturn(validated());
        when(fixture.assets.findById(5L)).thenReturn(Optional.of(asset(5L, 42L, "x")));
        var response = fixture.controller().uploadPhoto(file(), true, "k1");
        assertEquals(HttpStatus.CREATED, response.getStatusCode());
        assertEquals(5L, response.getBody().get("photoId"));
    }

    @Test
    void blankKeyGoesUnkeyed() {
        Fixture fixture = new Fixture();
        fixture.controller();
        when(fixture.statuses.findById(42L)).thenReturn(Optional.empty());
        when(fixture.media.upload(any())).thenReturn(validated());
        when(fixture.media.buildStagedAsset(any(), any(), any(), anyInt(), anyString()))
                .thenReturn(asset(0L, 42L, "ref-a"));
        when(fixture.assets.saveAndFlush(any())).thenReturn(asset(3L, 42L, "ref-a"));
        var response = fixture.controller().uploadPhoto(file(), true, "   ");
        assertEquals(HttpStatus.CREATED, response.getStatusCode());
        assertEquals(3L, response.getBody().get("photoId"));
        verify(fixture.assets, times(1)).saveAndFlush(any());
    }

    @Test
    void scopedPhotoKeyReflectionBranches() throws Exception {
        Fixture fixture = new Fixture();
        MemberProfileController ctl = fixture.controller();
        Method scoped = MemberProfileController.class.getDeclaredMethod("scopedPhotoKey",
                Long.class, Long.class, String.class);
        scoped.setAccessible(true);
        assertNull(scoped.invoke(ctl, null, 42L, "k"));
        assertNull(scoped.invoke(ctl, 7L, null, "k"));
        assertNull(scoped.invoke(ctl, 7L, 42L, (Object) null));
        assertNull(scoped.invoke(ctl, 7L, 42L, "  "));
        assertEquals("7:42:k", scoped.invoke(ctl, 7L, 42L, "  k "));
    }

    @Test
    void trailingSegmentReflectionBranches() throws Exception {
        Fixture fixture = new Fixture();
        MemberProfileController ctl = fixture.controller();
        Method trailing = MemberProfileController.class.getDeclaredMethod("trailingSegment",
                String.class);
        trailing.setAccessible(true);
        assertEquals("p.jpg", trailing.invoke(ctl, "churches/7/members/42/photos/tok/p.jpg"));
        assertEquals("legacyname.jpg", trailing.invoke(ctl, "legacyname.jpg"));
        assertEquals("photo", trailing.invoke(ctl, "ref/"));
        assertEquals("photo", trailing.invoke(ctl, "/"));
    }

    @Test
    void escapeLikeAndTokenDeterminism() throws Exception {
        Fixture fixture = new Fixture();
        fixture.jdbc.ids = List.of(7L);
        when(fixture.media.upload(any())).thenReturn(validated());
        when(fixture.assets.findById(7L)).thenReturn(Optional.of(asset(7L, 42L, "ledger")));
        when(fixture.media.claimPhotoKey(any(), eq(7L), eq(42L), eq("a%b_c!d"),
                eq(7L), anyString())).thenReturn(7L);
        var response = fixture.controller().uploadPhoto(file(), true, "a%b_c!d");
        assertEquals(7L, response.getBody().get("photoId"));
        assertTrue(fixture.jdbc.lastPrefix.startsWith("churches/7/members/42/photos/idem-"));
        assertTrue(fixture.jdbc.lastPrefix.endsWith("/%"));
        Method escape = MemberProfileController.class.getDeclaredMethod("escapeLike",
                String.class);
        escape.setAccessible(true);
        assertEquals("a!%b!_c!!d", escape.invoke(fixture.controller(), "a%b_c!d"));

        Method token = MemberProfileController.class.getDeclaredMethod("photoTokenForKey",
                String.class);
        token.setAccessible(true);
        String first = (String) token.invoke(fixture.controller(), "7:42:k1");
        String second = (String) token.invoke(fixture.controller(), "7:42:k1");
        assertEquals(first, second);
        assertTrue(first.startsWith("idem-"));
        assertNotEquals(first, token.invoke(fixture.controller(), "7:42:k2"));
    }
}
