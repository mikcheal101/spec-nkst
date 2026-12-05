package com.mikkytrionze.churchmanagement.deacon.application.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.mikkytrionze.deacon.application.dto.DeaconCreatedEvent;
import com.mikkytrionze.churchmanagement.church.domain.model.Church;
import com.mikkytrionze.churchmanagement.church.domain.repository.ChurchRepository;
import com.mikkytrionze.churchmanagement.deacon.api.request.MakeDeaconRequest;
import com.mikkytrionze.churchmanagement.deacon.domain.gateway.DeaconEventPublisher;
import com.mikkytrionze.churchmanagement.deacon.domain.model.Deacon;
import com.mikkytrionze.churchmanagement.deacon.domain.repository.DeaconRepository;
import com.mikkytrionze.churchmanagement.member.api.request.UpdateMemberRequest;
import com.mikkytrionze.churchmanagement.member.api.response.MemberResponse;
import com.mikkytrionze.churchmanagement.member.api.response.RoleHolderPage;
import com.mikkytrionze.churchmanagement.member.domain.enums.Gender;
import com.mikkytrionze.churchmanagement.member.domain.model.BaptismRecord;
import com.mikkytrionze.churchmanagement.member.domain.model.Member;
import com.mikkytrionze.churchmanagement.member.domain.repository.MemberRepository;
import com.mikkytrionze.churchmanagement.member.domain.service.BaptismRecordService;
import com.mikkytrionze.churchmanagement.shared.exception.DuplicateResourceException;
import com.mikkytrionze.churchmanagement.shared.exception.ResourceNotFoundException;
import com.mikkytrionze.churchmanagement.shared.audit.RoleAssignmentProvenanceService;
import com.mikkytrionze.churchmanagement.shared.audit.SecurityDenialAuditService;
import com.mikkytrionze.churchmanagement.shared.security.SecurityUtils;
import com.mikkytrionze.churchmanagement.shared.security.SelfTargetGuard;
import java.time.LocalDate;
import java.util.List;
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
class DeaconServiceImplTest {

    @Mock
    private DeaconRepository deaconRepository;

    @Mock
    private MemberRepository memberRepository;

    @Mock
    private SecurityUtils securityUtils;

    @Mock
    private ChurchRepository churchRepository;

    @Mock
    private BaptismRecordService baptismRecordService;

    @Mock
    private DeaconEventPublisher deaconEventPublisher;

    @Mock
    private SelfTargetGuard selfTargetGuard;

    @Mock
    private SecurityDenialAuditService denialAuditService;

    @Mock
    private RoleAssignmentProvenanceService provenanceService;

    @Mock
    private com.mikkytrionze.churchmanagement.search.application.service.SearchOutboxService searchOutboxService;

    @InjectMocks
    private DeaconServiceImpl deaconService;

