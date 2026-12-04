package com.mikkytrionze.churchmanagement.churchAdmin.application.service;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.mikkytrionze.churchmanagement.church.domain.model.Church;
import com.mikkytrionze.churchmanagement.church.domain.repository.ChurchRepository;
import com.mikkytrionze.churchmanagement.member.domain.model.Member;
import com.mikkytrionze.churchmanagement.member.domain.repository.MemberRepository;
import com.mikkytrionze.churchmanagement.shared.exception.ResourceNotFoundException;
import com.mikkytrionze.churchmanagement.shared.security.SecurityUtils;
import com.mikkytrionze.churchmanagement.shared.security.SelfTargetGuard;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class ChurchAdminServiceImplTest {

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

    @InjectMocks
    private ChurchAdminServiceImpl churchAdminService;

    private Church church;
    private Member newAdmin;
    private Member existingAdmin;

    @BeforeEach
    void setUp() {
        church = Church.builder()
                .id(5L)
                .name("Main Church")
                .address("Address")
                .build();
        newAdmin = Member.builder()
                .id(1L)
                .userId(100L)
                .firstName("New")
                .lastName("Admin")
                .church(church)
                .isAdmin(false)
                .build();
        existingAdmin = Member.builder()
                .id(2L)
                .userId(200L)
                .firstName("Old")
                .lastName("Admin")
                .church(church)
                .isAdmin(true)
                .build();
    }

    @Test
    void shouldSetChurchAdmin_whenNoExistingAdmin() {
        when(memberRepository.findById(1L)).thenReturn(Optional.of(newAdmin));
        when(churchRepository.findByIdForUpdate(5L)).thenReturn(Optional.of(church));
        when(memberRepository.findByChurchIdAndIsAdminTrue(5L)).thenReturn(Optional.empty());
        when(churchAdminEventOutbox.enqueueChurchAdminUpdated(true, 5L, 100L)).thenReturn(11L);

        Boolean result = churchAdminService.setChurchAdmin(1L);

        assertTrue(result);
        assertTrue(newAdmin.isAdmin());
        verify(memberRepository).save(newAdmin);
        verify(churchAdminEventOutbox).enqueueChurchAdminUpdated(true, 5L, 100L);
        verify(churchAdminEventOutbox).dispatch(11L);
    }

    @Test
    void shouldSetChurchAdmin_whenExistingAdminPresent_andBothHaveUserIds() {
        when(memberRepository.findById(1L)).thenReturn(Optional.of(newAdmin));
        when(churchRepository.findByIdForUpdate(5L)).thenReturn(Optional.of(church));
        when(memberRepository.findByChurchIdAndIsAdminTrue(5L)).thenReturn(Optional.of(existingAdmin));
        when(churchAdminEventOutbox.enqueueChurchAdminUpdated(false, 5L, 200L)).thenReturn(21L);
        when(churchAdminEventOutbox.enqueueChurchAdminUpdated(true, 5L, 100L)).thenReturn(22L);

        Boolean result = churchAdminService.setChurchAdmin(1L);

        assertTrue(result);
        assertFalse(existingAdmin.isAdmin());
        assertTrue(newAdmin.isAdmin());
        verify(memberRepository).save(existingAdmin);
        verify(memberRepository).save(newAdmin);
        verify(churchAdminEventOutbox).enqueueChurchAdminUpdated(false, 5L, 200L);
        verify(churchAdminEventOutbox).enqueueChurchAdminUpdated(true, 5L, 100L);
        verify(churchAdminEventOutbox).dispatch(21L);
        verify(churchAdminEventOutbox).dispatch(22L);
    }

    @Test
    void shouldSetChurchAdmin_whenExistingAdminHasNullUserId() {
        existingAdmin.setUserId(null);
        when(memberRepository.findById(1L)).thenReturn(Optional.of(newAdmin));
        when(churchRepository.findByIdForUpdate(5L)).thenReturn(Optional.of(church));
        when(memberRepository.findByChurchIdAndIsAdminTrue(5L)).thenReturn(Optional.of(existingAdmin));
        when(churchAdminEventOutbox.enqueueChurchAdminUpdated(true, 5L, 100L)).thenReturn(22L);

        Boolean result = churchAdminService.setChurchAdmin(1L);

        assertTrue(result);
        assertFalse(existingAdmin.isAdmin());
        assertTrue(newAdmin.isAdmin());
        verify(memberRepository).save(existingAdmin);
        verify(memberRepository).save(newAdmin);
        verify(churchAdminEventOutbox).enqueueChurchAdminUpdated(true, 5L, 100L);
        verify(churchAdminEventOutbox, never()).enqueueChurchAdminUpdated(false, 5L, null);
    }

    @Test
    void shouldSetChurchAdmin_whenNewAdminHasNullUserId() {
        newAdmin.setUserId(null);
        when(memberRepository.findById(1L)).thenReturn(Optional.of(newAdmin));
        when(churchRepository.findByIdForUpdate(5L)).thenReturn(Optional.of(church));
        when(memberRepository.findByChurchIdAndIsAdminTrue(5L)).thenReturn(Optional.of(existingAdmin));
        when(churchAdminEventOutbox.enqueueChurchAdminUpdated(false, 5L, 200L)).thenReturn(21L);

        Boolean result = churchAdminService.setChurchAdmin(1L);

        assertTrue(result);
        assertFalse(existingAdmin.isAdmin());
        verify(memberRepository).save(existingAdmin);
        verify(memberRepository).save(newAdmin);
        verify(churchAdminEventOutbox).enqueueChurchAdminUpdated(false, 5L, 200L);
    }

    @Test
    void shouldSetChurchAdmin_whenNoExistingAdmin_andNewAdminHasNullUserId_publishesNothing() {
        newAdmin.setUserId(null);
        when(memberRepository.findById(1L)).thenReturn(Optional.of(newAdmin));
        when(churchRepository.findByIdForUpdate(5L)).thenReturn(Optional.of(church));
        when(memberRepository.findByChurchIdAndIsAdminTrue(5L)).thenReturn(Optional.empty());

        Boolean result = churchAdminService.setChurchAdmin(1L);

        assertTrue(result);
        assertTrue(newAdmin.isAdmin());
        verify(memberRepository).save(newAdmin);
        verifyNoInteractions(churchAdminEventOutbox);
    }

    @Test
    void shouldThrowResourceNotFoundException_whenMemberNotFound() {
        when(memberRepository.findById(99L)).thenReturn(Optional.empty());

        ResourceNotFoundException exception = assertThrows(ResourceNotFoundException.class,
                () -> churchAdminService.setChurchAdmin(99L));

        assertEquals("Member not found with id: 99", exception.getMessage());
    }

    @Test
    void shouldReturnTrue_whenChurchHasAdmin() {
        when(churchRepository.findById(5L)).thenReturn(Optional.of(church));
        when(memberRepository.findByChurchIdAndIsAdminTrue(5L)).thenReturn(Optional.of(newAdmin));

        Boolean result = churchAdminService.churchHasAdmin(5L);

        assertTrue(result);
    }

    @Test
    void shouldReturnFalse_whenChurchHasNoAdmin() {
        when(churchRepository.findById(5L)).thenReturn(Optional.of(church));
        when(memberRepository.findByChurchIdAndIsAdminTrue(5L)).thenReturn(Optional.empty());

        Boolean result = churchAdminService.churchHasAdmin(5L);

        assertFalse(result);
    }

    @Test
    void shouldThrowResourceNotFoundException_whenChurchNotFound() {
        when(churchRepository.findById(99L)).thenReturn(Optional.empty());

        ResourceNotFoundException exception = assertThrows(ResourceNotFoundException.class,
                () -> churchAdminService.churchHasAdmin(99L));

        assertEquals("Church not found with id: 99", exception.getMessage());
    }
}
