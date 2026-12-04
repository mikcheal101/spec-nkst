package com.mikkytrionze.churchmanagement.elder.application.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.mikkytrionze.elder.application.dto.ElderCreatedEvent;
import com.mikkytrionze.churchmanagement.church.domain.model.Church;
import com.mikkytrionze.churchmanagement.elder.api.request.MakeElderRequest;
import com.mikkytrionze.churchmanagement.elder.domain.gateway.ElderEventPublisher;
import com.mikkytrionze.churchmanagement.elder.domain.model.Elder;
import com.mikkytrionze.churchmanagement.elder.domain.repository.ElderRepository;
import com.mikkytrionze.churchmanagement.member.api.response.MemberResponse;
import com.mikkytrionze.churchmanagement.member.api.response.RoleHolderPage;
import com.mikkytrionze.churchmanagement.member.domain.enums.Gender;
import com.mikkytrionze.churchmanagement.member.domain.model.Member;
import com.mikkytrionze.churchmanagement.member.domain.repository.MemberRepository;
import com.mikkytrionze.churchmanagement.shared.exception.DuplicateResourceException;
import com.mikkytrionze.churchmanagement.shared.exception.ResourceNotFoundException;
import com.mikkytrionze.churchmanagement.shared.audit.RoleAssignmentProvenanceService;
import com.mikkytrionze.churchmanagement.shared.security.SecurityUtils;
import com.mikkytrionze.churchmanagement.shared.security.SelfTargetGuard;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;

@ExtendWith(MockitoExtension.class)
class ElderServiceImplTest {

    @Mock
    private MemberRepository memberRepository;

    @Mock
    private SecurityUtils securityUtils;

    @Mock
    private ElderRepository elderRepository;

    @Mock
    private ElderEventPublisher elderEventPublisher;

    @Mock
    private SelfTargetGuard selfTargetGuard;

    @Mock
    private RoleAssignmentProvenanceService provenanceService;

    @InjectMocks
    private ElderServiceImpl elderService;

    @org.junit.jupiter.api.BeforeEach
    void scopedDefaults() {
        org.mockito.Mockito.lenient().when(securityUtils.isSuperAdmin()).thenReturn(false);
        org.mockito.Mockito.lenient().when(securityUtils.getScopedChurchIds()).thenReturn(Set.of(1L));
        org.mockito.Mockito.lenient().when(provenanceService.provenanceFor(any())).thenReturn(Map.of());
    }

    private Church church(Long id) {
        return Church.builder()
                .id(id)
                .name("Test Church")
                .address("1 Main St")
                .build();
    }

    private Member member(Long id, Long userId) {
        return Member.builder()
                .id(id)
                .tel("1234567890")
                .firstName("John")
                .middleName("M")
                .lastName("Doe")
                .gender(Gender.MALE)
                .emailAddress("john@test.com")
                .isBaptised(true)
                .isAdmin(false)
                .userId(userId)
                .address("1 Main St")
                .build();
    }

    @Test
    void shouldGetElders() {
        Church church = church(1L);
        Member member = member(1L, 100L);
        Pageable pageable = PageRequest.of(0, 20);
        Page<Member> elders = new PageImpl<>(List.of(member));

        when(elderRepository.findAllByChurchIdIn(Set.of(1L), pageable)).thenReturn(elders);

        RoleHolderPage result = elderService.getElders(pageable);

        assertNotNull(result);
        assertEquals(1, result.getTotalElements());
        assertEquals(1L, result.getContent().getFirst().getId());
        verify(elderRepository).findAllByChurchIdIn(Set.of(1L), pageable);
    }

    @Test
    void shouldGetElder() {
        Church church = church(1L);
        Member member = member(1L, 100L);

        when(elderRepository.findByChurchIdIn(Set.of(1L), 1L)).thenReturn(Optional.of(member));

        MemberResponse result = elderService.getElder(1L);

        assertNotNull(result);
        assertEquals(1L, result.getId());
    }