    @org.junit.jupiter.api.BeforeEach
    void scopedDefaults() {
        org.mockito.Mockito.lenient().when(securityUtils.isSuperAdmin()).thenReturn(false);
        org.mockito.Mockito.lenient().when(securityUtils.getScopedChurchIds()).thenReturn(Set.of(1L));
        org.mockito.Mockito.lenient().when(securityUtils.hasChurchScope(org.mockito.ArgumentMatchers.anyLong(),
                org.mockito.ArgumentMatchers.eq(true))).thenReturn(true);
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
    void shouldFetchDeacons() {
        Church church = church(1L);
        Member member = member(1L, 100L);
        Pageable pageable = PageRequest.of(0, 20);
        Page<Member> deacons = new PageImpl<>(List.of(member));

        when(deaconRepository.findAllByChurchIdIn(Set.of(1L), pageable)).thenReturn(deacons);

        RoleHolderPage result = deaconService.fetchDeacons(pageable);

        assertNotNull(result);
        assertEquals(1, result.getTotalElements());
        assertEquals(1L, result.getContent().getFirst().getId());
        verify(deaconRepository).findAllByChurchIdIn(Set.of(1L), pageable);
    }

    @Test
    void shouldSearchProspectiveDeacons() {
        Church church = church(1L);
        Member member = member(1L, 100L);
        Pageable pageable = PageRequest.of(0, 20);
        Page<Member> prospectiveMembers = new PageImpl<>(List.of(member));

        when(deaconRepository.searchEligibleMembersInScope(Set.of(1L), "John", pageable)).thenReturn(prospectiveMembers);

        Page<MemberResponse> result = deaconService.searchProspectiveDeacons("John", pageable);

        assertNotNull(result);
        assertEquals(1, result.getTotalElements());
        assertEquals("John", result.getContent().getFirst().getFirstName());
        verify(deaconRepository).searchEligibleMembersInScope(Set.of(1L), "John", pageable);
    }

    @Test
    void shouldGetDeacon() {
        Church church = church(1L);
        Member member = member(1L, 100L);

        when(deaconRepository.findByChurchIdIn(Set.of(1L), 1L)).thenReturn(Optional.of(member));

        MemberResponse result = deaconService.getDeacon(1L);

        assertNotNull(result);
        assertEquals(1L, result.getId());
    }

    @Test
    void shouldThrowResourceNotFoundExceptionWhenDeaconNotFound() {
        Church church = church(1L);

        when(deaconRepository.findByChurchIdIn(Set.of(1L), 99L)).thenReturn(Optional.empty());

        ResourceNotFoundException ex = assertThrows(ResourceNotFoundException.class,
                () -> deaconService.getDeacon(99L));

        assertEquals("Deacon not found!", ex.getMessage());
    }

    @Test
    void shouldCreateDeacon() {
        Church church = church(1L);
        MakeDeaconRequest request = MakeDeaconRequest.builder().memberId(1L).build();
        Member member = member(1L, 100L);
        member.setChurch(church);
        Deacon savedDeacon = Deacon.builder().id(10L).member(member).church(church).build();

        when(memberRepository.findById(1L)).thenReturn(Optional.of(member));
        when(deaconRepository.findByMemberId(1L)).thenReturn(Optional.empty());
        when(deaconRepository.save(any(Deacon.class))).thenReturn(savedDeacon);

        Boolean result = deaconService.createDeacon(request);

        assertTrue(result);
        verify(deaconEventPublisher).publishDeaconCreated(argThat(event ->
                event.getDeaconId().equals(10L)
                        && event.getMemberId().equals(1L)
                        && event.getUserId().equals(100L)
                        && Boolean.TRUE.equals(event.getActivate())));
    }

    @Test
    void shouldPublishDeaconCreatedOnlyAfterCommit() {
        Church church = church(1L);
        MakeDeaconRequest request = MakeDeaconRequest.builder().memberId(1L).build();
        Member member = member(1L, 100L);
        member.setChurch(church);
        Deacon savedDeacon = Deacon.builder().id(10L).member(member).church(church).build();
        when(memberRepository.findById(1L)).thenReturn(Optional.of(member));
        when(deaconRepository.findByMemberId(1L)).thenReturn(Optional.empty());
        when(deaconRepository.save(any(Deacon.class))).thenReturn(savedDeacon);

        org.springframework.transaction.support.TransactionSynchronizationManager.initSynchronization();
        try {
            deaconService.createDeacon(request);

            verify(deaconEventPublisher, never()).publishDeaconCreated(any());
            org.springframework.transaction.support.TransactionSynchronizationManager.getSynchronizations()
                    .forEach(org.springframework.transaction.support.TransactionSynchronization::afterCommit);

            verify(deaconEventPublisher).publishDeaconCreated(any());
        } finally {
            org.springframework.transaction.support.TransactionSynchronizationManager.clearSynchronization();
        }
    }

    @Test
    void shouldThrowResourceNotFoundExceptionWhenMemberNotFoundForCreateDeacon() {
        MakeDeaconRequest request = MakeDeaconRequest.builder().memberId(1L).build();

        when(memberRepository.findById(1L)).thenReturn(Optional.empty());

        ResourceNotFoundException ex = assertThrows(ResourceNotFoundException.class,
                () -> deaconService.createDeacon(request));

        assertEquals("Deacon not found with id: 1", ex.getMessage());
    }

    @Test
    void shouldThrowDuplicateResourceExceptionWhenMemberAlreadyDeacon() {
        Church church = church(1L);
        MakeDeaconRequest request = MakeDeaconRequest.builder().memberId(1L).build();
        Member member = member(1L, 100L);
        member.setChurch(church);

        when(memberRepository.findById(1L)).thenReturn(Optional.of(member));
        when(deaconRepository.findByMemberId(1L)).thenReturn(Optional.of(Deacon.builder().id(1L).member(member).church(church).build()));

        assertThrows(DuplicateResourceException.class, () -> deaconService.createDeacon(request));
    }

    @Test
    void shouldUpdateDeaconWithChurchAndBaptised() {
        Long id = 1L;
        Church church = church(1L);
        Church newChurch = church(2L);
        BaptismRecord baptismRecord = BaptismRecord.builder()
                .id(7L)
                .serialNumber(1)
                .dateOfBaptism(LocalDate.of(2020, 1, 1))
                .worshipCenter("Old WC")
                .bibleVerse("Old Verse")
                .baptizedBy("Pastor 1")
                .build();
        Member member = member(id, 100L);
        member.setChurch(church);
        member.setBaptismRecord(baptismRecord);
        Deacon deacon = Deacon.builder().id(id).member(member).church(church).build();

        UpdateMemberRequest request = UpdateMemberRequest.builder()
                .lastName("Doe")
                .firstName("John")
                .middleName("M")
                .gender("MALE")
                .churchId(2L)
                .address("2 New St")
                .isBaptised(true)
                .serialNumber(2)
                .worshipCenter("New WC")
                .bibleVerse("New Verse")
                .baptisedBy("Pastor 2")
                .remark("ok")
                .dateOfBaptism(LocalDate.of(2021, 5, 5))
                .build();

        when(deaconRepository.findByMemberId(id)).thenReturn(Optional.of(deacon));
        when(churchRepository.findById(2L)).thenReturn(Optional.of(newChurch));
        when(baptismRecordService.update(eq(7L), any(BaptismRecord.class)))
                .thenAnswer(invocation -> invocation.getArgument(1));
        when(memberRepository.save(any(Member.class))).thenAnswer(invocation -> invocation.getArgument(0));
        org.springframework.test.util.ReflectionTestUtils.setField(
                deaconService, "searchOutboxService", searchOutboxService);

        MemberResponse result = deaconService.updateDeacon(id, request);

        assertNotNull(result);
        assertEquals(id, result.getId());
        assertEquals("New WC", result.getBaptismRecord().getWorshipCenter());
        assertEquals("New Verse", result.getBaptismRecord().getBibleVerse());
        assertEquals(2L, result.getChurch().getId());
        verify(churchRepository).findById(2L);
        verify(baptismRecordService).update(eq(7L), any(BaptismRecord.class));
        verify(memberRepository).save(member);
        verify(searchOutboxService).enqueueUpsert(
                eq(com.mikkytrionze.churchmanagement.search.domain.model.SearchEntityType.MEMBER),
                eq(id), any(Long.class), isNull());
    }

    @Test
    void shouldUpdateDeaconWithoutChurchIdAndNotBaptised() {
        Long id = 1L;
        Church church = church(1L);
        Member member = member(id, 100L);
        member.setChurch(church);
        Deacon deacon = Deacon.builder().id(id).member(member).church(church).build();

        UpdateMemberRequest request = UpdateMemberRequest.builder()
                .lastName("Doe")
                .firstName("Jane")
                .gender("FEMALE")
                .isBaptised(false)
                .build();

        when(deaconRepository.findByMemberId(id)).thenReturn(Optional.of(deacon));
        when(memberRepository.save(any(Member.class))).thenAnswer(invocation -> invocation.getArgument(0));

        MemberResponse result = deaconService.updateDeacon(id, request);

        assertNotNull(result);
        assertEquals("FEMALE", result.getGender());
        verify(churchRepository, never()).findById(any());
        verify(baptismRecordService, never()).update(any(), any());
    }

    @Test
    void shouldUpdateDeaconWithChurchIdNotBaptised() {
        Long id = 1L;
        Church church = church(1L);
        Church newChurch = church(2L);
        Member member = member(id, 100L);
        member.setChurch(church);
        Deacon deacon = Deacon.builder().id(id).member(member).church(church).build();

        UpdateMemberRequest request = UpdateMemberRequest.builder()
                .lastName("Doe")
                .firstName("John")
                .gender("MALE")
                .churchId(2L)
                .isBaptised(false)
                .build();

        when(deaconRepository.findByMemberId(id)).thenReturn(Optional.of(deacon));
        when(churchRepository.findById(2L)).thenReturn(Optional.of(newChurch));
        when(memberRepository.save(any(Member.class))).thenAnswer(invocation -> invocation.getArgument(0));

        MemberResponse result = deaconService.updateDeacon(id, request);

        assertNotNull(result);
        assertEquals(2L, result.getChurch().getId());
        assertEquals(2L, deacon.getChurch().getId());
        verify(churchRepository).findById(2L);
        verify(deaconRepository).save(deacon);
        verify(baptismRecordService, never()).update(any(), any());
    }

    @Test
    void updateDeaconDeniesWhenTheMemberMovedOutOfScopeEvenIfTheDeaconChurchIsStale() {
        Long id = 1L;
        Church staleChurch = church(1L);
        Church movedChurch = church(9L);
        Member member = member(id, 100L);
        member.setChurch(movedChurch);
        Deacon deacon = Deacon.builder().id(id).member(member).church(staleChurch).build();

        UpdateMemberRequest request = UpdateMemberRequest.builder()
                .lastName("Doe").firstName("John").gender("MALE").isBaptised(false).build();

        when(deaconRepository.findByMemberId(id)).thenReturn(Optional.of(deacon));
        when(securityUtils.hasChurchScope(9L, true)).thenReturn(false);

        assertThrows(ResourceNotFoundException.class, () -> deaconService.updateDeacon(id, request));

        verify(memberRepository, never()).save(any(Member.class));
        verify(deaconRepository, never()).save(any(Deacon.class));
        verify(denialAuditService).recordDenied("DEACON_UPDATE", "MEMBER", "1", "MEMBER_OUTSIDE_SCOPE");
    }

    @Test
    void shouldThrowResourceNotFoundExceptionWhenDeaconNotFoundForUpdate() {
        Long id = 1L;
        Church church = church(1L);
        UpdateMemberRequest request = UpdateMemberRequest.builder()
                .lastName("Doe")
                .firstName("John")
                .gender("MALE")
                .build();

        when(deaconRepository.findByMemberId(id)).thenReturn(Optional.empty());

        ResourceNotFoundException ex = assertThrows(ResourceNotFoundException.class,
                () -> deaconService.updateDeacon(id, request));

        assertEquals("Deacon not found with id: 1", ex.getMessage());
    }

    @Test
    void shouldThrowResourceNotFoundExceptionWhenChurchNotFoundForUpdate() {
        Long id = 1L;
        Church church = church(1L);
        Member member = member(id, 100L);
        member.setChurch(church);
        Deacon deacon = Deacon.builder().id(id).member(member).church(church).build();

        UpdateMemberRequest request = UpdateMemberRequest.builder()
                .lastName("Doe")
                .firstName("John")
                .gender("MALE")
                .churchId(9L)
                .isBaptised(false)
                .build();

        when(deaconRepository.findByMemberId(id)).thenReturn(Optional.of(deacon));
        when(churchRepository.findById(9L)).thenReturn(Optional.empty());

        ResourceNotFoundException ex = assertThrows(ResourceNotFoundException.class,
                () -> deaconService.updateDeacon(id, request));

        assertEquals("Church not found with id: 9", ex.getMessage());
    }

    @Test
    void shouldCreateBaptismRecordWhenBaptisedDeaconHasNoExistingRecord() {
        Long id = 1L;
        Church church = church(1L);
        Member member = member(id, 100L);
        member.setChurch(church);
        Deacon deacon = Deacon.builder().id(id).member(member).church(church).build();
        BaptismRecord savedRecord = BaptismRecord.builder()
                .id(11L)
                .serialNumber(4)
                .dateOfBaptism(LocalDate.of(2024, 1, 1))
                .worshipCenter("Main")
                .bibleVerse("John 3:16")
                .baptizedBy("Pastor")
                .build();

        UpdateMemberRequest request = UpdateMemberRequest.builder()
                .lastName("Doe")
                .firstName("John")
                .gender("MALE")
                .isBaptised(true)
                .serialNumber(4)
                .dateOfBaptism(LocalDate.of(2024, 1, 1))
                .worshipCenter("Main")
                .bibleVerse("John 3:16")
                .baptisedBy("Pastor")
                .address("Addr")
                .build();

        when(deaconRepository.findByMemberId(id)).thenReturn(Optional.of(deacon));
        when(baptismRecordService.save(any(BaptismRecord.class))).thenReturn(savedRecord);
        when(memberRepository.save(any(Member.class))).thenAnswer(invocation -> invocation.getArgument(0));

        MemberResponse result = deaconService.updateDeacon(id, request);

        assertTrue(result.isBaptised());
        assertNotNull(result.getBaptismRecord());
        verify(baptismRecordService).save(any(BaptismRecord.class));
        verify(baptismRecordService, never()).update(any(), any());
    }
}
