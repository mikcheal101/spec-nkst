package com.mikkytrionze.churchmanagement.member.api;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.mikkytrionze.churchmanagement.church.domain.model.Church;
import com.mikkytrionze.churchmanagement.member.application.service.MemberProfileService;
import com.mikkytrionze.churchmanagement.member.application.service.MemberVerificationService;
import com.mikkytrionze.churchmanagement.member.domain.model.Member;
import com.mikkytrionze.churchmanagement.member.domain.model.MemberAuditEvent;
import com.mikkytrionze.churchmanagement.member.domain.model.MemberVerificationStatus;
import com.mikkytrionze.churchmanagement.shared.exception.handler.GlobalExceptionHandler;
import com.mikkytrionze.churchmanagement.shared.security.SecurityUtils;
import jakarta.persistence.Column;
import jakarta.servlet.http.HttpServletRequest;
import java.lang.reflect.Method;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

/** ASD-STE100 branch closeout: models, queue-audit null-safety, gate permit/deny, envelope mapping. */
@ExtendWith(MockitoExtension.class)
class VerificationReviewBranchCloseoutModelsTest {
    @Mock private MemberVerificationService verificationService;
    @Mock private SecurityUtils securityUtils;
    @AfterEach void tearDown() { SecurityContextHolder.clearContext(); }
    @Test
    void statusInitVersionBranches() throws Exception {
        Method init = MemberVerificationStatus.class.getDeclaredMethod("initVersion");
        init.setAccessible(true);
        MemberVerificationStatus fresh = MemberVerificationStatus.builder().memberId(1L)
                .status(MemberVerificationStatus.PENDING_VERIFICATION).build();
        init.invoke(fresh);
        assertEquals(1, fresh.getVersion());
        MemberVerificationStatus kept = MemberVerificationStatus.builder().memberId(1L)
                .status(MemberVerificationStatus.VERIFIED).version(4).build();
        init.invoke(kept);
        assertEquals(4, kept.getVersion());
        assertEquals("onboarding_incomplete", MemberVerificationStatus.ONBOARDING_INCOMPLETE);
        assertEquals("rejected", MemberVerificationStatus.REJECTED);
    }
    @Test
    void auditVocabularyVarcharAndNullSafety() throws Exception {
        assertEquals(MemberAuditEvent.EventType.QUEUE_VIEW,
                MemberAuditEvent.EventType.valueOf("QUEUE_VIEW"));
        Column column = MemberAuditEvent.class.getDeclaredField("eventType").getAnnotation(Column.class);
        assertEquals("VARCHAR(32)", column.columnDefinition());
        assertEquals(32, column.length());
        for (String name : new String[] {"onboarding_incomplete", "pending_verification", "verified",
                "rejected", "none"}) {
            assertEquals(name, MemberAuditEvent.VerificationStatus.valueOf(name).name());
        }
        MemberAuditEvent event = MemberAuditEvent.builder().eventType(MemberAuditEvent.EventType.QUEUE_VIEW)
                .subjectMemberId(9L).outcome(MemberAuditEvent.Outcome.SUCCESS).build();
        assertNull(event.getActorId());
        assertNull(event.getPriorStatus());
        assertNull(event.getReasonText());
        assertNull(event.getActorRoles());
        assertNull(event.getScope());
        assertNull(event.getFilterContext());
        assertNull(event.getCorrelationId());
        assertNull(event.getIdempotencyKey());
    }
    @Test
    void queueAuditNeverFailsWithoutDb() {
        MemberVerificationQueueAuditSupport support = new MemberVerificationQueueAuditSupport(securityUtils);
        ReflectionTestUtils.setField(support, "jdbcTemplate", null);
        MockHttpServletRequest request = new MockHttpServletRequest();
        assertDoesNotThrow(() -> { support.emitSingleAudit(7L, 9L, request);
            support.emitRevokeAudit(7L, 9L, 3L, 2, request); });
        assertDoesNotThrow(() -> support.emitQueueAudit(7L, null, null, null, 0, 20, 0L, request));
    }
    @Test
    void queueAuditSkipsInsertWithoutSubject() {
        RecordingJdbc nullSubject = new RecordingJdbc();
        nullSubject.subjectResult = null;
        supportWith(nullSubject).emitQueueAudit(7L, "pending", null, null, 0, 20, 0L,
                new MockHttpServletRequest());
        assertEquals(0, nullSubject.updates);
        RecordingJdbc lookupFailure = new RecordingJdbc();
        lookupFailure.queryFailure = new RuntimeException("db down");
        assertDoesNotThrow(() -> supportWith(lookupFailure).emitQueueAudit(7L, "pending", null,
                null, 0, 20, 0L, new MockHttpServletRequest()));
        assertEquals(0, lookupFailure.updates);
    }
    @Test
    void queueAuditHappyPathInsertsFourteenColumns() {
        RecordingJdbc jdbc = new RecordingJdbc();
        jdbc.subjectResult = 9L;
        supportWith(jdbc).emitQueueAudit(7L, null, null, null, 0, 20, 3L, new MockHttpServletRequest());
        assertEquals(1, jdbc.updates);
        assertTrue(jdbc.lastSql.startsWith("INSERT INTO member_audit_events"));
        assertEquals(14, jdbc.lastArgs.length);
        assertEquals("queue_view", jdbc.lastArgs[0]);
        assertEquals("SUCCESS", jdbc.lastArgs[6]);
        assertEquals("church:7", jdbc.lastArgs[11]);
        assertTrue(String.valueOf(jdbc.lastArgs[12]).contains("state=null"));
        assertFalse(String.valueOf(jdbc.lastArgs[13]).isBlank());
    }
    @Test
    void queueAuditPersistFailureSwallowedAndJsonNulls() throws Exception {
        RecordingJdbc jdbc = new RecordingJdbc();
        jdbc.subjectResult = 9L;
        jdbc.toThrow = new RuntimeException("ledger full");
        MockHttpServletRequest blankCorrelation = new MockHttpServletRequest();
        blankCorrelation.addHeader("X-Correlation-ID", "   ");
        assertDoesNotThrow(() -> supportWith(jdbc).emitQueueAudit(7L, "pending", "2024-01-01",
                "2024-02-01", 1, 20, 3L, blankCorrelation));
        assertEquals("", invokeStatic("jsonEscape", null));
        assertEquals("null", invokeStatic("jsonText", null));
        assertEquals("\"a\"", invokeStatic("jsonText", "a"));
    }
    @Test
    void restrictedAuthAndValidationDenials() {
        SecurityContextHolder.getContext().setAuthentication(new AnonymousAuthenticationToken(
                "key", "anon", List.of(new SimpleGrantedAuthority("ROLE_USER"))));
        var anonymous = controller().access(Map.of("feature", "contributions", "churchId", 7L));
        assertEquals(401, anonymous.getStatusCode().value());
        assertEquals("UNAUTHENTICATED", anonymous.getBody().get("error"));
        authenticate();
        var nullBody = controller().access(null);
        assertEquals(422, nullBody.getStatusCode().value());
        assertTrue(((Map<?, ?>) nullBody.getBody().get("fields")).containsKey("feature"));
        Map<String, Object> missing = new LinkedHashMap<>(Map.of("feature", "", "churchId", "   "));
        assertEquals(422, controller().access(missing).getStatusCode().value());
        var unknown = controller().access(Map.of("feature", "directory_restricted", "churchId", "abc"));
        assertEquals(422, unknown.getStatusCode().value());
        Map<String, Object> nonString = new LinkedHashMap<>(Map.of("feature", 42, "churchId", 7));
        assertEquals(422, controller().access(nonString).getStatusCode().value());
    }
    @Test
    void restrictedCrossChurchAndGating() {
        authenticate();
        when(securityUtils.getLoggedInUser()).thenReturn(memberInChurch(5L, 7L));
        var crossChurch = controller().access(Map.of("feature", "contributions", "churchId", 8L));
        assertEquals(403, crossChurch.getStatusCode().value());
        assertEquals("CROSS_CHURCH_DENIED", crossChurch.getBody().get("error"));
        when(verificationService.currentStatusOf(5L)).thenReturn(MemberVerificationStatus.PENDING_VERIFICATION);
        var gated = controller().access(Map.of("feature", "contributions", "churchId", 7L));
        assertEquals(403, gated.getStatusCode().value());
        assertEquals("STATUS_GATED", gated.getBody().get("error"));
        assertEquals(MemberVerificationStatus.PENDING_VERIFICATION, gated.getBody().get("currentStatus"));
        assertEquals(MemberVerificationStatus.VERIFIED, gated.getBody().get("requestedStatus"));
    }
    @Test
    void restrictedGrantAndUnreadableBody() {
        authenticate();
        when(securityUtils.getLoggedInUser()).thenReturn(memberInChurch(5L, 7L));
        when(verificationService.currentStatusOf(5L)).thenReturn(MemberVerificationStatus.VERIFIED);
        var granted = controller().access(Map.of("feature", "contributions", "churchId", "7"));
        assertEquals(200, granted.getStatusCode().value());
        assertEquals(true, granted.getBody().get("granted"));
        assertEquals(MemberVerificationStatus.VERIFIED, granted.getBody().get("status"));
        var unreadable = controller().handleUnreadableBody(mock(HttpMessageNotReadableException.class));
        assertEquals(422, unreadable.getStatusCode().value());
        assertTrue(((Map<?, ?>) unreadable.getBody().get("fields")).containsKey("body"));
    }
    @Test
    void verificationEnvelopesMap() throws Exception {
        MemberVerificationExceptionHandler handler = new MemberVerificationExceptionHandler();
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/api/v1/members/verification/review");
        var missing = handler.handleReviewScopeDenied(new AccessDeniedException("no"),
                new MockHttpServletRequest());
        assertEquals(403, missing.getStatusCode().value());
        assertEquals("AUTHZ_FORBIDDEN", missing.getBody().get("code"));
        assertTrue(missing.getHeaders().getFirst("X-Correlation-ID") != null);
        MockHttpServletRequest blank = new MockHttpServletRequest();
        blank.addHeader("X-Correlation-ID", "   ");
        assertFalse(handler.handleReviewScopeDenied(new AccessDeniedException("no"), blank)
                .getHeaders().getFirst("X-Correlation-ID").isBlank());
        var unauthenticated = handler.handleUnauthenticated(
                new MemberProfileService.UnauthenticatedException(), request);
        assertEquals(401, unauthenticated.getStatusCode().value());
        assertEquals("UNAUTHENTICATED", unauthenticated.getBody().get("error"));
        var adminOnly = handler.handleAdminOnly(
                new MemberVerificationService.VerificationAdminOnlyException(), request);
        assertEquals("ADMIN_ONLY", adminOnly.getBody().get("error"));
        var gated = handler.handleGated(new MemberVerificationService.VerificationGatedException(
                MemberVerificationStatus.PENDING_VERIFICATION, MemberVerificationStatus.VERIFIED), request);
        assertEquals("STATUS_GATED", gated.getBody().get("error"));
        assertEquals(MemberVerificationStatus.PENDING_VERIFICATION, gated.getBody().get("currentStatus"));
        var transition = handler.handleInvalidTransition(
                new MemberVerificationService.VerificationTransitionException(
                        MemberVerificationStatus.VERIFIED, MemberVerificationStatus.REJECTED), request);
        assertEquals("INVALID_TRANSITION", transition.getBody().get("error"));
        var validation = handler.handleValidation(
                new MemberVerificationService.VerificationValidationException(Map.of("reason", "required")), request);
        assertNotNull(validation.getBody().get("fields"));
        var profile = handler.handleProfileValidation(new MemberProfileService.ProfileValidationException(
                Map.of("photo", "required")), request);
        assertEquals("VALIDATION_FAILED", profile.getBody().get("error"));
        var subject = handler.handleSubjectNotFound(
                new MemberVerificationService.VerificationSubjectNotFoundException(99L), request);
        assertTrue(((Map<?, ?>) subject.getBody().get("fields")).containsKey("memberId"));
        var conflict = handler.handleContactConflict(new MemberProfileService.ContactConflictException(
                "PHONE_CONFLICT", "phone", "Phone already exists"), request);
        assertEquals(409, conflict.getStatusCode().value());
        assertEquals("phone", conflict.getBody().get("conflictingField"));
        var locked = handler.handleProfileLocked(new MemberProfileService.ProfileLockedException(
                MemberVerificationStatus.VERIFIED), request);
        assertEquals("STATUS_LOCKED", locked.getBody().get("error"));
        assertEquals("CROSS_CHURCH_DENIED", handler.handleCrossChurch(
                new MemberVerificationService.VerificationCrossChurchException(), request).getBody().get("error"));
        Method contractError = MemberVerificationExceptionHandler.class.getDeclaredMethod("contractError",
                HttpStatus.class, String.class, String.class, HttpServletRequest.class, Map.class);
        contractError.setAccessible(true);
        @SuppressWarnings("unchecked")
        ResponseEntity<Map<String, Object>> nulled = (ResponseEntity<Map<String, Object>>) contractError.invoke(
                handler, HttpStatus.BAD_REQUEST, "FIXED", null, new MockHttpServletRequest(), null);
        assertEquals("FIXED", nulled.getBody().get("message"));
        @SuppressWarnings("unchecked")
        ResponseEntity<Map<String, Object>> blanked = (ResponseEntity<Map<String, Object>>) contractError.invoke(
                handler, HttpStatus.BAD_REQUEST, "FIXED", "   ", new MockHttpServletRequest(), Map.of());
        assertEquals("FIXED", blanked.getBody().get("message"));
    }
    @Test
    void globalHandlerEnvelopesMap() {
        GlobalExceptionHandler handler = new GlobalExceptionHandler();
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/api/v1/members");
        assertEquals("BAD_REQUEST", handler.handleNotReadable(
                mock(HttpMessageNotReadableException.class), request).getBody().getCode());
        assertEquals(404, handler.handleNoResource(
                mock(NoResourceFoundException.class), request).getStatusCode().value());
        assertEquals(405, handler.handleMethodNotAllowed(
                mock(HttpRequestMethodNotSupportedException.class), request).getStatusCode().value());
        var generic = handler.handleGenericException(new RuntimeException("secret detail"), request);
        assertEquals(500, generic.getStatusCode().value());
        assertEquals("An unexpected error occurred. Please try again later.", generic.getBody().getMessage());
        assertEquals("CONFLICT", handler.handleDataIntegrity(
                new DataIntegrityViolationException(null), request).getBody().getCode());
        assertEquals("ASSIGNMENT_DUPLICATE", handler.handleDataIntegrity(new DataIntegrityViolationException("x",
                new RuntimeException("duplicate uk_scaa_active_church_assignee row")), request).getBody().getCode());
        assertEquals("SUBCHURCH_DUPLICATE", handler.handleDataIntegrity(new DataIntegrityViolationException("x",
                new RuntimeException("duplicate uk_church_parent_active_name row")), request).getBody().getCode());
    }
    private MemberRestrictedController controller() {
        return new MemberRestrictedController(verificationService, securityUtils);
    }
    private void authenticate() {
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(
                "member", null, List.of(new SimpleGrantedAuthority("ROLE_USER"))));
    }
    private static Member memberInChurch(Long id, Long churchId) {
        Member member = new Member(); member.setId(id);
        Church church = Church.builder().name("C").address("A").build();
        church.setId(churchId); member.setChurch(church); return member;
    }
    private MemberVerificationQueueAuditSupport supportWith(JdbcTemplate jdbc) {
        MemberVerificationQueueAuditSupport support = new MemberVerificationQueueAuditSupport(securityUtils);
        ReflectionTestUtils.setField(support, "jdbcTemplate", jdbc);
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(
                "clerk", null, List.of(new SimpleGrantedAuthority("ROLE_CLERK"))));
        return support;
    }
    private static Object invokeStatic(String name, String arg) throws Exception {
        Method method = MemberVerificationQueueAuditSupport.class.getDeclaredMethod(name, String.class);
        method.setAccessible(true); return method.invoke(null, new Object[] {arg});
    }
    /** Offline stand-in that records the raw 14-column insert without a database. */
    static final class RecordingJdbc extends JdbcTemplate {
        int updates;
        String lastSql;
        Object[] lastArgs;
        Object subjectResult;
        RuntimeException queryFailure, toThrow;
        @Override public int update(String sql, Object... args) {
            updates++; lastSql = sql; lastArgs = args;
            if (toThrow != null) {
                throw toThrow;
            }
            return 1;
        }
        @Override @SuppressWarnings("unchecked") public <T> T queryForObject(String sql, Class<T> r, Object... a) {
            if (queryFailure != null) {
                throw queryFailure;
            }
            return (T) subjectResult;
        }
    }
}
