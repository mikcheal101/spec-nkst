package com.mikkytrionze.churchmanagement.elder.application.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.mikkytrionze.churchmanagement.church.domain.model.Church;
import com.mikkytrionze.churchmanagement.elder.domain.gateway.ElderEventPublisher;
import com.mikkytrionze.churchmanagement.elder.domain.model.Elder;
import com.mikkytrionze.churchmanagement.elder.domain.repository.ElderRepository;
import com.mikkytrionze.churchmanagement.member.api.response.MemberResponse;
import com.mikkytrionze.churchmanagement.member.api.response.RoleHolderPage;
import com.mikkytrionze.churchmanagement.member.domain.enums.Gender;
import com.mikkytrionze.churchmanagement.member.domain.model.Member;
import com.mikkytrionze.churchmanagement.member.domain.repository.MemberRepository;
import com.mikkytrionze.churchmanagement.shared.audit.RoleAssignmentProvenanceService;
import com.mikkytrionze.churchmanagement.shared.exception.ResourceNotFoundException;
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

/**
 * Round-4 coverage push for {@link ElderServiceImpl}: super-admin list/read/search
 * paths, fail-closed empty-scope reads, and null/blank query handling.
 */
@ExtendWith(MockitoExtension.class)
class CovPushRolesRound4ElderScopeTest {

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
        return Church.builder().id(id).name("Test Church").address("1 Main St").build();
    }

    private Member member(Long id, Long userId) {
        return Member.builder().id(id).tel("1234567890").firstName("John").middleName("M")
                .lastName("Doe").gender(Gender.MALE).emailAddress("john@test.com")
                .isBaptised(true).isAdmin(false).userId(userId).address("1 Main St").build();
    }

    private Elder elder(Member member, Church church) {
        return Elder.builder().id(9L).member(member).church(church).build();
    }

    @Test
    void superAdminListsAllEldersAcrossChurches() {
        Pageable pageable = PageRequest.of(0, 20);
        Church church = church(1L);
        Member member = member(1L, 100L);
        when(securityUtils.isSuperAdmin()).thenReturn(true);
        when(elderRepository.findAll(pageable)).thenReturn(new PageImpl<>(List.of(elder(member, church))));

        RoleHolderPage result = elderService.getElders(pageable);

        assertNotNull(result);
        assertEquals(1, result.getTotalElements());
        assertEquals(1L, result.getContent().getFirst().getId());
        verify(elderRepository).findAll(pageable);
        verify(elderRepository, never()).findAllByChurchIdIn(any(), any());
    }

    @Test
    void superAdminReadsElderByMemberId() {
        Church church = church(1L);
        Member member = member(1L, 100L);
        when(securityUtils.isSuperAdmin()).thenReturn(true);
        when(elderRepository.findByMemberId(1L)).thenReturn(Optional.of(elder(member, church)));

        MemberResponse result = elderService.getElder(1L);

        assertNotNull(result);
        assertEquals(1L, result.getId());
        assertEquals("John", result.getFirstName());
    }

    @Test
    void superAdminMissesUnknownElder() {
        when(securityUtils.isSuperAdmin()).thenReturn(true);
        when(elderRepository.findByMemberId(99L)).thenReturn(Optional.empty());

        ResourceNotFoundException ex = assertThrows(ResourceNotFoundException.class,
                () -> elderService.getElder(99L));

        assertEquals("Elder not found!", ex.getMessage());
    }

    @Test
    void emptyScopeReadsElderAsNotFound() {
        when(securityUtils.getScopedChurchIds()).thenReturn(Set.of());

        ResourceNotFoundException ex = assertThrows(ResourceNotFoundException.class,
                () -> elderService.getElder(1L));

        assertEquals("Elder not found!", ex.getMessage());
        verify(elderRepository, never()).findByChurchIdIn(any(), any());
    }

    @Test
    void superAdminSearchesGlobalWithNullQuery() {
        Pageable pageable = PageRequest.of(0, 20);
        Member member = member(1L, 100L);
        Page<Member> matches = new PageImpl<>(List.of(member));
        when(securityUtils.isSuperAdmin()).thenReturn(true);
        when(elderRepository.searchEligibleMembersGlobal("", pageable)).thenReturn(matches);

        Page<MemberResponse> result = elderService.searchEligibleMembersForElder(null, pageable);

        assertNotNull(result);
        assertEquals(1, result.getTotalElements());
        verify(elderRepository).searchEligibleMembersGlobal("", pageable);
    }

    @Test
    void superAdminSearchTrimsPaddedQuery() {
        Pageable pageable = PageRequest.of(0, 20);
        Member member = member(1L, 100L);
        Page<Member> matches = new PageImpl<>(List.of(member));
        when(securityUtils.isSuperAdmin()).thenReturn(true);
        when(elderRepository.searchEligibleMembersGlobal("John", pageable)).thenReturn(matches);

        Page<MemberResponse> result = elderService.searchEligibleMembersForElder("  John  ", pageable);

        assertNotNull(result);
        assertEquals("John", result.getContent().getFirst().getFirstName());
        verify(elderRepository).searchEligibleMembersGlobal("John", pageable);
    }

    @Test
    void emptyScopeSearchReturnsEmptyPage() {
        Pageable pageable = PageRequest.of(0, 20);
        when(securityUtils.getScopedChurchIds()).thenReturn(Set.of());

        Page<MemberResponse> result = elderService.searchEligibleMembersForElder("John", pageable);

        assertNotNull(result);
        assertEquals(0, result.getTotalElements());
        verify(elderRepository, never()).searchEligibleMembersInScope(any(), any(), any());
    }
}
