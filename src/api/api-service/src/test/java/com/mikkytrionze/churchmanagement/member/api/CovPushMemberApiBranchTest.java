package com.mikkytrionze.churchmanagement.member.api;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.mikkytrionze.churchmanagement.church.domain.model.Church;
import com.mikkytrionze.churchmanagement.member.api.request.CommunicantEvidenceValidator;
import com.mikkytrionze.churchmanagement.member.api.request.UpdateMemberRequest;
import com.mikkytrionze.churchmanagement.member.application.service.MemberProfileService;
import com.mikkytrionze.churchmanagement.member.application.service.MemberVerificationService;
import com.mikkytrionze.churchmanagement.member.application.service.MemberVerificationExceptions.VerificationValidationException;
import com.mikkytrionze.churchmanagement.member.domain.model.Member;
import com.mikkytrionze.churchmanagement.member.domain.model.MemberProfile;
import com.mikkytrionze.churchmanagement.member.domain.model.MemberVerificationStatus;
import com.mikkytrionze.churchmanagement.member.domain.repository.MemberRepository;
import com.mikkytrionze.churchmanagement.member.domain.repository.MemberVerificationStatusRepository;
import com.mikkytrionze.churchmanagement.member.domain.service.BaptismStateRules;
import com.mikkytrionze.churchmanagement.member.domain.service.MemberService;
import com.mikkytrionze.churchmanagement.shared.exception.TierDenialProblem;
import com.mikkytrionze.churchmanagement.shared.security.SecurityUtils;
import java.lang.reflect.Method;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;

/**
 * T081 coverage push (in-scope only): fail-closed branch coverage for the member
 * API surface — {@link CommunicantEvidenceValidator}, {@link BaptismStateRules},
 * {@link MemberRestrictedController}, {@link MemberVerificationController} and
 * {@link MemberController}.
 *
 * <p>Pins: approval only on fully-approved evidence, validation before gates,
 * anonymous fail-closed, cross-church zero disclosure, and contract envelopes.
 */
@ExtendWith(MockitoExtension.class)
class CovPushMemberApiBranchTest {

    @Mock private MemberVerificationService verificationService;
    @Mock private SecurityUtils securityUtils;
    @Mock private MemberService memberService;
    @Mock private MemberVerificationStatusRepository verificationStatusRepository;
    @Mock private MemberRepository memberRepository;

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    // ---------------------------------------------------------------------------------
    // CommunicantEvidenceValidator
    // ---------------------------------------------------------------------------------

    private final CommunicantEvidenceValidator evidenceValidator = new CommunicantEvidenceValidator();

    private MemberProfile completeProfile() {
        MemberProfile profile = new MemberProfile();
        profile.setBaptismStatus(MemberProfile.BaptismStatus.BAPTIZED);
        profile.setCommunicantStatus(MemberProfile.CommunicantStatus.COMMUNICANT);
        profile.setBaptismDate(LocalDate.of(2020, 5, 1));
        profile.setCommunicantDate(LocalDate.of(2021, 6, 1));
        profile.setBaptismPlace("Chapel");
        profile.setCommunicantPlace("Chapel");
        return profile;
    }

    @Test
    void completeProfilePassesApproval() {
        assertDoesNotThrow(() -> evidenceValidator.validate(completeProfile()));
    }

    @Test
    void profileDeniesEveryIncompleteBranch() {
        assertThrows(TierDenialProblem.class, () -> evidenceValidator.validate(null));

        MemberProfile notBaptised = completeProfile();
        notBaptised.setBaptismStatus(MemberProfile.BaptismStatus.NOT_BAPTIZED);
        assertThrows(TierDenialProblem.class, () -> evidenceValidator.validate(notBaptised));

        MemberProfile notCommunicant = completeProfile();
        notCommunicant.setCommunicantStatus(MemberProfile.CommunicantStatus.NOT_COMMUNICANT);
        assertThrows(TierDenialProblem.class, () -> evidenceValidator.validate(notCommunicant));

        MemberProfile nullBaptismDate = completeProfile();
        nullBaptismDate.setBaptismDate(null);
        assertThrows(TierDenialProblem.class, () -> evidenceValidator.validate(nullBaptismDate));

        MemberProfile nullCommunicantDate = completeProfile();
        nullCommunicantDate.setCommunicantDate(null);
        assertThrows(TierDenialProblem.class, () -> evidenceValidator.validate(nullCommunicantDate));

        MemberProfile blankBaptismPlace = completeProfile();
        blankBaptismPlace.setBaptismPlace("  ");
        assertThrows(TierDenialProblem.class, () -> evidenceValidator.validate(blankBaptismPlace));

        MemberProfile blankCommunicantPlace = completeProfile();
        blankCommunicantPlace.setCommunicantPlace(null);
        assertThrows(TierDenialProblem.class, () -> evidenceValidator.validate(blankCommunicantPlace));
    }

