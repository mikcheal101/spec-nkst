package com.mikkytrionze.churchmanagement.deacon.application.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.mikkytrionze.churchmanagement.church.domain.model.Church;
import com.mikkytrionze.churchmanagement.church.domain.repository.ChurchRepository;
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
import com.mikkytrionze.churchmanagement.shared.audit.RoleAssignmentProvenanceService;
import com.mikkytrionze.churchmanagement.shared.audit.SecurityDenialAuditService;
import com.mikkytrionze.churchmanagement.shared.exception.ResourceNotFoundException;
import com.mikkytrionze.churchmanagement.shared.security.SecurityUtils;
import com.mikkytrionze.churchmanagement.shared.security.SelfTargetGuard;
import java.time.LocalDate;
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

/**
 * Round-4 coverage push for {@link DeaconServiceImpl}: super-admin fetch/read/search
 * paths, fail-closed empty-scope reads, churchless-member denial, and the
 * existing-but-idless baptism-record save branch.
 */
@ExtendWith(MockitoExtension.class)
class CovPushRolesRound4DeaconScopeTest {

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

    @InjectMocks
    private DeaconServiceImpl deaconService;

    @org.junit.jupiter.api.BeforeEach
    void scopedDefaults() {
        org.mockito.Mockito.lenient().when(securityUtils.isSuperAdmin()).thenReturn(false);
        org.mockito.Mockito.lenient().when(securityUtils.getScopedChurchIds()).thenReturn(Set.of(1L));
        org.mockito.Mockito.lenient().when(securityUtils.hasChurchScope(
                org.mockito.ArgumentMatchers.anyLong(),
                org.mockito.ArgumentMatchers.eq(true))).thenReturn(true);
        org.mockito.Mockito.lenient().when(provenanceService.provenanceFor(any())).thenReturn(Map.of());
    }

    private Church church(Long id) {
        return Church.builder().id(id).name("Test Church").address("1 Main St").build();
    }

    private Member member(Long id, Long userId) {
        return Member.builder().id(id).tel("1234567890").firstName("John").middleName("M")
                .lastName("Doe").gender(Gender.MALE).emailAddress("john@test.com")
                .isBaptised(true).isAdmin(false).userId(userId).address("1 Main St").build();
    }

    private Deacon deacon(Member member, Church church) {
        return Deacon.builder().id(9L).member(member).church(church).build();
    }

    @Test
    void superAdminFetchesAllDeaconsAcrossChurches() {
        Pageable pageable = PageRequest.of(0, 20);
        Member member = member(1L, 100L);
        when(securityUtils.isSuperAdmin()).thenReturn(true);
        when(deaconRepository.findAll(pageable))
                .thenReturn(new PageImpl<>(List.of(deacon(member, church(1L)))));

        RoleHolderPage result = deaconService.fetchDeacons(pageable);

        assertNotNull(result);
        assertEquals(1, result.getTotalElements());
        assertEquals(1L, result.getContent().getFirst().getId());
        verify(deaconRepository).findAll(pageable);
        verify(deaconRepository, never()).findAllByChurchIdIn(any(), any());
    }

    @Test
    void superAdminSearchesGlobalWithNullQuery() {
        Pageable pageable = PageRequest.of(0, 20);
        Page<Member> matches = new PageImpl<>(List.of(member(1L, 100L)));
        when(securityUtils.isSuperAdmin()).thenReturn(true);
        when(deaconRepository.searchEligibleMembersGlobal("", pageable)).thenReturn(matches);

        Page<MemberResponse> result = deaconService.searchProspectiveDeacons(null, pageable);

        assertNotNull(result);
        assertEquals(1, result.getTotalElements());
        verify(deaconRepository).searchEligibleMembersGlobal("", pageable);
    }

    @Test
    void superAdminSearchTrimsPaddedQuery() {
        Pageable pageable = PageRequest.of(0, 20);
        Page<Member> matches = new PageImpl<>(List.of(member(1L, 100L)));
        when(securityUtils.isSuperAdmin()).thenReturn(true);
        when(deaconRepository.searchEligibleMembersGlobal("John", pageable)).thenReturn(matches);

        Page<MemberResponse> result = deaconService.searchProspectiveDeacons("  John  ", pageable);

        assertNotNull(result);
        assertEquals("John", result.getContent().getFirst().getFirstName());
        verify(deaconRepository).searchEligibleMembersGlobal("John", pageable);
    }

