package com.mikkytrionze.churchmanagement.member.api;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.mikkytrionze.churchmanagement.member.MemberTestData;
import com.mikkytrionze.churchmanagement.member.application.service.MemberMediaService;
import com.mikkytrionze.churchmanagement.member.application.service.MemberProfileService;
import com.mikkytrionze.churchmanagement.member.application.service.MemberProfileService.ContactConflictException;
import com.mikkytrionze.churchmanagement.member.application.service.MemberProfileService.ProfileValidationException;
import com.mikkytrionze.churchmanagement.member.application.service.MemberProfileService.UnauthenticatedException;
import com.mikkytrionze.churchmanagement.member.domain.model.Member;
import com.mikkytrionze.churchmanagement.member.domain.model.MemberProfile;
import com.mikkytrionze.churchmanagement.member.domain.repository.MediaAssetRepository;
import com.mikkytrionze.churchmanagement.member.domain.repository.MemberProfileRepository;
import com.mikkytrionze.churchmanagement.member.domain.repository.MemberRepository;
import com.mikkytrionze.churchmanagement.member.domain.repository.MemberVerificationStatusRepository;
import com.mikkytrionze.churchmanagement.shared.security.SecurityUtils;
import com.mikkytrionze.churchmanagement.shared.util.PhoneNumberNormalizer;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * T018 contract test for {@code PATCH /api/v1/members/me/profile}.
 *
 * <p>Pins the member-profile OpenAPI contract: only phone, email, and address
 * are accepted, administered fields are rejected with no state change, blank
 * email stores null, phone stays mandatory, and the 200 body carries the
 * documented MemberProfile fields. Scope is always the principal's own member
 * row; no client church or member identifier is accepted.
 */
class MemberProfileSelfUpdateTest {

    private MemberProfileRepository profiles;
    private MemberVerificationStatusRepository statuses;
    private MemberRepository members;
    private MediaAssetRepository assets;
    private MemberMediaService media;
    private SecurityUtils security;
    private JdbcTemplate jdbc;
    private MemberProfileService service;
    private MemberProfileController controller;
    private Member member;
    private MemberProfile profile;

    @BeforeEach
    void setUp() {
        profiles = mock(MemberProfileRepository.class);
        statuses = mock(MemberVerificationStatusRepository.class);
        members = mock(MemberRepository.class);
        assets = mock(MediaAssetRepository.class);
        media = mock(MemberMediaService.class);
        security = mock(SecurityUtils.class);
        jdbc = mock(JdbcTemplate.class);
        MemberTestData.Seed seed = MemberTestData.standardMember().build();
        member = seed.member();
        profile = seed.profile();
        when(security.getLoggedInUser()).thenReturn(member);
        when(profiles.findByMemberId(member.getId())).thenReturn(Optional.of(profile));
        when(statuses.findById(member.getId()))
                .thenReturn(Optional.of(seed.verificationStatus()));
        when(members.saveAndFlush(any())).thenAnswer(inv -> inv.getArgument(0));
        when(profiles.saveAndFlush(any())).thenAnswer(inv -> inv.getArgument(0));
        when(jdbc.queryForObject(anyString(), eq(Integer.class), any(), any())).thenReturn(0);
        service = new MemberProfileService(profiles, statuses, members, assets, media,
                security, new PhoneNumberNormalizer(), jdbc);
        org.springframework.test.util.ReflectionTestUtils.setField(service,
                "searchOutboxService",
                mock(com.mikkytrionze.churchmanagement.search.application.service.SearchOutboxService.class));
        controller = new MemberProfileController(service, media, assets, profiles,
                statuses, security, jdbc);
    }

    private Map<String, Object> body(Object... pairs) {
        Map<String, Object> body = new LinkedHashMap<>();
        for (int i = 0; i < pairs.length; i += 2) {
            body.put((String) pairs[i], pairs[i + 1]);
        }
        return body;
    }

    private ProfileValidationException rejected(Map<String, Object> body) {
        return assertThrows(ProfileValidationException.class,
                () -> controller.updateMyProfile(body));
    }

