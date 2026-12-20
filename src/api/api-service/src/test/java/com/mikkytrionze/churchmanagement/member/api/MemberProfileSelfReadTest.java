package com.mikkytrionze.churchmanagement.member.api;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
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
import com.mikkytrionze.churchmanagement.member.application.service.MemberProfileService;
import com.mikkytrionze.churchmanagement.member.application.service.MemberProfileService.UnauthenticatedException;
import com.mikkytrionze.churchmanagement.member.domain.model.Member;
import com.mikkytrionze.churchmanagement.member.domain.model.MemberProfile;
import com.mikkytrionze.churchmanagement.member.domain.repository.MediaAssetRepository;
import com.mikkytrionze.churchmanagement.member.domain.repository.MemberProfileRepository;
import com.mikkytrionze.churchmanagement.member.domain.repository.MemberRepository;
import com.mikkytrionze.churchmanagement.member.domain.repository.MemberVerificationStatusRepository;
import com.mikkytrionze.churchmanagement.shared.security.SecurityUtils;
import com.mikkytrionze.churchmanagement.shared.util.PhoneNumberNormalizer;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * T031 contract test for {@code GET /api/v1/members/me/profile} (US1).
 *
 * <p>Pins the member-profile OpenAPI contract and the mobile adapter shape
 * ({@code profileApi.ts}): the caller reads its own profile only, with identity
 * and church scope from server claims, no member or church identifier in the
 * path or body, and no administered, secret, or raw storage fields in the body.
 * Reads are allowed in every verification status, including pending.
 */
class MemberProfileSelfReadTest {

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
        service = new MemberProfileService(profiles, statuses, members, assets, media,
                security, new PhoneNumberNormalizer(), jdbc);
        controller = new MemberProfileController(service, media, assets, profiles,
                statuses, security, jdbc);
    }

    @Test
    void returnsCallersOwnProfileInTheContractShape() {
        profile.setPhotoAssetId(77L);

        var response = controller.getMyProfile();

        assertEquals(HttpStatus.OK, response.getStatusCode());
        Map<String, Object> view = response.getBody();
        assertNotNull(view);
        assertEquals(member.getId(), view.get("id"));
        assertEquals(member.getFirstName(), view.get("firstName"));
        assertEquals(member.getLastName(), view.get("lastName"));
        assertEquals("STANDARD_MEMBER", view.get("memberClass"));
        assertEquals("MEMBER", view.get("role"));
        assertEquals(MemberTestData.CHURCH_ID, view.get("churchId"));
        assertEquals("pending_verification", view.get("status"));
        assertEquals(member.getTel(), view.get("phone"));
        assertEquals(member.getEmailAddress(), view.get("email"));
        assertEquals(77L, view.get("photoId"));
    }

    @Test
    void responseCarriesOnlyTheDocumentedMemberProfileFields() {
        Map<String, Object> view = controller.getMyProfile().getBody();

        assertNotNull(view);
        assertEquals(Set.of("id", "firstName", "lastName", "memberClass", "role", "churchId",
                "status", "phone", "email", "address", "photoId"), view.keySet());
        assertFalse(view.containsKey("userId"));
        assertFalse(view.containsKey("password"));
        assertTrue(view.values().stream().noneMatch(value -> value instanceof String text
                && (text.startsWith("churches/") || text.contains("storageReference"))));
    }

    @Test
    void scopeComesFromPrincipalClaimsNotFromTheRequest() {
        MemberTestData.Seed other = MemberTestData.memberOfAnotherChurch().build();
        when(security.getLoggedInUser()).thenReturn(other.member());
        when(profiles.findByMemberId(other.member().getId()))
                .thenReturn(Optional.of(other.profile()));
        when(statuses.findById(other.member().getId()))
                .thenReturn(Optional.of(other.verificationStatus()));

        Map<String, Object> view = controller.getMyProfile().getBody();

        assertNotNull(view);
        assertEquals(MemberTestData.OTHER_MEMBER_ID, view.get("id"));
        assertEquals(MemberTestData.OTHER_CHURCH_ID, view.get("churchId"));
        assertEquals("verified", view.get("status"));
    }

    @Test
    void handlerAcceptsNoMemberOrChurchIdentifier() throws Exception {
        assertEquals(0,
                MemberProfileController.class.getMethod("getMyProfile").getParameterCount());
    }

    @Test
    void missingMemberIsUnauthenticated() {
        when(security.getLoggedInUser()).thenReturn(null);

        assertThrows(UnauthenticatedException.class, () -> controller.getMyProfile());
    }

    @Test
    void missingProfileRowStillReturnsIdentityWithNullPhotoId() {
        when(profiles.findByMemberId(member.getId())).thenReturn(Optional.empty());

        Map<String, Object> view = controller.getMyProfile().getBody();

        assertNotNull(view);
        assertEquals(member.getId(), view.get("id"));
        assertNull(view.get("photoId"));
    }

    @Test
    void readNeverWrites() {
        controller.getMyProfile();

        verify(members, never()).saveAndFlush(any());
        verify(profiles, never()).saveAndFlush(any());
        verify(statuses, never()).saveAndFlush(any());
    }
}