    private static Map<String, Object> approvedEvidence() {
        return Map.of("baptism", Map.of("status", "APPROVED"),
                "communicant", Map.of("status", "APPROVED"));
    }

    @Test
    void approvedEvidencePasses() {
        assertDoesNotThrow(() -> evidenceValidator.validateEvidence(approvedEvidence()));
        assertDoesNotThrow(() -> evidenceValidator.validateEvidence(
                Map.of("baptism", Map.of("status", " approved "),
                        "communicant", Map.of("status", "Approved"))));
    }

    @Test
    void evidenceDeniesEveryIncompleteBranch() {
        assertThrows(TierDenialProblem.class, () -> evidenceValidator.validateEvidence(null));
        assertThrows(TierDenialProblem.class, () -> evidenceValidator.validateEvidence(Map.of()));
        assertThrows(TierDenialProblem.class, () -> evidenceValidator.validateEvidence(
                Map.of("baptism", Map.of("status", "REJECTED"),
                        "communicant", Map.of("status", "APPROVED"))));
        assertThrows(TierDenialProblem.class, () -> evidenceValidator.validateEvidence(
                Map.of("baptism", Map.of("status", "APPROVED"))));
        assertThrows(TierDenialProblem.class, () -> evidenceValidator.validateEvidence(
                Map.of("baptism", "APPROVED",
                        "communicant", Map.of("status", "APPROVED"))));
        assertThrows(TierDenialProblem.class, () -> evidenceValidator.validateEvidence(
                Map.of("baptism", Map.of("status", 5),
                        "communicant", Map.of("status", "APPROVED"))));
    }

    // ---------------------------------------------------------------------------------
    // BaptismStateRules
    // ---------------------------------------------------------------------------------

    private UpdateMemberRequest baptisedRequest() {
        return UpdateMemberRequest.builder()
                .isBaptised(true)
                .serialNumber(5)
                .dateOfBaptism(LocalDate.now().minusDays(1))
                .worshipCenter("Main Chapel")
                .bibleVerse("Ps 23")
                .baptisedBy("Pastor")
                .build();
    }

    @Test
    void transitionDetectionBothSides() {
        assertTrue(BaptismStateRules.isTransition(false, true));
        assertFalse(BaptismStateRules.isTransition(true, true));
        assertFalse(BaptismStateRules.isTransition(false, null));
        assertFalse(BaptismStateRules.isTransition(false, false));
    }

    @Test
    void isBaptisedNullSafe() {
        assertTrue(BaptismStateRules.isBaptised(true));
        assertFalse(BaptismStateRules.isBaptised(false));
        assertFalse(BaptismStateRules.isBaptised(null));
    }

    @Test
    void nonBaptisedSkipsValidationWithoutTouchingRequest() {
        assertDoesNotThrow(() -> BaptismStateRules.assertValidState(false, null));
        assertDoesNotThrow(() -> BaptismStateRules.assertValidState(null, null));
    }

    @Test
    void validBaptisedRecordPasses() {
        assertDoesNotThrow(() -> BaptismStateRules.assertValidState(true, baptisedRequest()));
    }

