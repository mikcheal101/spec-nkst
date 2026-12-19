package com.mikkytrionze.churchmanagement.member.application.service;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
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
 * T081 Round 6: reachable residuals in {@link MemberServiceImpl}.
 *
 * <p>Pins the two deny paths Round 5 never exercised (churchless row via
 * {@code getDirectory} at line 697, unaffiliated non-super-admin via
 * {@code getDirectoryByUser} at line 716), the management-viewer self-row
 * exclusion at line 768, and the after-commit dispatch completions at lines
 * 154/158 plus the no-synchronization catch at 162-166.
 *
 * <p>JaCoCo note: a line whose statement unconditionally throws via a callee
 * (the four {@code denyMemberScope(...)} call sites) is executed but never
 * credited, because no probe fires after the throwing call. The deny bodies,
 * the {@code recordDenied} verifications, and the exact 404 messages below
 * prove the real lines run.
 */
@ExtendWith(MockitoExtension.class)
class CovPushRound6MemberTest {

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
    void getDirectoryDeniesChurchlessRow() {
        when(memberRepository.findWithChurchById(7L)).thenReturn(Optional.of(member(7L, 11L, null)));

        ResourceNotFoundException thrown =
                assertThrows(ResourceNotFoundException.class, () -> service().getDirectory(7L));

        assertEquals("Member not found with id: 7", thrown.getMessage());
        verify(denialAuditService).recordDenied("MEMBER_READ", "MEMBER", "7", "MEMBER_OUTSIDE_SCOPE");
    }

    @Test
    void getDirectoryByUserDeniesUnaffiliatedNonSuperAdmin() {
        when(assignmentRepository.findByAssigneeUserIdAndStatus(eq(5L), any())).thenReturn(List.of());
        when(userChurchScopeRepository.findByUserId(5L)).thenReturn(List.of());
        when(securityUtils.isSuperAdmin()).thenReturn(false);

        ResourceNotFoundException thrown = assertThrows(ResourceNotFoundException.class,
                () -> service().getDirectoryByUser(5L));

        assertEquals("Member not found with id: 5", thrown.getMessage());
        verify(denialAuditService).recordDenied("MEMBER_READ", "MEMBER", "5", "MEMBER_OUTSIDE_SCOPE");
    }

    @Test
    void getAllMembersExcludesViewerRow() {
        var pageable = Pageable.unpaged();
        when(securityUtils.isSuperAdmin()).thenReturn(false);
        when(securityUtils.isManagementViewer()).thenReturn(true);
        when(securityUtils.getCurrentMemberOrNull()).thenReturn(member(42L, 77L, 7L));
        when(securityUtils.getScopedChurchIds()).thenReturn(Set.of(7L));
        when(memberRepository.findAllByChurchIdInExcluding(eq(Set.of(7L)), eq(42L), eq(pageable)))
                .thenReturn(new PageImpl<>(List.of()));

        assertTrue(service().getAllMembers(pageable, null).isEmpty());
        verify(memberRepository).findAllByChurchIdInExcluding(eq(Set.of(7L)), eq(42L), eq(pageable));
    }

    @Test
    void deleteDefersDispatchNormallyAfterCommit() {
        Member target = member(3L, 11L, 7L);
        target.setTel("08030000000");
        when(memberRepository.findById(3L)).thenReturn(Optional.of(target));
        when(securityUtils.hasChurchScope(7L, true)).thenReturn(true);
        when(memberRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        when(memberEventOutbox.enqueueMemberDeleted(eq(3L), eq(11L), any()))
                .thenReturn(new MemberEventOutbox.Enqueued(9L, "evt-9"));
        TransactionSynchronizationManager.initSynchronization();
        try {
            service().deleteMember(3L);
            verify(memberEventOutbox, never()).dispatch(anyLong());
            TransactionSynchronizationManager.getSynchronizations()
                    .forEach(s -> s.afterCommit());
            verify(memberEventOutbox, times(1)).dispatch(9L);
        } finally {
            TransactionSynchronizationManager.clearSynchronization();
        }
        assertTrue(target.isDeleted());
    }

    @Test
    void deleteDispatchesNormallyWithoutSync() {
        Member target = member(3L, 11L, 7L);
        target.setTel("08030000000");
        when(memberRepository.findById(3L)).thenReturn(Optional.of(target));
        when(securityUtils.hasChurchScope(7L, true)).thenReturn(true);
        when(memberRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        when(memberEventOutbox.enqueueMemberDeleted(eq(3L), eq(11L), any()))
                .thenReturn(new MemberEventOutbox.Enqueued(9L, "evt-9"));

        service().deleteMember(3L);

        verify(memberEventOutbox, times(1)).dispatch(9L);
        assertTrue(target.isDeleted());
    }

    @Test
    void deleteDefersFailureWithoutSync() {
        Member target = member(3L, 11L, 7L);
        target.setTel("08030000000");
        when(memberRepository.findById(3L)).thenReturn(Optional.of(target));
        when(securityUtils.hasChurchScope(7L, true)).thenReturn(true);
        when(memberRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        when(memberEventOutbox.enqueueMemberDeleted(eq(3L), eq(11L), any()))
                .thenReturn(new MemberEventOutbox.Enqueued(9L, "evt-9"));
        doThrow(new RuntimeException("broker down")).when(memberEventOutbox).dispatch(9L);

        assertDoesNotThrow(() -> service().deleteMember(3L));

        verify(memberEventOutbox, times(1)).dispatch(9L);
        assertTrue(target.isDeleted());
    }
}
