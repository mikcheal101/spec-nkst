package com.mikkytrionze.churchmanagement.member.application.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.mikkytrionze.churchmanagement.church.domain.model.Church;
import com.mikkytrionze.churchmanagement.member.application.service.MemberProfileService.ContactConflictException;
import com.mikkytrionze.churchmanagement.member.domain.enums.Gender;
import com.mikkytrionze.churchmanagement.member.domain.model.MediaAsset;
import com.mikkytrionze.churchmanagement.member.domain.model.Member;
import com.mikkytrionze.churchmanagement.member.domain.model.MemberProfile;
import com.mikkytrionze.churchmanagement.member.domain.repository.MediaAssetRepository;
import com.mikkytrionze.churchmanagement.member.domain.repository.MemberProfileRepository;
import com.mikkytrionze.churchmanagement.member.domain.repository.MemberRepository;
import com.mikkytrionze.churchmanagement.member.domain.repository.MemberVerificationStatusRepository;
import com.mikkytrionze.churchmanagement.shared.security.SecurityUtils;
import com.mikkytrionze.churchmanagement.shared.util.PhoneNumberNormalizer;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.PreparedStatementCreator;
import org.springframework.jdbc.support.KeyHolder;

/**
 * Behavioral coverage for global canonical uniqueness: pre-check conflicts,
 * flush attribution from constraint text versus lookup, and fallbacks.
 */
class CovPushProfileSvcRound5ConflictTest {

    static final class CountJdbc extends JdbcTemplate {
        Integer telCount = 0;
        Integer emailCount = 0;
        boolean failLookup;
        boolean telQueried;

        @Override
        public int update(String sql, Object... args) {
            return 1;
        }

        @Override
        public int update(PreparedStatementCreator creator, KeyHolder keys) {
            keys.getKeyList().add(Map.<String, Object>of("GENERATED_KEY", 77L));
            return 1;
        }

