package com.mikkytrionze.churchmanagement.member.api;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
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
import com.mikkytrionze.churchmanagement.shared.security.SecurityUtils;
import com.mikkytrionze.churchmanagement.shared.security.SelfTargetGuard;
import com.mikkytrionze.churchmanagement.shared.util.PhoneNumberNormalizer;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.access.AccessDeniedException;

/**
 * T031 - an out-of-scope create is denied at the scope boundary before any member row, outbox
 * row, or credential call is made.
 */
@ExtendWith(MockitoExtension.class)
class MemberCreateScopeTest {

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
    void outOfScopeChurchIsDeniedWithNoRowOutboxOrCredentialSideEffect() {
        doThrow(new AccessDeniedException("Church scope denied"))
                .when(securityUtils).assertChurchScope(9L);
        MemberRequest request = MemberRequest.builder()
                .firstName("A").lastName("B").tel("0800000001").gender("MALE")
                .isBaptised(false).churchId(9L).build();

        assertThatThrownBy(() -> service.saveMember(request))
                .isInstanceOf(AccessDeniedException.class);

        verify(churchRepository, never()).findById(any());
        verify(memberRepository, never()).save(any());
        verify(memberRepository, never()).saveAndFlush(any());
        verify(memberEventOutbox, never()).enqueueMemberCreated(any(), any(), any());
        verify(credentialProvisioningClient, never()).provision(any(), any(), any());
    }
}
