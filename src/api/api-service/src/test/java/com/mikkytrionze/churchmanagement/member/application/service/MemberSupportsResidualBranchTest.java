package com.mikkytrionze.churchmanagement.member.application.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.mikkytrionze.churchmanagement.church.domain.model.Church;
import com.mikkytrionze.churchmanagement.church.domain.repository.ChurchRepository;
import com.mikkytrionze.churchmanagement.church.domain.repository.UserChurchScopeRepository;
import com.mikkytrionze.churchmanagement.churchAdmin.domain.repository.SubChurchAdminAssignmentRepository;
import com.mikkytrionze.churchmanagement.deacon.domain.repository.DeaconRepository;
import com.mikkytrionze.churchmanagement.elder.domain.repository.ElderRepository;
import com.mikkytrionze.churchmanagement.member.api.request.UpdateMemberRequest;
import com.mikkytrionze.churchmanagement.member.domain.model.Member;
import com.mikkytrionze.churchmanagement.member.domain.repository.MemberRepository;
import com.mikkytrionze.churchmanagement.member.domain.service.BaptismRecordService;
import com.mikkytrionze.churchmanagement.member.infrastructure.credentials.CredentialProvisioningClient;
import com.mikkytrionze.churchmanagement.member.infrastructure.directory.IdentityDirectoryClient;
import com.mikkytrionze.churchmanagement.member.infrastructure.messaging.outbox.MemberEventOutbox;
import com.mikkytrionze.churchmanagement.member.tier.TierAuditEmitter;
import com.mikkytrionze.churchmanagement.shared.audit.SecurityDenialAuditService;
import com.mikkytrionze.churchmanagement.shared.exception.ResourceNotFoundException;
import com.mikkytrionze.churchmanagement.shared.security.SecurityUtils;
import com.mikkytrionze.churchmanagement.shared.security.SelfTargetGuard;
import com.mikkytrionze.churchmanagement.shared.security.TierScopeResolver;
import com.mikkytrionze.churchmanagement.shared.util.PhoneNumberNormalizer;

import java.util.List;
import java.util.Optional;
import java.util.Set;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;

/** Residual branches of the extracted member supports, driven through reaching caller paths. */
@ExtendWith(MockitoExtension.class)
class MemberSupportsResidualBranchTest {

    @Mock private MemberRepository memberRepository;
    @Mock private BaptismRecordService baptismRecordService;
    @Mock private ChurchRepository churchRepository;
    @Mock private SecurityUtils securityUtils;
    @Mock private MemberEventOutbox memberEventOutbox;
    @Mock private CredentialProvisioningClient credentialProvisioningClient;
    @Mock private PhoneNumberNormalizer phoneNumberNormalizer;
    @Mock private PlatformTransactionManager transactionManager;
    @Mock private JdbcTemplate jdbcTemplate;
    @Mock private SelfTargetGuard selfTargetGuard;
    @Mock private SecurityDenialAuditService denialAuditService;
    @Mock private IdentityDirectoryClient identityDirectoryClient;
    @Mock private UserChurchScopeRepository userChurchScopeRepository;
    @Mock private SubChurchAdminAssignmentRepository assignmentRepository;
    @Mock private DeaconRepository deaconRepository;
    @Mock private ElderRepository elderRepository;
    @Mock private TierScopeResolver tierScopeResolver;
    @Mock private TierAuditEmitter tierAuditEmitter;
    @Mock private MemberScopeGuardSupport scopeGuard;

    @InjectMocks private MemberServiceImpl service;

    private final Pageable pageable = PageRequest.of(0, 20);

    private static Church church(Long id) {
        Church church = Church.builder().name("C").address("A").status("ACTIVE").build();
        church.setId(id);
        return church;
    }

    private static Member member(Long id, Long churchId) {
        Member member = new Member();
        member.setId(id);
        member.setChurch(church(churchId));
        return member;
    }

    private MemberQuerySupport query() {
        return new MemberQuerySupport(memberRepository, securityUtils, scopeGuard);
    }

    @Test
    void loadMemberIgnoresNonPositiveChurchId() {
        Member saved = member(7L, 9L);
        when(memberRepository.findById(7L)).thenReturn(Optional.of(saved));

        // Zero church id stays unscoped, same as the facade's null calls.
        assertSame(saved, query().loadMember(7L, 0L));
    }

    @Test
    void loadMemberReturnsMemberForMatchingChurch() {
        Member saved = member(7L, 9L);
        when(memberRepository.findById(7L)).thenReturn(Optional.of(saved));

        assertSame(saved, query().loadMember(7L, 9L));
    }

    @Test
    void loadMemberRejectsMismatchedChurchAsNotFound() {
        Member saved = member(7L, 9L);
        when(memberRepository.findById(7L)).thenReturn(Optional.of(saved));

        ResourceNotFoundException denial =
                assertThrows(ResourceNotFoundException.class, () -> query().loadMember(7L, 4L));
        assertEquals("Member not found with id: 7", denial.getMessage());
    }

    @Test
    void superAdminChurchListSkipsSelfExclusionLookup() {
        when(securityUtils.isSuperAdmin()).thenReturn(true);
        when(memberRepository.findAllByChurchIdExcluding(1L, null, pageable))
                .thenReturn(new PageImpl<>(List.of()));

        assertTrue(service.getAllChurchMembers(1L, pageable).isEmpty());

        // Super-admin short-circuit returns before any viewer check.
        verify(memberRepository).findAllByChurchIdExcluding(1L, null, pageable);
        verify(securityUtils, never()).isManagementViewer();
        verify(securityUtils, never()).getCurrentMemberOrNull();
    }

    @Test
    void readDenialAuditsOutsideScopeAsNotFound() {
        when(memberRepository.findById(7L)).thenReturn(Optional.of(member(7L, 9L)));
        when(securityUtils.isSuperAdmin()).thenReturn(false);
        when(securityUtils.getScopedChurchIds()).thenReturn(Set.of(1L));

        ResourceNotFoundException denial =
                assertThrows(ResourceNotFoundException.class, () -> service.getById(7L));

        assertEquals("Member not found with id: 7", denial.getMessage());
        verify(denialAuditService).recordDenied("MEMBER_READ", "MEMBER", "7",
                "MEMBER_OUTSIDE_SCOPE");
    }

    @Test
    void writeDenialAuditsOutsideScopeAsNotFound() {
        when(memberRepository.findById(3L)).thenReturn(Optional.of(member(3L, 9L)));
        when(securityUtils.hasChurchScope(9L, true)).thenReturn(false);
        UpdateMemberRequest request =
                UpdateMemberRequest.builder().isBaptised(false).churchId(null).build();

        ResourceNotFoundException denial = assertThrows(ResourceNotFoundException.class,
                () -> service.updateMember(3L, request));

        assertEquals("Member not found with id: 3", denial.getMessage());
        verify(denialAuditService).recordDenied("MEMBER_UPDATE", "MEMBER", "3",
                "MEMBER_OUTSIDE_SCOPE");
        verify(memberRepository, never()).save(any());
    }
}
