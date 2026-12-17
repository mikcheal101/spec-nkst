package com.mikkytrionze.churchmanagement.member.application.service;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.mikkytrionze.churchmanagement.church.domain.model.Church;
import com.mikkytrionze.churchmanagement.church.domain.repository.ChurchRepository;
import com.mikkytrionze.churchmanagement.church.domain.repository.UserChurchScopeRepository;
import com.mikkytrionze.churchmanagement.churchAdmin.domain.repository.SubChurchAdminAssignmentRepository;
import com.mikkytrionze.churchmanagement.deacon.domain.repository.DeaconRepository;
import com.mikkytrionze.churchmanagement.elder.domain.repository.ElderRepository;
import com.mikkytrionze.churchmanagement.member.domain.model.Member;
import com.mikkytrionze.churchmanagement.member.domain.repository.MemberRepository;
import com.mikkytrionze.churchmanagement.member.domain.service.BaptismRecordService;
import com.mikkytrionze.churchmanagement.member.infrastructure.credentials.CredentialProvisioningClient;
import com.mikkytrionze.churchmanagement.member.infrastructure.directory.IdentityDirectoryClient;
import com.mikkytrionze.churchmanagement.member.infrastructure.messaging.outbox.MemberEventOutbox;
import com.mikkytrionze.churchmanagement.member.tier.TierAuditEmitter;
import com.mikkytrionze.churchmanagement.shared.audit.SecurityDenialAuditService;
import com.mikkytrionze.churchmanagement.shared.exception.ResourceNotFoundException;
import com.mikkytrionze.churchmanagement.shared.security.SelfTargetGuard;
import com.mikkytrionze.churchmanagement.shared.security.SecurityUtils;
import com.mikkytrionze.churchmanagement.shared.security.TierScopeResolver;
import com.mikkytrionze.churchmanagement.shared.util.PhoneNumberNormalizer;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * T081 Round 5: reachable misses in {@link MemberServiceImpl} (154/158, 697, 716, 768, 796, 803).
 * Behavioral exact-assertion tests for reachable sides only; proven-dead guards are not forced.
 */
@ExtendWith(MockitoExtension.class)
class CovPushCoreRound5MemberTest {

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

    private MemberServiceImpl service() {
        return new MemberServiceImpl(memberRepository, baptismRecordService, churchRepository,
                securityUtils, memberEventOutbox, credentialProvisioningClient,
                phoneNumberNormalizer, transactionManager, jdbcTemplate, selfTargetGuard,
                denialAuditService, identityDirectoryClient, userChurchScopeRepository,
                assignmentRepository, deaconRepository, elderRepository, tierScopeResolver,
                tierAuditEmitter);
    }

    private static Church church(Long id) {
        Church c = Church.builder().name("C").address("A").status("ACTIVE").build();
        c.setId(id);
        return c;
    }

    private static Member member(Long id, Long userId, Long churchId) {
        Member m = new Member();
        m.setId(id);
        m.setUserId(userId);
        m.setChurch(churchId == null ? null : church(churchId));
        return m;
    }