    @Test
    void emptyScopeSearchReturnsEmptyPage() {
        Pageable pageable = PageRequest.of(0, 20);
        when(securityUtils.getScopedChurchIds()).thenReturn(Set.of());

        Page<MemberResponse> result = deaconService.searchProspectiveDeacons("John", pageable);

        assertNotNull(result);
        assertEquals(0, result.getTotalElements());
        verify(deaconRepository, never()).searchEligibleMembersInScope(any(), any(), any());
    }

    @Test
    void superAdminReadsDeaconByMemberId() {
        Member member = member(1L, 100L);
        when(securityUtils.isSuperAdmin()).thenReturn(true);
        when(deaconRepository.findByMemberId(1L))
                .thenReturn(Optional.of(deacon(member, church(1L))));

        MemberResponse result = deaconService.getDeacon(1L);

        assertNotNull(result);
        assertEquals(1L, result.getId());
        assertEquals("John", result.getFirstName());
    }

    @Test
    void superAdminMissesUnknownDeacon() {
        when(securityUtils.isSuperAdmin()).thenReturn(true);
        when(deaconRepository.findByMemberId(99L)).thenReturn(Optional.empty());

        ResourceNotFoundException ex = assertThrows(ResourceNotFoundException.class,
                () -> deaconService.getDeacon(99L));

        assertEquals("Deacon not found!", ex.getMessage());
    }

    @Test
    void emptyScopeReadsDeaconAsNotFound() {
        when(securityUtils.getScopedChurchIds()).thenReturn(Set.of());

        ResourceNotFoundException ex = assertThrows(ResourceNotFoundException.class,
                () -> deaconService.getDeacon(1L));

        assertEquals("Deacon not found!", ex.getMessage());
        verify(deaconRepository, never()).findByChurchIdIn(any(), any());
    }

    @Test
    void updateDeniesChurchlessMemberWithAudit() {
        Member member = member(1L, 100L);
        Deacon deacon = deacon(member, church(1L));
        UpdateMemberRequest request = UpdateMemberRequest.builder()
                .lastName("Doe").firstName("John").gender("MALE").isBaptised(false).build();
        when(deaconRepository.findByMemberId(1L)).thenReturn(Optional.of(deacon));

        ResourceNotFoundException ex = assertThrows(ResourceNotFoundException.class,
                () -> deaconService.updateDeacon(1L, request));

        assertEquals("Deacon not found with id: 1", ex.getMessage());
        verify(denialAuditService).recordDenied("DEACON_UPDATE", "MEMBER", "1", "MEMBER_OUTSIDE_SCOPE");
        verify(memberRepository, never()).save(any(Member.class));
    }

    @Test
    void updateSavesBaptismWhenExistingRecordHasNoId() {
        Member member = member(1L, 100L);
        member.setChurch(church(1L));
        member.setBaptismRecord(BaptismRecord.builder().serialNumber(9).worshipCenter("Old").build());
        Deacon deacon = deacon(member, church(1L));
        BaptismRecord saved = BaptismRecord.builder().id(11L).serialNumber(4)
                .dateOfBaptism(LocalDate.of(2024, 1, 1)).worshipCenter("Main")
                .bibleVerse("John 3:16").baptizedBy("Pastor").build();
        UpdateMemberRequest request = UpdateMemberRequest.builder()
                .lastName("Doe").firstName("John").gender("MALE").isBaptised(true)
                .serialNumber(4).dateOfBaptism(LocalDate.of(2024, 1, 1)).worshipCenter("Main")
                .bibleVerse("John 3:16").baptisedBy("Pastor").address("Addr").build();
        when(deaconRepository.findByMemberId(1L)).thenReturn(Optional.of(deacon));
        when(baptismRecordService.save(any(BaptismRecord.class))).thenReturn(saved);
        when(memberRepository.save(any(Member.class))).thenAnswer(i -> i.getArgument(0));

        MemberResponse result = deaconService.updateDeacon(1L, request);

        assertTrue(result.isBaptised());
        assertNotNull(result.getBaptismRecord());
        verify(baptismRecordService).save(any(BaptismRecord.class));
        verify(baptismRecordService, never()).update(any(), any());
    }
}
