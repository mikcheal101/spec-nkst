package com.mikkytrionze.churchmanagement.member.api;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import com.mikkytrionze.churchmanagement.church.domain.repository.ChurchRepository;
import com.mikkytrionze.churchmanagement.member.api.request.MemberRequest;
import com.mikkytrionze.churchmanagement.member.application.service.MemberServiceImpl;
import com.mikkytrionze.churchmanagement.member.domain.repository.MemberRepository;
import com.mikkytrionze.churchmanagement.member.domain.service.BaptismRecordService;
import com.mikkytrionze.churchmanagement.member.infrastructure.credentials.CredentialProvisioningClient;
import com.mikkytrionze.churchmanagement.member.infrastructure.directory.IdentityDirectoryClient;
import com.mikkytrionze.churchmanagement.member.infrastructure.messaging.outbox.MemberEventOutbox;
import com.mikkytrionze.churchmanagement.shared.audit.SecurityDenialAuditService;
import com.mikkytrionze.churchmanagement.shared.exception.handler.GlobalExceptionHandler;
import com.mikkytrionze.churchmanagement.shared.security.SecurityUtils;
import com.mikkytrionze.churchmanagement.shared.security.SelfTargetGuard;
import com.mikkytrionze.churchmanagement.shared.util.PhoneNumberNormalizer;
import jakarta.servlet.http.HttpServletRequest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.access.AccessDeniedException;

/**
 * T077 - a create with a foreign churchId is denied with 403 AUTHZ_FORBIDDEN
 * before any member row, outbox row, or credential call is made.
 */
@ExtendWith(MockitoExtension.class)
class MemberCreateScopeContractTest {

    @Mock private MemberRepository memberRepository;
    @Mock private BaptismRecordService baptismRecordService;
    @Mock private ChurchRepository churchRepository;
    @Mock private SecurityUtils securityUtils;
    @Mock private MemberEventOutbox memberEventOutbox;
    @Mock private CredentialProvisioningClient credentialProvisioningClient;
    @Mock private PhoneNumberNormalizer phoneNumberNormalizer;
    @Mock private org.springframework.transaction.PlatformTransactionManager transactionManager;
    @Mock private SelfTargetGuard selfTargetGuard;
    @Mock private SecurityDenialAuditService denialAuditService;
    @Mock private IdentityDirectoryClient identityDirectoryClient;
    @Mock private com.mikkytrionze.churchmanagement.church.domain.repository.UserChurchScopeRepository userChurchScopeRepository;
    @Mock private com.mikkytrionze.churchmanagement.churchAdmin.domain.repository.SubChurchAdminAssignmentRepository assignmentRepository;
    @Mock private org.springframework.jdbc.core.JdbcTemplate jdbcTemplate;

    @InjectMocks
    private MemberServiceImpl service;

    @Test
    void foreignChurchIdDeniedWithNoMemberOrCredentialRow() {
        doThrow(new AccessDeniedException("Church scope denied"))
                .when(securityUtils).assertChurchScope(9L);
        MemberRequest request = MemberRequest.builder()
                .firstName("A").lastName("B").tel("0800000001").gender("MALE")
                .isBaptised(false).churchId(9L).build();

        assertThatThrownBy(() -> service.saveMember(request))
                .isInstanceOf(AccessDeniedException.class);

        verify(memberRepository, never()).save(any());
        verify(memberRepository, never()).saveAndFlush(any());
        verify(memberEventOutbox, never()).enqueueMemberCreated(any(), any(), any());
        verify(credentialProvisioningClient, never()).provision(any(), any(), any());
    }

    @Test
    void scopeDenialMapsTo403AuthzForbidden() {
        var handler = new GlobalExceptionHandler();
        var response = handler.handleAccessDenied(
                new AccessDeniedException("denied"), mock(HttpServletRequest.class));

        assertEquals(403, response.getStatusCode().value());
        assertEquals("AUTHZ_FORBIDDEN", response.getBody().getCode());
    }
}
