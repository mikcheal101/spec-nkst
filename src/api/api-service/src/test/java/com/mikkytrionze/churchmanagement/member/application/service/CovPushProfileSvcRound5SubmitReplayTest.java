package com.mikkytrionze.churchmanagement.member.application.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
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
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.Types;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.PreparedStatementCreator;
import org.springframework.jdbc.support.KeyHolder;

/**
 * Behavioral coverage for P4 submit replay guards, lock/status matrix,
 * actor attribution and the submit-audit write shape.
 */
class CovPushProfileSvcRound5SubmitReplayTest {

    static class SubmitJdbc extends JdbcTemplate {
        Connection connection;
        boolean addKey = true;
        int attachResult = 1;

        @Override
        public int update(String sql, Object... args) {
            return attachResult;
        }

        @Override
        public int update(PreparedStatementCreator creator, KeyHolder keys) {
            if (connection != null) {
                try {
                    creator.createPreparedStatement(connection);
                } catch (Exception failed) {
                    throw new RuntimeException(failed);
                }
            }
            if (addKey) {
                keys.getKeyList().add(Map.of("GENERATED_KEY", 77L));
            }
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
    void nullBodyRequiresKey() {
        Fixture fixture = new Fixture();
        when(fixture.security.getLoggedInUser()).thenReturn(fixture.member);
        when(fixture.statuses.findById(42L)).thenReturn(Optional.empty());
        MemberProfileService.ProfileValidationException thrown = assertThrows(
                MemberProfileService.ProfileValidationException.class,
                () -> fixture.svc().submitProfile(null));
        assertTrue(thrown.getFields().containsKey("idempotencyKey"));
        verify(fixture.profiles, never()).saveAndFlush(any());
    }

    @Test
    void keyMismatchFallsThroughToSubmit() {
        Fixture fixture = ready("k-1", LocalDateTime.of(2026, 1, 2, 3, 4, 5));
        MemberProfile existing = new MemberProfile();
        existing.setId(9L);
        existing.setIdempotencyKey("other");
        existing.setCompletionFlag(true);
        when(fixture.profiles.findByMemberId(42L)).thenReturn(Optional.of(existing));
        Map<String, Object> result = fixture.svc().submitProfile(fullBody("k-1"));
        assertEquals(9L, result.get("profileId"));
        verify(fixture.profiles).saveAndFlush(any());
    }

    @Test
    void sameKeyNonPendingFallsThrough() {
        Fixture fixture = ready("k-1", LocalDateTime.of(2026, 1, 2, 3, 4, 5));
        MemberProfile existing = new MemberProfile();
        existing.setId(9L);
        existing.setIdempotencyKey("k-1");
        existing.setCompletionFlag(true);
        when(fixture.profiles.findByMemberId(42L)).thenReturn(Optional.of(existing));
        MemberVerificationStatus onboarding = MemberVerificationStatus.builder()
                .memberId(42L).status(MemberVerificationStatus.ONBOARDING_INCOMPLETE).build();
        when(fixture.statuses.findById(42L)).thenReturn(Optional.of(onboarding));
        Map<String, Object> result = fixture.svc().submitProfile(fullBody("k-1"));
        assertEquals(9L, result.get("profileId"));
        verify(fixture.profiles).saveAndFlush(any());
    }

    @Test
    void sameKeyPendingFlagFalseLocks() {
        Fixture fixture = ready("k-1", LocalDateTime.of(2026, 1, 2, 3, 4, 5));
        MemberProfile existing = new MemberProfile();
        existing.setId(9L);
        existing.setIdempotencyKey("k-1");
        existing.setCompletionFlag(false);
        when(fixture.profiles.findByMemberId(42L)).thenReturn(Optional.of(existing));
        MemberVerificationStatus pending = MemberVerificationStatus.builder()
                .memberId(42L).status(MemberVerificationStatus.PENDING_VERIFICATION).build();
        when(fixture.statuses.findById(42L)).thenReturn(Optional.of(pending));
        MemberProfileService.ProfileLockedException thrown = assertThrows(
                MemberProfileService.ProfileLockedException.class,
                () -> fixture.svc().submitProfile(fullBody("k-1")));
        assertTrue(thrown.getMessage().contains("pending_verification"));
        verify(fixture.profiles, never()).saveAndFlush(any());
    }

    @Test
    void verifiedStatusLocksSubmit() {
        Fixture fixture = new Fixture();
        when(fixture.security.getLoggedInUser()).thenReturn(fixture.member);
        when(fixture.statuses.findById(42L)).thenReturn(Optional.of(
                MemberVerificationStatus.builder().memberId(42L)
                        .status(MemberVerificationStatus.VERIFIED).build()));
        when(fixture.profiles.findByMemberId(42L)).thenReturn(Optional.empty());
        MemberProfileService.ProfileLockedException thrown = assertThrows(
                MemberProfileService.ProfileLockedException.class,
                () -> fixture.svc().submitProfile(fullBody("k-1")));
        assertTrue(thrown.getMessage().contains("verified"));
        verify(fixture.profiles, never()).saveAndFlush(any());
    }

    @Test
    void upsertUsesSecurityActorWhenPresent() {
        Fixture fixture = ready("k-1", LocalDateTime.of(2026, 1, 2, 3, 4, 5));
        when(fixture.security.getCurrentUserIdOrNull()).thenReturn(99L);
        MemberVerificationStatus row = MemberVerificationStatus.builder()
                .memberId(42L).status(MemberVerificationStatus.ONBOARDING_INCOMPLETE).build();
        when(fixture.statuses.findById(42L)).thenReturn(Optional.of(row));
        fixture.svc().submitProfile(fullBody("k-1"));
        assertEquals(99L, row.getActorId());
    }

    @Test
    void upsertFallsBackToMemberUserId() {
        Fixture fixture = ready("k-1", LocalDateTime.of(2026, 1, 2, 3, 4, 5));
        when(fixture.security.getCurrentUserIdOrNull()).thenReturn(null);
        MemberVerificationStatus row = MemberVerificationStatus.builder()
                .memberId(42L).status(MemberVerificationStatus.ONBOARDING_INCOMPLETE).build();
        when(fixture.statuses.findById(42L)).thenReturn(Optional.of(row));
        fixture.svc().submitProfile(fullBody("k-1"));
        assertEquals(90L, row.getActorId());
    }

    @Test
    void auditWriteBindsNullActorAsNull() throws Exception {
        Fixture fixture = ready("k-1", LocalDateTime.of(2026, 1, 2, 3, 4, 5));
        fixture.member.setUserId(null);
        when(fixture.security.getCurrentUserIdOrNull()).thenReturn(null);
        Connection connection = mock(Connection.class);
        PreparedStatement statement = mock(PreparedStatement.class);
        when(connection.prepareStatement(anyString(), anyInt())).thenReturn(statement);
        fixture.jdbc.connection = connection;
        Map<String, Object> result = fixture.svc().submitProfile(fullBody("k-1"));
        assertEquals(9L, result.get("profileId"));
        verify(statement).setNull(2, Types.BIGINT);
        verify(statement).setLong(3, 42L);
        verify(statement).setLong(4, 7L);
    }

    @Test
    void auditWithoutGeneratedKeyFails() {
        Fixture fixture = ready("k-1", LocalDateTime.of(2026, 1, 2, 3, 4, 5));
        fixture.jdbc.addKey = false;
        IllegalStateException thrown = assertThrows(IllegalStateException.class,
                () -> fixture.svc().submitProfile(fullBody("k-1")));
        assertTrue(thrown.getMessage().contains("event id"));
    }
}