    @Test
    void allowedFieldsAreNormalizedAndEchoed() {
        var response = controller.updateMyProfile(body(
                "phone", "+256 700-100-200",
                "email", "  Grace@Example.Test ",
                "address", "1 Grace Way"));

        assertEquals(HttpStatus.OK, response.getStatusCode());
        assertEquals("256700100200", member.getTel());
        assertEquals("grace@example.test", member.getEmailAddress());
        assertEquals("1 Grace Way", member.getAddress());
        Map<String, Object> view = response.getBody();
        assertNotNull(view);
        assertEquals(member.getId(), view.get("id"));
        assertEquals(member.getFirstName(), view.get("firstName"));
        assertEquals(member.getLastName(), view.get("lastName"));
        assertEquals("STANDARD_MEMBER", view.get("memberClass"));
        assertEquals("MEMBER", view.get("role"));
        assertEquals(MemberTestData.CHURCH_ID, view.get("churchId"));
        assertEquals("pending_verification", view.get("status"));
        assertEquals("256700100200", view.get("phone"));
        assertEquals("grace@example.test", view.get("email"));
        assertEquals("1 Grace Way", view.get("address"));
    }

    @Test
    void blankEmailStoresNull() {
        member.setEmailAddress("old@example.test");

        controller.updateMyProfile(body("email", "   "));

        assertNull(member.getEmailAddress());
        verify(members).saveAndFlush(member);
    }

    @Test
    void adminControlledFieldsAreRejectedWithNoStateChange() {
        List<String> adminFields = List.of("firstName", "lastName", "memberClass", "role",
                "churchId", "church", "status", "tier", "isAdmin", "userId", "userType");
        Map<String, Object> body = new LinkedHashMap<>();
        adminFields.forEach(field -> body.put(field, "tampered"));

        String originalPhone = member.getTel();
        ProfileValidationException thrown = rejected(body);

        adminFields.forEach(field -> assertTrue(thrown.getFields().containsKey(field),
                "missing rejection for " + field));
        assertEquals(originalPhone, member.getTel());
        verify(members, never()).saveAndFlush(any());
    }

    @Test
    void unknownFieldIsRejected() {
        ProfileValidationException thrown = rejected(body("nickname", "Ace"));

        assertTrue(thrown.getFields().containsKey("nickname"));
        verify(members, never()).saveAndFlush(any());
    }

    @Test
    void phoneStaysMandatoryAndWellFormed() {
        String original = member.getTel();

        assertTrue(rejected(body("phone", "  ")).getFields().containsKey("phone"));
        assertTrue(rejected(body("phone", "12ab")).getFields().containsKey("phone"));
        assertTrue(rejected(body("phone", "12345")).getFields().containsKey("phone"));
        assertEquals(original, member.getTel());
        verify(members, never()).saveAndFlush(any());
    }

    @Test
    void invalidEmailAndOverLongAddressAreRejected() {
        assertTrue(rejected(body("email", "not-an-email")).getFields().containsKey("email"));
        assertTrue(rejected(body("address", "x".repeat(501))).getFields().containsKey("address"));
        verify(members, never()).saveAndFlush(any());
    }

    @Test
    void phoneConflictReturns409WithConflictingField() {
        when(jdbc.queryForObject(anyString(), eq(Integer.class), any(), any())).thenReturn(1);

        ContactConflictException thrown = assertThrows(ContactConflictException.class,
                () -> controller.updateMyProfile(body("phone", "256700100200")));

        assertEquals("PHONE_CONFLICT", thrown.getCode());
        assertEquals("phone", thrown.getConflictingField());
        verify(members, never()).saveAndFlush(any());
    }

    @Test
    void missingMemberIsUnauthenticated() {
        when(security.getLoggedInUser()).thenReturn(null);

        assertThrows(UnauthenticatedException.class,
                () -> controller.updateMyProfile(body("address", "1 Grace Way")));
    }

    @Test
    void dataAccessFailureIsNotMislabeledUnauthenticated() {
        when(security.getLoggedInUser())
                .thenThrow(new org.springframework.dao.DataAccessResourceFailureException("db down"));

        assertThrows(org.springframework.dao.DataAccessResourceFailureException.class,
                () -> controller.updateMyProfile(body("address", "1 Grace Way")));
    }

    @Test
    void photoIdIsReadOnlyAndEchoedFromTheStoredProfile() {
        profile.setPhotoAssetId(77L);

        var response = controller.updateMyProfile(body("address", "2 Grace Way"));

        assertEquals(77L, response.getBody().get("photoId"));
        assertEquals("2 Grace Way", member.getAddress());
    }
}