    @Test
    void baptisedRecordRejectsEveryIncompleteBranch() {
        UpdateMemberRequest noSerial = baptisedRequest();
        noSerial.setSerialNumber(null);
        assertThrows(IllegalArgumentException.class,
                () -> BaptismStateRules.assertValidState(true, noSerial));

        UpdateMemberRequest zeroSerial = baptisedRequest();
        zeroSerial.setSerialNumber(0);
        assertThrows(IllegalArgumentException.class,
                () -> BaptismStateRules.assertValidState(true, zeroSerial));

        UpdateMemberRequest futureDate = baptisedRequest();
        futureDate.setDateOfBaptism(LocalDate.now().plusDays(1));
        assertThrows(IllegalArgumentException.class,
                () -> BaptismStateRules.assertValidState(true, futureDate));

        UpdateMemberRequest nullDate = baptisedRequest();
        nullDate.setDateOfBaptism(null);
        assertThrows(IllegalArgumentException.class,
                () -> BaptismStateRules.assertValidState(true, nullDate));

        UpdateMemberRequest noCenter = baptisedRequest();
        noCenter.setWorshipCenter(" ");
        assertThrows(IllegalArgumentException.class,
                () -> BaptismStateRules.assertValidState(true, noCenter));

        UpdateMemberRequest noVerse = baptisedRequest();
        noVerse.setBibleVerse(null);
        assertThrows(IllegalArgumentException.class,
                () -> BaptismStateRules.assertValidState(true, noVerse));

        UpdateMemberRequest noOfficiant = baptisedRequest();
        noOfficiant.setBaptisedBy("");
        assertThrows(IllegalArgumentException.class,
                () -> BaptismStateRules.assertValidState(true, noOfficiant));
    }

    // ---------------------------------------------------------------------------------
    // MemberRestrictedController
    // ---------------------------------------------------------------------------------

    private MemberRestrictedController restrictedController() {
        return new MemberRestrictedController(verificationService, securityUtils);
    }

