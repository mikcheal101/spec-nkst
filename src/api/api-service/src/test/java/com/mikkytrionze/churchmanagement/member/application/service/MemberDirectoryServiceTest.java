package com.mikkytrionze.churchmanagement.member.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.mikkytrionze.churchmanagement.church.domain.model.Church;
import com.mikkytrionze.churchmanagement.church.domain.repository.ChurchRepository;
import com.mikkytrionze.churchmanagement.church.domain.repository.UserChurchScopeRepository;
import com.mikkytrionze.churchmanagement.churchAdmin.domain.model.SubChurchAdminAssignment;
import com.mikkytrionze.churchmanagement.churchAdmin.domain.repository.SubChurchAdminAssignmentRepository;
import com.mikkytrionze.churchmanagement.member.domain.model.Member;
import com.mikkytrionze.churchmanagement.member.domain.repository.MemberRepository;
import com.mikkytrionze.churchmanagement.member.domain.service.BaptismRecordService;
import com.mikkytrionze.churchmanagement.member.infrastructure.directory.IdentityDirectoryClient;
import com.mikkytrionze.churchmanagement.shared.audit.SecurityDenialAuditService;
import com.mikkytrionze.churchmanagement.shared.exception.ResourceNotFoundException;
import com.mikkytrionze.churchmanagement.shared.security.SecurityUtils;
import com.mikkytrionze.churchmanagement.shared.security.SelfTargetGuard;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class MemberDirectoryServiceTest {

    @Mock private MemberRepository memberRepository;
    @Mock private BaptismRecordService baptismRecordService;
    @Mock private ChurchRepository churchRepository;
    @Mock private SecurityUtils securityUtils;
    @Mock private SelfTargetGuard selfTargetGuard;
    @Mock private SecurityDenialAuditService denialAuditService;
    @Mock private IdentityDirectoryClient identityDirectoryClient;
    @Mock private UserChurchScopeRepository userChurchScopeRepository;
    @Mock private SubChurchAdminAssignmentRepository assignmentRepository;
    @Mock private com.mikkytrionze.churchmanagement.member.infrastructure.messaging.outbox.MemberEventOutbox memberEventOutbox;
    @Mock private com.mikkytrionze.churchmanagement.member.infrastructure.credentials.CredentialProvisioningClient credentialProvisioningClient;
    @Mock private com.mikkytrionze.churchmanagement.shared.util.PhoneNumberNormalizer phoneNumberNormalizer;
    @Mock private org.springframework.transaction.PlatformTransactionManager transactionManager;

    @InjectMocks
    private MemberServiceImpl service;

    @BeforeEach
    void defaults() {
        org.mockito.Mockito.lenient().when(securityUtils.isSuperAdmin()).thenReturn(false);
        org.mockito.Mockito.lenient().when(securityUtils.hasChurchScope(anyLong(), eq(true))).thenReturn(true);
    }

    private Church church(long id, String name) {
        return Church.builder().id(id).name(name).address(name + " address").build();
    }

    @Test
    void inScopeDirectoryReturnsTheProjection() {
        Church church = church(1L, "A");
        Member member = Member.builder().id(7L).firstName("Ada").lastName("Obi").church(church).build();
        when(memberRepository.findWithChurchById(7L)).thenReturn(Optional.of(member));
        when(securityUtils.getScopedChurchIds()).thenReturn(Set.of(1L));

        var response = service.getDirectory(7L);

        assertThat(response.getId()).isEqualTo(7L);
        assertThat(response.isReadOnly()).isTrue();
        assertThat(response.getChurch().getName()).isEqualTo("A");
    }

    @Test
    void outOfScopeExistingMemberWritesExactlyOneDenialAnd404s() {
        Church church = church(9L, "B");
        Member member = Member.builder().id(7L).firstName("Ada").church(church).build();
        when(memberRepository.findWithChurchById(7L)).thenReturn(Optional.of(member));
        when(securityUtils.getScopedChurchIds()).thenReturn(Set.of(1L));

        assertThatThrownBy(() -> service.getDirectory(7L))
                .isInstanceOf(ResourceNotFoundException.class);

        verify(denialAuditService).recordDenied("MEMBER_READ", "MEMBER", "7", "MEMBER_OUTSIDE_SCOPE");
    }

    @Test
    void missingMemberWritesNoDenial() {
        when(memberRepository.findWithChurchById(7L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.getDirectory(7L))
                .isInstanceOf(ResourceNotFoundException.class);

        verify(denialAuditService, org.mockito.Mockito.never()).recordDenied(
                org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any(),
                org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any());
    }

    @Test
    void byUserResolvesActiveAssignmentsBeforeScopesAndOrdersDeterministically() {
        Church assignmentChurch = church(2L, "A1");
        Church firstScope = church(1L, "A");
        Church thirdScope = church(3L, "A1a");
        when(assignmentRepository.findByAssigneeUserIdAndStatus(77L,
                SubChurchAdminAssignment.Status.ACTIVE)).thenReturn(List.of(
                assignment(assignmentChurch)));
        when(userChurchScopeRepository.findByUserId(77L)).thenReturn(List.of(
                scope(thirdScope), scope(firstScope)));
        when(securityUtils.getScopedChurchIds()).thenReturn(Set.of(1L, 2L, 3L));
        when(churchRepository.findById(2L)).thenReturn(Optional.of(assignmentChurch));
        when(identityDirectoryClient.find(77L)).thenReturn(Optional.of(
                new IdentityDirectoryClient.DirectoryIdentity(77L, "admin-a", "Admin A",
                        "a@example.test", "080")));

        var response = service.getDirectoryByUser(77L);

        assertThat(response.getChurch().getId()).isEqualTo(2L);
        assertThat(response.getFullName()).isEqualTo("Admin A");
        assertThat(response.isReadOnly()).isTrue();
        verify(churchRepository).findById(2L);
    }

    @Test
    void byUserFallsBackToScopesAndUsesTheLowestAuthorizedChurch() {
        Church firstScope = church(1L, "A");
        Church thirdScope = church(3L, "A1a");
        when(assignmentRepository.findByAssigneeUserIdAndStatus(77L,
                SubChurchAdminAssignment.Status.ACTIVE)).thenReturn(List.of());
        when(userChurchScopeRepository.findByUserId(77L)).thenReturn(List.of(
                scope(thirdScope), scope(firstScope)));
        when(securityUtils.getScopedChurchIds()).thenReturn(Set.of(1L, 3L));
        when(churchRepository.findById(1L)).thenReturn(Optional.of(firstScope));
        when(identityDirectoryClient.find(77L)).thenReturn(Optional.of(
                new IdentityDirectoryClient.DirectoryIdentity(77L, "admin-a", "Admin A",
                        "a@example.test", "080")));

        assertThat(service.getDirectoryByUser(77L).getChurch().getId()).isEqualTo(1L);
    }

    @Test
    void byUserWithoutAnyAffiliationIsANonDisclosing404() {
        when(assignmentRepository.findByAssigneeUserIdAndStatus(77L,
                SubChurchAdminAssignment.Status.ACTIVE)).thenReturn(List.of());
        when(userChurchScopeRepository.findByUserId(77L)).thenReturn(List.of());

        assertThatThrownBy(() -> service.getDirectoryByUser(77L))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void superAdminWithoutAnyAffiliationStillGetsTheIdentityProjection() {
        when(securityUtils.isSuperAdmin()).thenReturn(true);
        when(assignmentRepository.findByAssigneeUserIdAndStatus(77L,
                SubChurchAdminAssignment.Status.ACTIVE)).thenReturn(List.of());
        when(userChurchScopeRepository.findByUserId(77L)).thenReturn(List.of());
        when(identityDirectoryClient.find(77L)).thenReturn(Optional.of(
                new IdentityDirectoryClient.DirectoryIdentity(77L, "root", "Root Operator",
                        "root@example.test", "080")));

        var response = service.getDirectoryByUser(77L);

        assertThat(response.getUsername()).isEqualTo("root");
        assertThat(response.getChurch()).isNull();
        verify(churchRepository, org.mockito.Mockito.never()).findById(anyLong());
        verify(denialAuditService, org.mockito.Mockito.never()).recordDenied(
                org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any(),
                org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any());
    }

    private SubChurchAdminAssignment assignment(Church church) {
        return SubChurchAdminAssignment.builder().church(church)
                .status(SubChurchAdminAssignment.Status.ACTIVE).build();
    }

    private com.mikkytrionze.churchmanagement.church.domain.model.UserChurchScope scope(Church church) {
        return com.mikkytrionze.churchmanagement.church.domain.model.UserChurchScope.builder()
                .church(church).build();
    }
}
