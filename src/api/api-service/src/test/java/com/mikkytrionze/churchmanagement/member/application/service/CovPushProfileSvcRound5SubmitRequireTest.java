package com.mikkytrionze.churchmanagement.member.application.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.mikkytrionze.churchmanagement.church.domain.model.Church;
import com.mikkytrionze.churchmanagement.member.application.service.MemberProfileService.ProfileValidationException;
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
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.PreparedStatementCreator;
import org.springframework.jdbc.support.KeyHolder;

/**
 * Behavioral coverage for P4 submit field requirements: null/blank/non-string
 * inputs, conditional baptism and communicant details, and photo presence.
 */
class CovPushProfileSvcRound5SubmitRequireTest {

    static final class SubmitJdbc extends JdbcTemplate {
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

    private static Fixture ready(String key) {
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
        saved.setUpdatedAt(LocalDateTime.of(2026, 1, 2, 3, 4, 5));
        when(fixture.profiles.saveAndFlush(any())).thenAnswer(inv -> saved);
        return fixture;
    }

    private static Map<String, String> submitErr(Fixture fixture, Map<String, Object> body) {
        try {
            fixture.svc().submitProfile(body);
        } catch (ProfileValidationException failed) {
            return failed.getFields();
        }
        throw new AssertionError("expected validation failure for " + body.keySet());
    }

    @Test
    void nullDisplayNameRequires() {
        Fixture fixture = ready("k-1");
        Map<String, Object> body = fullBody("k-1");
        body.put("displayName", null);
        assertEquals("displayName is required", submitErr(fixture, body).get("displayName"));
    }

    @Test
    void blankCityRequires() {
        Fixture fixture = ready("k-1");
        Map<String, Object> body = fullBody("k-1");
        body.put("city", "   ");
        assertEquals("city is required", submitErr(fixture, body).get("city"));
    }

    @Test
    void numericDisplayNameRequires() {
        Fixture fixture = ready("k-1");
        Map<String, Object> body = fullBody("k-1");
        body.put("displayName", 7);
        assertEquals("displayName is required", submitErr(fixture, body).get("displayName"));
    }

    @Test
    void blankDraftDisplayNameRequires() {
        Fixture fixture = new Fixture();
        when(fixture.security.getLoggedInUser()).thenReturn(fixture.member);
        when(fixture.statuses.findById(42L)).thenReturn(Optional.empty());
        when(fixture.profiles.findByMemberId(42L)).thenReturn(Optional.empty());
        try {
            fixture.svc().saveDraft(Map.of("displayName", "   "));
            fail("expected validation failure");
        } catch (ProfileValidationException failed) {
            assertEquals("displayName is required", failed.getFields().get("displayName"));
        }
    }

    @Test
    void absentBaptismStatusRequiresDetails() {
        Fixture fixture = ready("k-1");
        Map<String, Object> body = fullBody("k-1");
        body.remove("baptismStatus");
        body.remove("baptismDate");
        body.remove("baptismPlace");
        Map<String, String> fields = submitErr(fixture, body);
        assertEquals("baptismDate is required", fields.get("baptismDate"));
        assertEquals("baptismPlace is required", fields.get("baptismPlace"));
    }

    @Test
    void nullBaptismStatusRequiresDetails() {
        Fixture fixture = ready("k-1");
        Map<String, Object> body = fullBody("k-1");
        body.put("baptismStatus", null);
        body.remove("baptismDate");
        body.remove("baptismPlace");
        Map<String, String> fields = submitErr(fixture, body);
        assertEquals("baptismDate is required", fields.get("baptismDate"));
        assertEquals("baptismPlace is required", fields.get("baptismPlace"));
    }

    @Test
    void notBaptizedNullDateSkipsReparse() {
        Fixture fixture = ready("k-2");
        Map<String, Object> body = fullBody("k-2");
        body.put("baptismStatus", "not_baptized");
        body.put("baptismDate", null);
        body.remove("baptismPlace");
        Map<String, Object> result = fixture.svc().submitProfile(body);
        assertEquals(9L, result.get("profileId"));
    }

    @Test
    void notBaptizedValidDateSkipsReparse() {
        Fixture fixture = ready("k-2");
        Map<String, Object> body = fullBody("k-2");
        body.put("baptismStatus", "not_baptized");
        Map<String, Object> result = fixture.svc().submitProfile(body);
        assertEquals(9L, result.get("profileId"));
    }

    @Test
    void notBaptizedBadDateFails() {
        Fixture fixture = ready("k-1");
        Map<String, Object> body = fullBody("k-1");
        body.put("baptismStatus", "not_baptized");
        body.put("baptismDate", "yesterday");
        assertTrue(submitErr(fixture, body).get("baptismDate").contains("valid date"));
    }

    @Test
    void absentCommunicantRequiresDetails() {
        Fixture fixture = ready("k-1");
        Map<String, Object> body = fullBody("k-1");
        body.remove("communicantStatus");
        body.remove("communicantDate");
        body.remove("communicantPlace");
        Map<String, String> fields = submitErr(fixture, body);
        assertEquals("communicantDate is required", fields.get("communicantDate"));
        assertEquals("communicantPlace is required", fields.get("communicantPlace"));
    }

    @Test
    void nullCommunicantRequiresDetails() {
        Fixture fixture = ready("k-1");
        Map<String, Object> body = fullBody("k-1");
        body.put("communicantStatus", null);
        body.remove("communicantDate");
        body.remove("communicantPlace");
        Map<String, String> fields = submitErr(fixture, body);
        assertEquals("communicantDate is required", fields.get("communicantDate"));
        assertEquals("communicantPlace is required", fields.get("communicantPlace"));
    }

    @Test
    void notCommunicantNullDateSkipsReparse() {
        Fixture fixture = ready("k-2");
        Map<String, Object> body = fullBody("k-2");
        body.put("communicantStatus", "not_communicant");
        body.put("communicantDate", null);
        body.remove("communicantPlace");
        Map<String, Object> result = fixture.svc().submitProfile(body);
        assertEquals(9L, result.get("profileId"));
    }

    @Test
    void notCommunicantValidDateSkipsReparse() {
        Fixture fixture = ready("k-2");
        Map<String, Object> body = fullBody("k-2");
        body.put("communicantStatus", "not_communicant");
        Map<String, Object> result = fixture.svc().submitProfile(body);
        assertEquals(9L, result.get("profileId"));
    }

    @Test
    void notCommunicantBadDateFails() {
        Fixture fixture = ready("k-1");
        Map<String, Object> body = fullBody("k-1");
        body.put("communicantStatus", "not_communicant");
        body.put("communicantDate", "someday");
        assertTrue(submitErr(fixture, body).get("communicantDate").contains("valid date"));
    }

    @Test
    void nullPhotoIdRequires() {
        Fixture fixture = ready("k-1");
        Map<String, Object> body = fullBody("k-1");
        body.put("photoId", null);
        assertEquals("photoId is required", submitErr(fixture, body).get("photoId"));
    }
}