    @Test
    void shouldThrowResourceNotFoundExceptionWhenElderNotFound() {
        Church church = church(1L);

        when(elderRepository.findByChurchIdIn(Set.of(1L), 99L)).thenReturn(Optional.empty());

        ResourceNotFoundException ex = assertThrows(ResourceNotFoundException.class,
                () -> elderService.getElder(99L));

        assertEquals("Elder not found!", ex.getMessage());
    }

    @Test
    void shouldMakeElder() {
        Church church = church(1L);
        MakeElderRequest request = MakeElderRequest.builder().memberId(1L).build();
        Member member = member(1L, 100L);
        member.setChurch(church);
        Elder savedElder = Elder.builder().id(10L).member(member).church(church).build();

        when(memberRepository.findById(1L)).thenReturn(Optional.of(member));
        when(elderRepository.findByMemberId(1L)).thenReturn(Optional.empty());
        when(elderRepository.save(any(Elder.class))).thenReturn(savedElder);

        Boolean result = elderService.makeElder(request);

        assertTrue(result);
        verify(elderEventPublisher).publishElderCreated(argThat(event ->
                event.getElderId().equals(10L)
                        && event.getMemberId().equals(1L)
                        && event.getUserId().equals(100L)
                        && Boolean.TRUE.equals(event.getActivate())));
    }

    @Test
    void shouldPublishElderCreatedOnlyAfterCommit() {
        Church church = church(1L);
        MakeElderRequest request = MakeElderRequest.builder().memberId(1L).build();
        Member member = member(1L, 100L);
        member.setChurch(church);
        Elder savedElder = Elder.builder().id(10L).member(member).church(church).build();
        when(memberRepository.findById(1L)).thenReturn(Optional.of(member));
        when(elderRepository.findByMemberId(1L)).thenReturn(Optional.empty());
        when(elderRepository.save(any(Elder.class))).thenReturn(savedElder);

        org.springframework.transaction.support.TransactionSynchronizationManager.initSynchronization();
        try {
            elderService.makeElder(request);

            verify(elderEventPublisher, never()).publishElderCreated(any());
            org.springframework.transaction.support.TransactionSynchronizationManager.getSynchronizations()
                    .forEach(org.springframework.transaction.support.TransactionSynchronization::afterCommit);

            verify(elderEventPublisher).publishElderCreated(any());
        } finally {
            org.springframework.transaction.support.TransactionSynchronizationManager.clearSynchronization();
        }
    }

    @Test
    void shouldThrowResourceNotFoundExceptionWhenMemberNotFoundForMakeElder() {
        MakeElderRequest request = MakeElderRequest.builder().memberId(1L).build();

        when(memberRepository.findById(1L)).thenReturn(Optional.empty());

        ResourceNotFoundException ex = assertThrows(ResourceNotFoundException.class,
                () -> elderService.makeElder(request));

        assertEquals("Elder not found with id: 1", ex.getMessage());
    }

    @Test
    void shouldThrowDuplicateResourceExceptionWhenMemberAlreadyElder() {
        Church church = church(1L);
        MakeElderRequest request = MakeElderRequest.builder().memberId(1L).build();
        Member member = member(1L, 100L);
        member.setChurch(church);

        when(memberRepository.findById(1L)).thenReturn(Optional.of(member));
        when(elderRepository.findByMemberId(1L)).thenReturn(Optional.of(Elder.builder().id(1L).member(member).church(church).build()));

        assertThrows(DuplicateResourceException.class, () -> elderService.makeElder(request));
    }

    @Test
    void shouldSearchEligibleMembersForElder() {
        Church church = church(1L);
        Member member = member(1L, 100L);
        Pageable pageable = PageRequest.of(0, 20);
        Page<Member> churchMembers = new PageImpl<>(List.of(member));

        when(elderRepository.searchEligibleMembersInScope(Set.of(1L), "John", pageable)).thenReturn(churchMembers);

        Page<MemberResponse> result = elderService.searchEligibleMembersForElder("John", pageable);

        assertNotNull(result);
        assertEquals(1, result.getTotalElements());
        assertEquals("John", result.getContent().getFirst().getFirstName());
        verify(elderRepository).searchEligibleMembersInScope(Set.of(1L), "John", pageable);
    }
}
