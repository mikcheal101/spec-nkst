package com.mikkytrionze.churchmanagement.member.api;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.mikkytrionze.churchmanagement.member.application.service.MemberMediaService.PhotoUploadException;
import com.mikkytrionze.churchmanagement.member.application.service.MemberProfileService;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.multipart.support.MissingServletRequestPartException;

/**
 * T081 round-5: pins reachable {@link MemberProfileControllerAdvice} misses —
 * unknown-status fallback and every request-id branch.
 */
class CovPushMediaRound5CAdviceTest {

    private final MemberProfileControllerAdvice advice = new MemberProfileControllerAdvice();

    @AfterEach
    void clearMdc() {
        MDC.clear();
    }

    private static MockHttpServletRequest request() {
        return new MockHttpServletRequest("POST", "/api/v1/members/me/profile/photo");
    }

    @Test
    void photoUploadUnknownStatusFallsBackTo422() {
        PhotoUploadException weird = new PhotoUploadException(799, "WEIRD",
                "weird", Map.of("file", "x"), "audit.evt");
        ResponseEntity<Map<String, Object>> response =
                advice.handlePhotoUpload(weird, request());
        assertEquals(HttpStatus.UNPROCESSABLE_ENTITY, response.getStatusCode());
        assertEquals("WEIRD", response.getBody().get("error"));
        assertEquals("weird", response.getBody().get("message"));
        assertEquals(Map.of("file", "x"), response.getBody().get("fields"));
    }

    @Test
    void photoUploadKnownStatusPassesThrough() {
        PhotoUploadException denied = new PhotoUploadException(413, "FILE_TOO_LARGE",
                "too big", Map.of("file", "limit"), "audit.evt");
        ResponseEntity<Map<String, Object>> response =
                advice.handlePhotoUpload(denied, request());
        assertEquals(413, response.getStatusCode().value());
        assertEquals("FILE_TOO_LARGE", response.getBody().get("error"));
    }

    @Test
    void requestIdPrefersHeader() {
        MockHttpServletRequest req = request();
        req.addHeader("X-Correlation-ID", "corr-1");
        ResponseEntity<Map<String, Object>> response = advice.handleUnauthenticated(
                new MemberProfileService.UnauthenticatedException(), req);
        assertEquals(401, response.getStatusCode().value());
        assertEquals("corr-1", response.getBody().get("requestId"));
    }

    @Test
    void blankHeaderFallsBackToMdc() {
        MockHttpServletRequest req = request();
        req.addHeader("X-Correlation-ID", "   ");
        MDC.put("correlationId", "mdc-1");
        ResponseEntity<Map<String, Object>> response = advice.handleUnauthenticated(
                new MemberProfileService.UnauthenticatedException(), req);
        assertEquals("mdc-1", response.getBody().get("requestId"));
    }

    @Test
    void missingHeaderAndMdcGeneratesUuid() {
        MDC.clear();
        ResponseEntity<Map<String, Object>> response = advice.handleUnauthenticated(
                new MemberProfileService.UnauthenticatedException(), request());
        Object requestId = response.getBody().get("requestId");
        assertNotNull(requestId);
        assertFalse(requestId.toString().isBlank());
    }

    @Test
    void lockedCrossChurchAndConflictEnvelopes() {
        MockHttpServletRequest req = request();
        var locked = advice.handleLocked(
                new MemberProfileService.ProfileLockedException("pending_verification"), req);
        assertEquals(403, locked.getStatusCode().value());
        assertEquals("STATUS_LOCKED", locked.getBody().get("error"));

        var cross = advice.handleCrossChurch(
                new MemberProfileService.CrossChurchException(), req);
        assertEquals(403, cross.getStatusCode().value());
        assertEquals("CROSS_CHURCH_DENIED", cross.getBody().get("error"));

        var conflict = advice.handleConflict(new MemberProfileService.ContactConflictException(
                "PHONE_CONFLICT", "phone", "exists"), req);
        assertEquals(409, conflict.getStatusCode().value());
        assertEquals("PHONE_CONFLICT", conflict.getBody().get("error"));
        assertEquals("phone", conflict.getBody().get("conflictingField"));
    }

    @Test
    void validationAndUploadEnvelopes() {
        MockHttpServletRequest req = request();
        var validation = advice.handleValidation(new MemberProfileService.ProfileValidationException(
                Map.of("tel", "required")), req);
        assertEquals(422, validation.getStatusCode().value());
        assertEquals(Map.of("tel", "required"), validation.getBody().get("fields"));

        var upload = advice.handlePhotoUpload(new PhotoUploadException(422,
                "VALIDATION_FAILED", "bad", Map.of("consent", "required"), "audit.evt"), req);
        assertEquals(422, upload.getStatusCode().value());
        assertEquals(Map.of("consent", "required"), upload.getBody().get("fields"));
    }

    @Test
    void missingPartParameterUnreadableAndMaxSize() {
        MockHttpServletRequest req = request();
        MissingServletRequestPartException part =
                mock(MissingServletRequestPartException.class);
        when(part.getRequestPartName()).thenReturn("file");
        var missingPart = advice.handleMissingPart(part, req);
        assertEquals(422, missingPart.getStatusCode().value());
        assertEquals(Map.of("file", "file is required"), missingPart.getBody().get("fields"));

        MissingServletRequestParameterException param =
                mock(MissingServletRequestParameterException.class);
        when(param.getParameterName()).thenReturn("consent");
        var missingParam = advice.handleMissingParameter(param, req);
        assertEquals(422, missingParam.getStatusCode().value());
        assertEquals(Map.of("consent", "consent is required"),
                missingParam.getBody().get("fields"));

        var unreadable = advice.handleUnreadable(
                mock(HttpMessageNotReadableException.class), req);
        assertEquals(422, unreadable.getStatusCode().value());
        assertEquals(Map.of("body", "request body must be valid JSON"),
                unreadable.getBody().get("fields"));

        var tooLarge = advice.handleMaxUploadSize(
                mock(MaxUploadSizeExceededException.class), req);
        assertEquals(413, tooLarge.getStatusCode().value());
        assertEquals("FILE_TOO_LARGE", tooLarge.getBody().get("error"));
    }
}