    @Test
    void afterCommitBrokerFailureIsSwallowed() {
        Member target = member(3L, 11L, 7L);
        target.setTel("08030000000");
        when(memberRepository.findById(3L)).thenReturn(Optional.of(target));
        when(securityUtils.hasChurchScope(7L, true)).thenReturn(true);
        when(memberRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        when(memberEventOutbox.enqueueMemberDeleted(eq(3L), eq(11L), any()))
                .thenReturn(new MemberEventOutbox.Enqueued(9L, "evt-9"));
        doThrow(new RuntimeException("broker down")).when(memberEventOutbox).dispatch(9L);
        TransactionSynchronizationManager.initSynchronization();
        try {
            assertDoesNotThrow(() -> service().deleteMember(3L));
            verify(memberEventOutbox, never()).dispatch(anyLong());
            assertDoesNotThrow(() -> TransactionSynchronizationManager.getSynchronizations()
                    .forEach(s -> s.afterCommit()));
            verify(memberEventOutbox, times(1)).dispatch(9L);
        } finally {
            TransactionSynchronizationManager.clearSynchronization();
        }
        assertTrue(target.isDeleted());
    }

    @Test
    void getDirectoryServesVisibleChurch() {
        Member target = member(7L, 11L, 1L);
        target.setFirstName("Ada");
        when(memberRepository.findWithChurchById(7L)).thenReturn(Optional.of(target));
        when(securityUtils.isSuperAdmin()).thenReturn(false);
        when(securityUtils.getScopedChurchIds()).thenReturn(Set.of(1L));

        var response = service().getDirectory(7L);

        assertEquals(7L, response.getId());
        assertEquals("Ada", response.getFirstName());
        assertTrue(response.isReadOnly());
        assertEquals(1L, response.getChurch().getId());
        verify(denialAuditService, never()).recordDenied(any(), any(), any(), any());
    }

    @Test
    void getDirectoryByUserServesSuperAdminWithoutAffiliation() {
        when(assignmentRepository.findByAssigneeUserIdAndStatus(eq(5L), any())).thenReturn(List.of());
        when(userChurchScopeRepository.findByUserId(5L)).thenReturn(List.of());
        when(securityUtils.isSuperAdmin()).thenReturn(true);
        when(identityDirectoryClient.find(5L)).thenReturn(Optional.of(
                new IdentityDirectoryClient.DirectoryIdentity(5L, "op", "Op Full", "op@x.test", "080")));

        var response = service().getDirectoryByUser(5L);

        assertEquals(5L, response.getUserId());
        assertEquals("op", response.getUsername());
        assertEquals("Op Full", response.getFullName());
        assertTrue(response.isReadOnly());
        assertNull(response.getChurch());
        verify(denialAuditService, never()).recordDenied(any(), any(), any(), any());
        verify(churchRepository, never()).findById(anyLong());
    }

    @Test
    void getAllMembersUsesNullExcludeForNonManagementViewer() {
        var pageable = Pageable.unpaged();
        when(securityUtils.isSuperAdmin()).thenReturn(false);
        when(securityUtils.isManagementViewer()).thenReturn(false);
        when(securityUtils.getScopedChurchIds()).thenReturn(Set.of(7L));
        when(memberRepository.findAllByChurchIdInExcluding(eq(Set.of(7L)), isNull(), eq(pageable)))
                .thenReturn(new PageImpl<>(List.of()));

        assertTrue(service().getAllMembers(pageable, null).isEmpty());
        verify(memberRepository).findAllByChurchIdInExcluding(eq(Set.of(7L)), isNull(), eq(pageable));
    }

    @Test
    void getAllMembersUsesNullExcludeWhenViewerHasNoRow() {
        var pageable = Pageable.unpaged();
        when(securityUtils.isSuperAdmin()).thenReturn(false);
        when(securityUtils.isManagementViewer()).thenReturn(true);
        when(securityUtils.getCurrentMemberOrNull()).thenReturn(null);
        when(securityUtils.getScopedChurchIds()).thenReturn(Set.of(7L));
        when(memberRepository.findAllByChurchIdInExcluding(eq(Set.of(7L)), isNull(), eq(pageable)))
                .thenReturn(new PageImpl<>(List.of()));

        assertTrue(service().getAllMembers(pageable, null).isEmpty());
        verify(memberRepository).findAllByChurchIdInExcluding(eq(Set.of(7L)), isNull(), eq(pageable));
    }

    @Test
    void getByIdDeniesChurchlessRow() {
        when(memberRepository.findById(3L)).thenReturn(Optional.of(member(3L, 11L, null)));

        ResourceNotFoundException thrown =
                assertThrows(ResourceNotFoundException.class, () -> service().getById(3L));

        assertEquals("Member not found with id: 3", thrown.getMessage());
        verify(denialAuditService).recordDenied("MEMBER_READ", "MEMBER", "3", "MEMBER_OUTSIDE_SCOPE");
    }

    @Test
    void deleteMemberDeniesChurchlessRow() {
        when(memberRepository.findById(3L)).thenReturn(Optional.of(member(3L, 11L, null)));

        ResourceNotFoundException thrown =
                assertThrows(ResourceNotFoundException.class, () -> service().deleteMember(3L));

        assertEquals("Member not found with id: 3", thrown.getMessage());
        verify(denialAuditService).recordDenied("MEMBER_DELETE", "MEMBER", "3", "MEMBER_OUTSIDE_SCOPE");
        verify(memberRepository, never()).save(any());
        verifyNoInteractions(memberEventOutbox, deaconRepository, elderRepository);
    }
}
