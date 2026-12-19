package com.mikkytrionze.churchmanagement.member.application.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.mikkytrionze.churchmanagement.church.domain.model.Church;
import com.mikkytrionze.churchmanagement.member.application.service.MemberProfileService.ProfileValidationException;
import com.mikkytrionze.churchmanagement.member.domain.enums.Gender;
import com.mikkytrionze.churchmanagement.member.domain.model.Member;
import com.mikkytrionze.churchmanagement.member.domain.repository.MediaAssetRepository;
import com.mikkytrionze.churchmanagement.member.domain.repository.MemberProfileRepository;
import com.mikkytrionze.churchmanagement.member.domain.repository.MemberRepository;
import com.mikkytrionze.churchmanagement.member.domain.repository.MemberVerificationStatusRepository;
import com.mikkytrionze.churchmanagement.shared.security.SecurityUtils;
import com.mikkytrionze.churchmanagement.shared.util.PhoneNumberNormalizer;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Behavioral coverage for the draft parsers: phone, email, bounded text,
 * baptism/communicant vocabularies and past-date handling.
 */
class CovPushProfileSvcRound5ParseTest {

    static final class CountJdbc extends JdbcTemplate {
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
        final SecurityUtils security = mock(SecurityUtils.class);
        final Member member = member();

        Fixture() {
            when(security.getLoggedInUser()).thenReturn(member);
            when(statuses.findById(42L)).thenReturn(Optional.empty());
            when(profiles.findByMemberId(42L)).thenReturn(Optional.empty());
            when(profiles.saveAndFlush(any())).thenAnswer(inv -> inv.getArgument(0));
            when(members.saveAndFlush(any())).thenAnswer(inv -> inv.getArgument(0));
        }

        MemberProfileService svc() {
            return new MemberProfileService(profiles, statuses, members,
                    mock(MediaAssetRepository.class), mock(MemberMediaService.class),
                    security, new PhoneNumberNormalizer(), new CountJdbc());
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

    private static Map<String, String> draftErr(Fixture fixture, Map<String, Object> body) {
        try {
            fixture.svc().saveDraft(body);
        } catch (ProfileValidationException failed) {
            return failed.getFields();
        }
        throw new AssertionError("expected validation failure for " + body);
    }

    private static Map<String, Object> draftOk(Fixture fixture, Map<String, Object> body) {
        return fixture.svc().saveDraft(body);
    }

    @Test
    void phoneMatrix() {
        Fixture nullOk = new Fixture();
        Map<String, Object> explicitNull = new HashMap<>();
        explicitNull.put("phone", null);
        assertEquals("234800000001", draftOk(nullOk, explicitNull).get("phone"));
        assertEquals("phone is required",
                draftErr(new Fixture(), Map.of("phone", 234)).get("phone"));
        assertEquals("phone is required",
                draftErr(new Fixture(), Map.of("phone", "   ")).get("phone"));
        assertEquals("phone is required",
                draftErr(new Fixture(), Map.of("phone", "+")).get("phone"));
        assertEquals("phone must contain digits and formatting only",
                draftErr(new Fixture(), Map.of("phone", "abc!")).get("phone"));
        assertEquals("234800000099",
                draftOk(new Fixture(), Map.of("phone", "+234800000099")).get("phone"));
    }

    @Test
    void emailMatrix() {
        Fixture nullOk = new Fixture();
        Map<String, Object> explicitNull = new HashMap<>();
        explicitNull.put("email", null);
        assertEquals("a@x.test", draftOk(nullOk, explicitNull).get("email"));
        assertEquals("email is required",
                draftErr(new Fixture(), Map.of("email", 7)).get("email"));
        assertEquals("email is required",
                draftErr(new Fixture(), Map.of("email", "  ")).get("email"));
        assertEquals("email must be a valid email address",
                draftErr(new Fixture(), Map.of("email", "not-an-email")).get("email"));
        assertEquals("email must be a valid email address",
                draftErr(new Fixture(), Map.of("email", "a".repeat(320) + "@x.test"))
                        .get("email"));
        assertEquals("new@x.test",
                draftOk(new Fixture(), Map.of("email", "  NEW@X.TEST  ")).get("email"));
    }

    @Test
    void boundedPostalMatrix() {
        Fixture nullOk = new Fixture();
        Map<String, Object> explicitNull = new HashMap<>();
        explicitNull.put("postalCode", null);
        assertNull(draftOk(nullOk, explicitNull).get("postalCode"));
        assertEquals("postalCode is required",
                draftErr(new Fixture(), Map.of("postalCode", 100001)).get("postalCode"));
        assertEquals("postalCode is required",
                draftErr(new Fixture(), Map.of("postalCode", "  ")).get("postalCode"));
        assertTrue(draftErr(new Fixture(), Map.of("postalCode", "1".repeat(33)))
                .get("postalCode").contains("at most 32"));
        assertEquals("100001",
                draftOk(new Fixture(), Map.of("postalCode", "100001")).get("postalCode"));
    }

    @Test
    void baptismStatusMatrix() {
        Fixture nullOk = new Fixture();
        Map<String, Object> explicitNull = new HashMap<>();
        explicitNull.put("baptismStatus", null);
        assertNull(draftOk(nullOk, explicitNull).get("baptismStatus"));
        assertEquals("baptismStatus must be baptized or not_baptized",
                draftErr(new Fixture(), Map.of("baptismStatus", 7)).get("baptismStatus"));
        assertEquals("baptized",
                draftOk(new Fixture(), Map.of("baptismStatus", "BAPTIZED"))
                        .get("baptismStatus"));
        assertEquals("baptismStatus must be baptized or not_baptized",
                draftErr(new Fixture(), Map.of("baptismStatus", "maybe"))
                        .get("baptismStatus"));
    }

    @Test
    void communicantStatusMatrix() {
        Fixture nullOk = new Fixture();
        Map<String, Object> explicitNull = new HashMap<>();
        explicitNull.put("communicantStatus", null);
        assertNull(draftOk(nullOk, explicitNull).get("communicantStatus"));
        assertEquals("communicantStatus must be communicant or not_communicant",
                draftErr(new Fixture(), Map.of("communicantStatus", 7))
                        .get("communicantStatus"));
        assertEquals("not_communicant",
                draftOk(new Fixture(), Map.of("communicantStatus", "NOT_COMMUNICANT"))
                        .get("communicantStatus"));
        assertEquals("communicantStatus must be communicant or not_communicant",
                draftErr(new Fixture(), Map.of("communicantStatus", "maybe"))
                        .get("communicantStatus"));
    }

    @Test
    void pastDateMatrix() {
        Fixture nullOk = new Fixture();
        Map<String, Object> explicitNull = new HashMap<>();
        explicitNull.put("baptismDate", null);
        assertNull(draftOk(nullOk, explicitNull).get("baptismDate"));
        assertEquals("baptismDate is required",
                draftErr(new Fixture(), Map.of("baptismDate", 20200101)).get("baptismDate"));
        assertEquals("baptismDate is required",
                draftErr(new Fixture(), Map.of("baptismDate", "  ")).get("baptismDate"));
        assertTrue(draftErr(new Fixture(), Map.of("baptismDate", "not-a-date"))
                .get("baptismDate").contains("valid date"));
        assertTrue(draftErr(new Fixture(), Map.of("baptismDate", "2999-01-01"))
                .get("baptismDate").contains("future"));
        assertEquals("2020-05-01",
                draftOk(new Fixture(), Map.of("baptismDate", "2020-05-01"))
                        .get("baptismDate"));
    }
}