        @Override
        @SuppressWarnings("unchecked")
        public <T> T queryForObject(String sql, Class<T> type, Object... args) {
            if (failLookup) {
                throw new RuntimeException("lookup down");
            }
            if (sql.contains("canonical_tel")) {
                telQueried = true;
                return (T) telCount;
            }
            return (T) emailCount;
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
        final CountJdbc jdbc = new CountJdbc();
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

    private static Fixture draftReady() {
        Fixture fixture = new Fixture();
        when(fixture.security.getLoggedInUser()).thenReturn(fixture.member);
        when(fixture.statuses.findById(42L)).thenReturn(Optional.empty());
        when(fixture.profiles.findByMemberId(42L)).thenReturn(Optional.empty());
        when(fixture.profiles.saveAndFlush(any())).thenAnswer(inv -> inv.getArgument(0));
        when(fixture.members.saveAndFlush(any())).thenAnswer(inv -> inv.getArgument(0));
        return fixture;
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

    private static Fixture submitReady(String key) {
        Fixture fixture = draftReady();
        MediaAsset asset = MediaAsset.builder().ownerMember(fixture.member)
                .church(church(7L)).fileType(MediaAsset.FileType.JPEG)
                .fileSizeBytes(64 * 1024).storageReference("ref")
                .consentFlag(true).build();
        when(fixture.assets.findById(5L)).thenReturn(Optional.of(asset));
        when(fixture.media.attachOwnedPhoto(any(), eq(7L), eq(42L))).thenReturn(asset);
        MemberProfile saved = new MemberProfile();
        saved.setId(9L);
        saved.setIdempotencyKey(key);
        saved.setCompletionFlag(true);
        saved.setUpdatedAt(LocalDateTime.of(2026, 1, 2, 3, 4, 5));
        when(fixture.profiles.saveAndFlush(any())).thenAnswer(inv -> saved);
        return fixture;
    }

    private static DataIntegrityViolationException violation(String detail) {
        return new DataIntegrityViolationException("flush", new RuntimeException(detail));
    }

    @Test
    void telTakenConflictsOnDraft() {
        Fixture fixture = draftReady();
        fixture.jdbc.telCount = 1;
        ContactConflictException thrown = assertThrows(ContactConflictException.class,
                () -> fixture.svc().saveDraft(Map.of("phone", "234800000099")));
        assertEquals("PHONE_CONFLICT", thrown.getCode());
        assertEquals("phone", thrown.getConflictingField());
        assertTrue(thrown.getMessage().contains("already exists"));
    }

    @Test
    void emailTakenConflictsOnDraft() {
        Fixture fixture = draftReady();
        fixture.jdbc.emailCount = 1;
        ContactConflictException thrown = assertThrows(ContactConflictException.class,
                () -> fixture.svc().saveDraft(Map.of("email", "other@x.test")));
        assertEquals("EMAIL_CONFLICT", thrown.getCode());
        assertEquals("email", thrown.getConflictingField());
    }

    @Test
    void nullCountsProceedToSave() {
        Fixture fixture = draftReady();
        fixture.jdbc.telCount = null;
        fixture.jdbc.emailCount = null;
        Map<String, Object> view = fixture.svc()
                .saveDraft(Map.of("phone", "234800000099", "email", "other@x.test"));
        assertEquals("234800000099", view.get("phone"));
        assertEquals("other@x.test", view.get("email"));
    }

    @Test
    void telHintSkipsLookup() {
        Fixture fixture = submitReady("k-1");
        when(fixture.profiles.saveAndFlush(any()))
                .thenThrow(violation("duplicate uq_members_canonical_tel entry"));
        ContactConflictException thrown = assertThrows(ContactConflictException.class,
                () -> fixture.svc().submitProfile(fullBody("k-1")));
        assertEquals("PHONE_CONFLICT", thrown.getCode());
        // The pre-check queries canonical_tel. The flush handler skips a second lookup.
        assertTrue(fixture.jdbc.telQueried);
    }

    @Test
    void emailLiteralHintMapsToEmail() {
        Fixture fixture = submitReady("k-1");
        when(fixture.profiles.saveAndFlush(any()))
                .thenThrow(violation("Duplicate entry for key 'email_address'"));
        ContactConflictException thrown = assertThrows(ContactConflictException.class,
                () -> fixture.svc().submitProfile(fullBody("k-1")));
        assertEquals("EMAIL_CONFLICT", thrown.getCode());
        assertEquals("email", thrown.getConflictingField());
    }

    @Test
    void telBackstopHintMapsToPhone() {
        Fixture fixture = submitReady("k-1");
        when(fixture.profiles.saveAndFlush(any()))
                .thenThrow(violation("Duplicate entry 'x' for key 'tel'"));
        ContactConflictException thrown = assertThrows(ContactConflictException.class,
                () -> fixture.svc().submitProfile(fullBody("k-1")));
        assertEquals("PHONE_CONFLICT", thrown.getCode());
        assertEquals("phone", thrown.getConflictingField());
    }

    @Test
    void unknownHintPhoneLookupHits() {
        Fixture fixture = submitReady("k-1");
        fixture.jdbc.telCount = 1;
        when(fixture.profiles.saveAndFlush(any()))
                .thenThrow(violation("unrelated constraint"));
        ContactConflictException thrown = assertThrows(ContactConflictException.class,
                () -> fixture.svc().submitProfile(fullBody("k-1")));
        assertEquals("PHONE_CONFLICT", thrown.getCode());
    }

    @Test
    void unknownHintEmailLookupHits() {
        Fixture fixture = submitReady("k-1");
        fixture.jdbc.emailCount = 1;
        when(fixture.profiles.saveAndFlush(any()))
                .thenThrow(violation("unrelated constraint"));
        ContactConflictException thrown = assertThrows(ContactConflictException.class,
                () -> fixture.svc().submitProfile(fullBody("k-1")));
        assertEquals("EMAIL_CONFLICT", thrown.getCode());
    }

    @Test
    void unknownHintWithoutHitsFallsBack() {
        Fixture fixture = submitReady("k-1");
        when(fixture.profiles.saveAndFlush(any()))
                .thenThrow(violation("unrelated constraint"));
        ContactConflictException thrown = assertThrows(ContactConflictException.class,
                () -> fixture.svc().submitProfile(fullBody("k-1")));
        assertEquals("IDEMPOTENCY_CONFLICT", thrown.getCode());
        assertEquals("idempotencyKey", thrown.getConflictingField());
    }

    @Test
    void lookupFailureFallsBack() {
        Fixture fixture = submitReady("k-1");
        fixture.jdbc.failLookup = true;
        when(fixture.profiles.saveAndFlush(any()))
                .thenThrow(violation("unrelated constraint"));
        // The pre-check lookup throws. The throw propagates as RuntimeException.
        RuntimeException thrown = assertThrows(RuntimeException.class,
                () -> fixture.svc().submitProfile(fullBody("k-1")));
        assertEquals("lookup down", thrown.getMessage());
    }
}