    private void authenticate() {
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken("member", null,
                        List.of(new SimpleGrantedAuthority("ROLE_USER"))));
    }

    private Member memberInChurch(Long id, Long churchId) {
        Member member = new Member();
        member.setId(id);
        Church church = Church.builder().name("C").address("A").build();
        church.setId(churchId);
        member.setChurch(church);
        return member;
    }

    @Test
    void anonymousPrincipalDeniesUnauthenticated() {
        SecurityContextHolder.getContext().setAuthentication(
                new AnonymousAuthenticationToken("key", "anon",
                        List.of(new SimpleGrantedAuthority("ROLE_USER"))));

        ResponseEntity<Map<String, Object>> response = restrictedController()
                .access(Map.of("feature", "contributions", "churchId", 7L));

        assertEquals(401, response.getStatusCode().value());
        assertEquals("UNAUTHENTICATED", response.getBody().get("error"));
        verifyNoInteractions(verificationService);
    }

    @Test
    void missingAuthenticationDeniesUnauthenticated() {
        SecurityContextHolder.clearContext();

        ResponseEntity<Map<String, Object>> response = restrictedController()
                .access(Map.of("feature", "contributions", "churchId", 7L));

        assertEquals(401, response.getStatusCode().value());
        verifyNoInteractions(verificationService);
    }

    @Test
    void validationFailsBeforeAnyGate() {
        authenticate();

        // Null body: both fields missing.
        ResponseEntity<Map<String, Object>> nullBody = restrictedController().access(null);
        assertEquals(422, nullBody.getStatusCode().value());
        assertEquals("VALIDATION_FAILED", nullBody.getBody().get("error"));
        assertTrue(((Map<?, ?>) nullBody.getBody().get("fields")).containsKey("feature"));

        // Unknown feature with a cross-church id still fails validation first, never 403.
        ResponseEntity<Map<String, Object>> unknownFeature = restrictedController().access(
                Map.of("feature", "directory_restricted", "churchId", 999L));
        assertEquals(422, unknownFeature.getStatusCode().value());

        // Blank feature and non-numeric church id.
        Map<String, Object> malformed = new LinkedHashMap<>();
        malformed.put("feature", "  ");
        malformed.put("churchId", "not-a-number");
        ResponseEntity<Map<String, Object>> blank = restrictedController().access(malformed);
        assertEquals(422, blank.getStatusCode().value());
        assertEquals(2, ((Map<?, ?>) blank.getBody().get("fields")).size());

        // Missing church id only.
        ResponseEntity<Map<String, Object>> noChurch = restrictedController()
                .access(Map.of("feature", "contributions"));
        assertEquals(422, noChurch.getStatusCode().value());
        verifyNoInteractions(verificationService);
    }

    @Test
    void crossChurchDenialDisclosesNothing() {
        authenticate();
        when(securityUtils.getLoggedInUser()).thenReturn(memberInChurch(5L, 7L));

        ResponseEntity<Map<String, Object>> response = restrictedController()
                .access(Map.of("feature", "contributions", "churchId", 9L));

        assertEquals(403, response.getStatusCode().value());
        assertEquals("CROSS_CHURCH_DENIED", response.getBody().get("error"));
        assertEquals(Set.of("status", "error", "message", "requestId"), response.getBody().keySet());
        verifyNoInteractions(verificationService);
    }

    @Test
    void nonVerifiedStatusIsGatedWithBothStatuses() {
        authenticate();
        Member churchless = new Member();
        churchless.setId(5L);
        when(securityUtils.getLoggedInUser()).thenReturn(churchless);
        when(verificationService.currentStatusOf(5L))
                .thenReturn(MemberVerificationStatus.PENDING_VERIFICATION);

        ResponseEntity<Map<String, Object>> response = restrictedController()
                .access(Map.of("feature", "contributions", "churchId", 7L));

        assertEquals(403, response.getStatusCode().value());
        assertEquals("STATUS_GATED", response.getBody().get("error"));
        assertEquals(MemberVerificationStatus.PENDING_VERIFICATION,
                response.getBody().get("currentStatus"));
        assertEquals(MemberVerificationStatus.VERIFIED, response.getBody().get("requestedStatus"));
    }

    @Test
    void verifiedMemberInOwnChurchIsGranted() {
        authenticate();
        when(securityUtils.getLoggedInUser()).thenReturn(memberInChurch(5L, 7L));
        when(verificationService.currentStatusOf(5L)).thenReturn(MemberVerificationStatus.VERIFIED);

        ResponseEntity<Map<String, Object>> response = restrictedController()
                .access(Map.of("feature", "contributions", "churchId", " 7 "));

        assertEquals(200, response.getStatusCode().value());
        assertEquals(true, response.getBody().get("granted"));
        assertEquals("contributions", response.getBody().get("feature"));
        assertEquals(7L, response.getBody().get("churchId"));
    }

    @Test
    void lazyChurchFailureFallsThroughToStatusGate() {
        authenticate();
        Member member = mock(Member.class);
        when(member.getChurch()).thenThrow(new RuntimeException("lazy load outside session"));
        when(securityUtils.getLoggedInUser()).thenReturn(member);
        when(verificationService.currentStatusOf(any()))
                .thenReturn(MemberVerificationStatus.ONBOARDING_INCOMPLETE);

        ResponseEntity<Map<String, Object>> response = restrictedController()
                .access(Map.of("feature", "contributions", "churchId", 7L));

        assertEquals(403, response.getStatusCode().value());
        assertEquals("STATUS_GATED", response.getBody().get("error"));
    }

    @Test
    void unreadableBodyFailsClosedAsValidation() {
        ResponseEntity<Map<String, Object>> response = restrictedController()
                .handleUnreadableBody(mock(
                        org.springframework.http.converter.HttpMessageNotReadableException.class));

        assertEquals(422, response.getStatusCode().value());
        assertEquals("VALIDATION_FAILED", response.getBody().get("error"));
        assertTrue(((Map<?, ?>) response.getBody().get("fields")).containsKey("body"));
    }

    // ---------------------------------------------------------------------------------
    // MemberVerificationController
    // ---------------------------------------------------------------------------------

    private MemberVerificationController verificationController() {
        return new MemberVerificationController(verificationService, securityUtils);
    }

    private MemberVerificationExceptionHandler reviewHandlers() {
        return new MemberVerificationExceptionHandler();
    }

    private Member fullMember(Long id, Long churchId) {
        return memberInChurch(id, churchId);
    }

    @Test
    void statusReadFlagsRejectedAndIncomplete() {
        when(securityUtils.getCurrentMemberOrNull()).thenReturn(fullMember(5L, 7L));
        when(verificationService.statusViewOf(5L)).thenReturn(new LinkedHashMap<>(Map.of(
                "memberId", 5L, "churchId", 7L,
                "status", MemberVerificationStatus.REJECTED)));

        ResponseEntity<Map<String, Object>> rejected = verificationController().readStatus();
        assertEquals(200, rejected.getStatusCode().value());
        assertEquals(true, rejected.getBody().get("resubmitAction"));

        when(verificationService.statusViewOf(5L)).thenReturn(new LinkedHashMap<>(Map.of(
                "memberId", 5L, "churchId", 7L,
                "status", MemberVerificationStatus.ONBOARDING_INCOMPLETE)));
        ResponseEntity<Map<String, Object>> incomplete = verificationController().readStatus();
        assertEquals(true, incomplete.getBody().get("startAction"));

        when(verificationService.statusViewOf(5L)).thenReturn(new LinkedHashMap<>(Map.of(
                "memberId", 5L, "churchId", 7L,
                "status", MemberVerificationStatus.VERIFIED)));
        ResponseEntity<Map<String, Object>> verified = verificationController().readStatus();
        assertEquals(200, verified.getStatusCode().value());
        assertFalse(verified.getBody().containsKey("resubmitAction"));
        assertFalse(verified.getBody().containsKey("startAction"));
    }

    @Test
    void statusReadFailsClosedWithoutMemberIdentity() {
        // No member row.
        when(securityUtils.getCurrentMemberOrNull()).thenReturn(null);
        assertThrows(MemberProfileService.UnauthenticatedException.class,
                () -> verificationController().readStatus());

        // Lookup failure.
        doThrow(new RuntimeException("db down")).when(securityUtils).getCurrentMemberOrNull();
        assertThrows(MemberProfileService.UnauthenticatedException.class,
                () -> verificationController().readStatus());

        // Member without a church.
        Member churchless = new Member();
        churchless.setId(5L);
        doReturn(churchless).when(securityUtils).getCurrentMemberOrNull();
        assertThrows(MemberProfileService.UnauthenticatedException.class,
                () -> verificationController().readStatus());

        // Member with a church lacking an id.
        Member noChurchId = new Member();
        noChurchId.setId(5L);
        noChurchId.setChurch(new Church());
        doReturn(noChurchId).when(securityUtils).getCurrentMemberOrNull();
        assertThrows(MemberProfileService.UnauthenticatedException.class,
                () -> verificationController().readStatus());
    }

    @Test
    void approveCoercesLenientInput() {
        Map<String, Object> result = Map.of("newStatus", MemberVerificationStatus.VERIFIED);
        when(verificationService.approve(eq(5L), eq(7L), isNull(), eq("key-1"))).thenReturn(result);

        ResponseEntity<Map<String, Object>> response = verificationController().approve(
                new LinkedHashMap<>(Map.of("memberId", "5", "churchId", "7",
                        "note", "  ", "idempotencyKey", "key-1")));

        assertEquals(200, response.getStatusCode().value());
        assertSame(result, response.getBody());

        // Null body and malformed identifiers coerce to null, never 400/500.
        verificationController().approve(null);
        verificationController().approve(Map.of("memberId", "abc", "churchId", List.of(1)));
        verify(verificationService, times(2)).approve(null, null, null, null);
    }

    @Test
    void rejectCoercesListsLeniently() {
        when(verificationService.reject(any(), any(), any(), any(), any()))
                .thenReturn(Map.of("newStatus", MemberVerificationStatus.REJECTED));

        java.util.List<Object> reasons = new java.util.ArrayList<>(
                java.util.Arrays.asList("blurry", null, 7));
        ResponseEntity<Map<String, Object>> response = verificationController().reject(
                new LinkedHashMap<>(Map.of("memberId", 5L, "churchId", 7L,
                        "reasons", reasons,
                        "correctionSteps", "not-a-list")));

        assertEquals(200, response.getStatusCode().value());
        verify(verificationService).reject(eq(5L), eq(7L), eq(List.of("blurry", "7")), isNull(), isNull());
        verificationController().reject(null);
        verify(verificationService).reject(null, null, null, null, null);
    }

    @Test
    void resubmitFlattensProfileAndOverridesPhoto() {
        when(securityUtils.getCurrentMemberOrNull()).thenReturn(fullMember(5L, 7L));
        when(verificationService.resubmit(eq(5L), anyMap(), eq("photo-override"), eq("key-9")))
                .thenReturn(Map.of("newStatus", MemberVerificationStatus.PENDING_VERIFICATION));

        Map<String, Object> rawProfile = new LinkedHashMap<>();
        rawProfile.put(null, "dropped");
        rawProfile.put("displayName", "Ada");
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("profileData", rawProfile);
        body.put("photoId", "photo-override");
        body.put("idempotencyKey", "key-9");

        ResponseEntity<Map<String, Object>> response = verificationController().resubmit(body);

        assertEquals(200, response.getStatusCode().value());
        verify(verificationService).resubmit(eq(5L), argThat(profile ->
                profile.equals(Map.of("displayName", "Ada"))),
                eq("photo-override"), eq("key-9"));
    }

    @Test
    void resubmitWithoutProfileDataSendsEmptyProfile() {
        when(securityUtils.getCurrentMemberOrNull()).thenReturn(fullMember(5L, 7L));
        when(verificationService.resubmit(any(), any(), any(), any()))
                .thenReturn(Map.of("newStatus", MemberVerificationStatus.PENDING_VERIFICATION));

        verificationController().resubmit(Map.of("profileData", "not-a-map",
                "idempotencyKey", "key-9"));

        verify(verificationService).resubmit(eq(5L), eq(Map.of()),
                isNull(), eq("key-9"));
    }

    @Test
    void verificationHandlersMapContractEnvelopes() {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/api/v1/members/verification/approve");
        MemberVerificationExceptionHandler handlers = reviewHandlers();

        assertEnvelope(handlers.handleUnauthenticated(
                new MemberProfileService.UnauthenticatedException(), request), 401, "UNAUTHENTICATED");
        assertEnvelope(handlers.handleAdminOnly(
                new MemberVerificationService.VerificationAdminOnlyException(), request),
                403, "ADMIN_ONLY");
        assertEnvelope(handlers.handleCrossChurch(
                new MemberVerificationService.VerificationCrossChurchException(), request),
                403, "CROSS_CHURCH_DENIED");
        assertEnvelope(handlers.handleCrossChurch(
                new MemberProfileService.CrossChurchException(), request),
                403, "CROSS_CHURCH_DENIED");

        ResponseEntity<Map<String, Object>> gated = handlers.handleGated(
                new MemberVerificationService.VerificationGatedException("rejected", "pending_verification"),
                request);
        assertEnvelope(gated, 403, "STATUS_GATED");
        assertEquals("rejected", gated.getBody().get("currentStatus"));
        assertEquals("pending_verification", gated.getBody().get("requestedStatus"));

        ResponseEntity<Map<String, Object>> invalid = handlers.handleInvalidTransition(
                new MemberVerificationService.VerificationTransitionException("verified", "verified"),
                request);
        assertEnvelope(invalid, 422, "INVALID_TRANSITION");
        assertEquals("verified", invalid.getBody().get("currentStatus"));

        ResponseEntity<Map<String, Object>> validation = handlers.handleValidation(
                new VerificationValidationException(Map.of("memberId", "memberId is required")), request);
        assertEnvelope(validation, 422, "VALIDATION_FAILED");
        assertEquals(Map.of("memberId", "memberId is required"), validation.getBody().get("fields"));

        ResponseEntity<Map<String, Object>> subject = handlers.handleSubjectNotFound(
                new MemberVerificationService.VerificationSubjectNotFoundException(99L), request);
        assertEnvelope(subject, 422, "VALIDATION_FAILED");
        assertTrue(((Map<?, ?>) subject.getBody().get("fields")).containsKey("memberId"));

        ResponseEntity<Map<String, Object>> profileInvalid = handlers.handleProfileValidation(
                new MemberProfileService.ProfileValidationException(Map.of("tel", "required")), request);
        assertEnvelope(profileInvalid, 422, "VALIDATION_FAILED");

        ResponseEntity<Map<String, Object>> conflict = handlers.handleContactConflict(
                new MemberProfileService.ContactConflictException("PHONE_CONFLICT", "phone",
                        "Phone already exists"), request);
        assertEnvelope(conflict, 409, "PHONE_CONFLICT");
        assertEquals("phone", conflict.getBody().get("conflictingField"));

        ResponseEntity<Map<String, Object>> locked = handlers.handleProfileLocked(
                new MemberProfileService.ProfileLockedException("verified"), request);
        assertEnvelope(locked, 403, "STATUS_LOCKED");
        assertEquals("verified", locked.getBody().get("status"));
    }

    private static void assertEnvelope(ResponseEntity<Map<String, Object>> response,
            int status, String code) {
        assertEquals(status, response.getStatusCode().value());
        assertEquals(code, response.getBody().get("error"));
        assertNotNull(response.getBody().get("requestId"));
        assertNotNull(response.getBody().get("message"));
    }

    @Test
    void contractErrorFallsBackToCodeForBlankMessages() throws Exception {
        Method contractError = MemberVerificationExceptionHandler.class.getDeclaredMethod("contractError",
                HttpStatus.class, String.class, String.class,
                jakarta.servlet.http.HttpServletRequest.class, Map.class);
        contractError.setAccessible(true);
        MockHttpServletRequest request = new MockHttpServletRequest();

        for (String message : new String[] {null, "   "}) {
            @SuppressWarnings("unchecked")
            ResponseEntity<Map<String, Object>> response =
                    (ResponseEntity<Map<String, Object>>) contractError.invoke(
                            reviewHandlers(), HttpStatus.FORBIDDEN, "STATUS_GATED",
                            message, request, Map.of());
            assertEquals("STATUS_GATED", response.getBody().get("message"));
        }
    }

    // ---------------------------------------------------------------------------------
    // MemberController — thin delegation, every route resolves
    // ---------------------------------------------------------------------------------

    @Test
    void memberControllerDelegatesEveryRoute() {
        var controller = new MemberController(memberService);
        var pageable = Pageable.unpaged();

        when(memberService.getById(1L)).thenReturn(mock(
                com.mikkytrionze.churchmanagement.member.api.response.MemberResponse.class));
        assertEquals(200, controller.getMember(1L).getStatusCode().value());

        when(memberService.getDirectory(1L)).thenReturn(mock(
                com.mikkytrionze.churchmanagement.member.api.response.MemberDirectoryResponse.class));
        assertEquals(200, controller.getMemberDirectory(1L).getStatusCode().value());

        when(memberService.getDirectoryByUser(4L)).thenReturn(mock(
                com.mikkytrionze.churchmanagement.member.api.response.AccountDirectoryResponse.class));
        assertEquals(200, controller.getAccountDirectory(4L).getStatusCode().value());

        when(memberService.getAllMembers(pageable, null))
                .thenReturn(new PageImpl<>(List.of()));
        assertEquals(200, controller.getMembers(null, pageable).getStatusCode().value());

        when(memberService.getAllChurchMembers(eq(7L), eq(pageable), isNull()))
                .thenReturn(new PageImpl<>(List.of()));
        assertEquals(200, controller.getChurchMembers(7L, null, pageable).getStatusCode().value());

        when(memberService.getChurchMember(7L, 1L)).thenReturn(mock(
                com.mikkytrionze.churchmanagement.member.api.response.MemberResponse.class));
        assertEquals(200, controller.getChurchMember(7L, 1L).getStatusCode().value());

        when(memberService.saveMember(any())).thenReturn(mock(
                com.mikkytrionze.churchmanagement.member.api.response.MemberCreateResponse.class));
        com.mikkytrionze.churchmanagement.member.api.request.MemberRequest createRequest = mock(
                com.mikkytrionze.churchmanagement.member.api.request.MemberRequest.class);
        when(createRequest.getTel()).thenReturn("08012345678");
        when(createRequest.getEmailAddress()).thenReturn("ada@example.com");
        assertEquals(201, controller.createMember(createRequest).getStatusCode().value());

        com.mikkytrionze.churchmanagement.member.api.request.GuestCreateRequest guestRequest =
                mock(com.mikkytrionze.churchmanagement.member.api.request.GuestCreateRequest.class);
        when(guestRequest.getChurchId()).thenReturn(7L);
        when(memberService.createGuest(eq(7L), any(), any(), any())).thenReturn(mock(
                com.mikkytrionze.churchmanagement.member.api.response.MemberCreateResponse.class));
        assertEquals(201, controller.createGuest(guestRequest).getStatusCode().value());

        when(memberService.retryCredential(1L)).thenReturn(mock(
                com.mikkytrionze.churchmanagement.member.api.response.CredentialStatusResponse.class));
        assertEquals(200, controller.retryCredential(1L).getStatusCode().value());

        when(memberService.updateMember(eq(1L), any())).thenReturn(mock(
                com.mikkytrionze.churchmanagement.member.api.response.MemberResponse.class));
        assertEquals(200, controller.updateMember(1L, mock(
                com.mikkytrionze.churchmanagement.member.api.request.UpdateMemberRequest.class))
                .getStatusCode().value());

        assertEquals(204, controller.deleteMember(1L).getStatusCode().value());
        verify(memberService).deleteMember(1L);

        when(memberService.searchMembers(eq("ada"), eq(pageable), isNull()))
                .thenReturn(new PageImpl<>(List.of()));
        assertEquals(200, controller.search("ada", null, pageable).getStatusCode().value());

        when(memberService.searchMembers(isNull(), eq(pageable), isNull()))
                .thenReturn(new PageImpl<>(List.of()));
        assertEquals(200, controller.search(null, null, pageable).getStatusCode().value());
    }

    // ---------------------------------------------------------------------------------
    // Round 2: remaining fail-closed sides
    // ---------------------------------------------------------------------------------

    @Test
    void unauthenticatedTokenObjectDenies() {
        var auth = new UsernamePasswordAuthenticationToken("member", null,
                List.of(new SimpleGrantedAuthority("ROLE_USER")));
        auth.setAuthenticated(false);
        SecurityContextHolder.getContext().setAuthentication(auth);

        ResponseEntity<Map<String, Object>> response = restrictedController()
                .access(Map.of("feature", "contributions", "churchId", 7L));

        assertEquals(401, response.getStatusCode().value());
        assertEquals("UNAUTHENTICATED", response.getBody().get("error"));
        verifyNoInteractions(verificationService);
    }

    @Test
    void nonStringFeatureFailsValidation() {
        authenticate();
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("feature", 5);
        body.put("churchId", 7L);

        ResponseEntity<Map<String, Object>> response = restrictedController().access(body);

        assertEquals(422, response.getStatusCode().value());
        assertEquals("VALIDATION_FAILED", response.getBody().get("error"));
        verifyNoInteractions(verificationService);
    }

    @Test
    void approveBlankStringIdsCoerceToNull() {
        verificationController().approve(Map.of("memberId", "  ", "churchId", " "));

        verify(verificationService).approve(null, null, null, null);
    }

    @Test
    void contractErrorAcceptsNullExtras() throws Exception {        Method contractError = MemberVerificationExceptionHandler.class.getDeclaredMethod("contractError",
                HttpStatus.class, String.class, String.class,
                jakarta.servlet.http.HttpServletRequest.class, Map.class);
        contractError.setAccessible(true);
        MockHttpServletRequest request = new MockHttpServletRequest();

        @SuppressWarnings("unchecked")
        ResponseEntity<Map<String, Object>> response =
                (ResponseEntity<Map<String, Object>>) contractError.invoke(
                        reviewHandlers(), HttpStatus.FORBIDDEN, "STATUS_GATED",
                        "gated", request, null);

        assertEquals("STATUS_GATED", response.getBody().get("error"));
        assertEquals(4, response.getBody().size());
    }

    // ---------------------------------------------------------------------------------
    // Round 3: remaining fail-closed sides — MemberRestrictedController
    // ---------------------------------------------------------------------------------

    @Test
    void memberWithNullIdIsGatedAsUnknown() {
        authenticate();
        Member idless = mock(Member.class);
        when(idless.getId()).thenReturn(null);
        Church church = Church.builder().name("C").address("A").build();
        church.setId(7L);
        when(idless.getChurch()).thenReturn(church);
        when(securityUtils.getLoggedInUser()).thenReturn(idless);

        ResponseEntity<Map<String, Object>> response = restrictedController()
                .access(Map.of("feature", "contributions", "churchId", 7L));

        assertEquals(403, response.getStatusCode().value());
        assertEquals("STATUS_GATED", response.getBody().get("error"));
        assertEquals(MemberVerificationStatus.ONBOARDING_INCOMPLETE,
                response.getBody().get("currentStatus"));
        verifyNoInteractions(verificationService);
    }

    @Test
    void blankChurchIdFailsValidation() {
        authenticate();
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("feature", "contributions");
        body.put("churchId", "   ");

        ResponseEntity<Map<String, Object>> response = restrictedController().access(body);

        assertEquals(422, response.getStatusCode().value());
        assertTrue(((Map<?, ?>) response.getBody().get("fields")).containsKey("churchId"));
        verifyNoInteractions(verificationService);
    }

    @Test
    void memberWithNullChurchIdIsScopedByStatus() {
        authenticate();
        Member member = memberInChurch(5L, null);
        member.setChurch(new Church());
        when(securityUtils.getLoggedInUser()).thenReturn(member);
        when(verificationService.currentStatusOf(5L))
                .thenReturn(MemberVerificationStatus.VERIFIED);

        ResponseEntity<Map<String, Object>> response = restrictedController()
                .access(Map.of("feature", "contributions", "churchId", 7L));

        assertEquals(200, response.getStatusCode().value());
        assertEquals(true, response.getBody().get("granted"));
    }
}
