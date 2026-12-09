package com.mikkytrionze.churchmanagement.churchAdmin.application.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.mikkytrionze.churchmanagement.church.domain.model.Church;
import com.mikkytrionze.churchmanagement.church.domain.repository.ChurchRepository;
import com.mikkytrionze.churchmanagement.member.domain.model.Member;
import com.mikkytrionze.churchmanagement.member.domain.repository.MemberRepository;
import com.mikkytrionze.churchmanagement.shared.exception.ResourceNotFoundException;
import com.mikkytrionze.churchmanagement.shared.security.SecurityUtils;
import com.mikkytrionze.churchmanagement.shared.security.SelfTargetGuard;
import java.util.Optional;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

@ExtendWith(MockitoExtension.class)
class CovPushAdminScopeRound4ChurchAdminTest {

    @Mock
    private MemberRepository memberRepository;

    @Mock
    private ChurchRepository churchRepository;

    @Mock
    private ChurchAdminEventOutbox churchAdminEventOutbox;

    @Mock
    private SelfTargetGuard selfTargetGuard;

    @Mock
    private SecurityUtils securityUtils;

    private ChurchAdminServiceImpl churchAdminService;
    private Church church;
    private Member newAdmin;

    @BeforeEach
    void setUp() {
        churchAdminService = new ChurchAdminServiceImpl(memberRepository, churchRepository,
                churchAdminEventOutbox, selfTargetGuard, securityUtils);
        church = Church.builder().id(5L).name("Main Church").address("Address").build();
        newAdmin = Member.builder().id(1L).userId(100L).firstName("New").lastName("Admin")
                .church(church).isAdmin(false).build();
    }

    @AfterEach
    void clearSync() {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.clearSynchronization();
        }
    }

    @Test
    void setChurchAdmin_rejectsMissingRowLockTarget() {
        when(memberRepository.findById(1L)).thenReturn(Optional.of(newAdmin));
        when(churchRepository.findByIdForUpdate(5L)).thenReturn(Optional.empty());

        assertThrows(ResourceNotFoundException.class, () -> churchAdminService.setChurchAdmin(1L));
        verify(memberRepository, never()).save(any());
    }

    @Test
    void setChurchAdmin_skipsDowngradeWhenPromotingCurrentAdmin() {
        when(memberRepository.findById(1L)).thenReturn(Optional.of(newAdmin));
        when(churchRepository.findByIdForUpdate(5L)).thenReturn(Optional.of(church));
        when(memberRepository.findByChurchIdAndIsAdminTrue(5L)).thenReturn(Optional.of(newAdmin));
        when(churchAdminEventOutbox.enqueueChurchAdminUpdated(true, 5L, 100L)).thenReturn(11L);

        assertTrue(churchAdminService.setChurchAdmin(1L));
        assertTrue(newAdmin.isAdmin());
        verify(memberRepository).save(newAdmin);
        verify(churchAdminEventOutbox, never()).enqueueChurchAdminUpdated(eq(false), eq(5L), any());
        verify(churchAdminEventOutbox).dispatch(11L);
    }

    @Test
    void setChurchAdmin_dispatchesAfterCommitInsideTransaction() {
        TransactionSynchronizationManager.initSynchronization();
        when(memberRepository.findById(1L)).thenReturn(Optional.of(newAdmin));
        when(churchRepository.findByIdForUpdate(5L)).thenReturn(Optional.of(church));
        when(memberRepository.findByChurchIdAndIsAdminTrue(5L)).thenReturn(Optional.empty());
        when(churchAdminEventOutbox.enqueueChurchAdminUpdated(true, 5L, 100L)).thenReturn(11L);

        assertTrue(churchAdminService.setChurchAdmin(1L));
        assertEquals(1, TransactionSynchronizationManager.getSynchronizations().size());

        for (TransactionSynchronization sync : TransactionSynchronizationManager.getSynchronizations()) {
            sync.afterCommit();
        }
        verify(churchAdminEventOutbox).dispatch(11L);
    }

    @Test
    void setChurchAdmin_swallowsBrokerFailureAfterCommit() {
        TransactionSynchronizationManager.initSynchronization();
        when(memberRepository.findById(1L)).thenReturn(Optional.of(newAdmin));
        when(churchRepository.findByIdForUpdate(5L)).thenReturn(Optional.of(church));
        when(memberRepository.findByChurchIdAndIsAdminTrue(5L)).thenReturn(Optional.empty());
        when(churchAdminEventOutbox.enqueueChurchAdminUpdated(true, 5L, 100L)).thenReturn(11L);
        doThrow(new RuntimeException("broker down")).when(churchAdminEventOutbox).dispatch(11L);

        assertTrue(churchAdminService.setChurchAdmin(1L));

        for (TransactionSynchronization sync : TransactionSynchronizationManager.getSynchronizations()) {
            sync.afterCommit();
        }
        verify(churchAdminEventOutbox).dispatch(11L);
    }
}
