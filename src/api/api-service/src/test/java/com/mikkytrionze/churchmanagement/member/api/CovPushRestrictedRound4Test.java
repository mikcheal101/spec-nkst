package com.mikkytrionze.churchmanagement.member.api;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.mikkytrionze.churchmanagement.church.domain.model.Church;
import com.mikkytrionze.churchmanagement.member.application.service.MemberVerificationService;
import com.mikkytrionze.churchmanagement.member.domain.model.Member;
import com.mikkytrionze.churchmanagement.member.domain.model.MemberVerificationStatus;
import com.mikkytrionze.churchmanagement.shared.security.SecurityUtils;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.ResponseEntity;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;

/**
 * Round-4 coverage push for {@link MemberRestrictedController}: lookup
 * failures, null member churches, blank church identifiers and lazy-load
 * failures. Every denial is fail-closed with the contract envelope.
 */
@ExtendWith(MockitoExtension.class)
class CovPushRestrictedRound4Test {

    @Mock private MemberVerificationService verificationService;
    @Mock private SecurityUtils securityUtils;

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    private MemberRestrictedController controller() {
        return new MemberRestrictedController(verificationService, securityUtils);
    }

    private void authenticate() {
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken("member", null,
                        List.of(new SimpleGrantedAuthority("ROLE_USER"))));
    }

    private static Member memberInChurch(Long id, Long churchId) {
        Member member = new Member();
        member.setId(id);
        Church church = Church.builder().name("C").address("A").build();
        church.setId(churchId);
        member.setChurch(church);
        return member;
    }

    @Test
    void lookupFailureIsGatedAsUnknown() {
        authenticate();
        when(securityUtils.getLoggedInUser())
                .thenThrow(new RuntimeException("db down"));

        ResponseEntity<Map<String, Object>> response = controller()
                .access(Map.of("feature", "contributions", "churchId", 7L));

        assertEquals(403, response.getStatusCode().value());
        assertEquals("STATUS_GATED", response.getBody().get("error"));
        assertEquals(MemberVerificationStatus.ONBOARDING_INCOMPLETE,
                response.getBody().get("currentStatus"));
        assertEquals(MemberVerificationStatus.VERIFIED,
                response.getBody().get("requestedStatus"));
        verifyNoInteractions(verificationService);
    }

    @Test
    void nullChurchMemberWithVerifiedStatusIsGranted() {
        authenticate();
        Member churchless = new Member();
        churchless.setId(5L);
        when(securityUtils.getLoggedInUser()).thenReturn(churchless);
        when(verificationService.currentStatusOf(5L))
                .thenReturn(MemberVerificationStatus.VERIFIED);

        ResponseEntity<Map<String, Object>> response = controller()
                .access(Map.of("feature", "contributions", "churchId", 7L));

        assertEquals(200, response.getStatusCode().value());
        assertEquals(true, response.getBody().get("granted"));
        assertEquals(7L, response.getBody().get("churchId"));
    }

    @Test
    void blankChurchIdTextFailsValidation() {
        authenticate();
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("feature", "contributions");
        body.put("churchId", "   ");

        ResponseEntity<Map<String, Object>> response = controller().access(body);

        assertEquals(422, response.getStatusCode().value());
        assertEquals("VALIDATION_FAILED", response.getBody().get("error"));
        assertTrue(((Map<?, ?>) response.getBody().get("fields")).containsKey("churchId"));
        verifyNoInteractions(verificationService);
        verifyNoInteractions(securityUtils);
    }

    @Test
    void nullChurchIdValueFailsValidation() {
        authenticate();
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("feature", "contributions");
        body.put("churchId", null);

        ResponseEntity<Map<String, Object>> response = controller().access(body);

        assertEquals(422, response.getStatusCode().value());
        assertEquals("VALIDATION_FAILED", response.getBody().get("error"));
        verifyNoInteractions(verificationService);
        verifyNoInteractions(securityUtils);
    }

    @Test
    void lazyChurchLoadFailureIsGated() {
        authenticate();
        Member member = mock(Member.class);
        when(member.getId()).thenReturn(5L);
        when(member.getChurch()).thenThrow(new RuntimeException("lazy load outside session"));
        when(securityUtils.getLoggedInUser()).thenReturn(member);
        when(verificationService.currentStatusOf(5L))
                .thenReturn(MemberVerificationStatus.PENDING_VERIFICATION);

        ResponseEntity<Map<String, Object>> response = controller()
                .access(Map.of("feature", "contributions", "churchId", 7L));

        assertEquals(403, response.getStatusCode().value());
        assertEquals("STATUS_GATED", response.getBody().get("error"));
        assertEquals(MemberVerificationStatus.PENDING_VERIFICATION,
                response.getBody().get("currentStatus"));
    }
}
