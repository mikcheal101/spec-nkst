package com.mikkytrionze.churchmanagement.member.application.service;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.mikkytrionze.churchmanagement.church.domain.repository.ChurchRepository;
import com.mikkytrionze.churchmanagement.member.domain.model.Member;
import com.mikkytrionze.churchmanagement.member.domain.repository.MemberRepository;
import com.mikkytrionze.churchmanagement.member.domain.service.BaptismRecordService;
import com.mikkytrionze.churchmanagement.shared.audit.SecurityDenialAuditService;
import com.mikkytrionze.churchmanagement.shared.security.SecurityUtils;
import com.mikkytrionze.churchmanagement.shared.security.SelfTargetGuard;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;

@ExtendWith(MockitoExtension.class)
class MemberServiceImplSelfExclusionTest {

    @Mock
    private MemberRepository memberRepository;
    @Mock
    private com.mikkytrionze.churchmanagement.deacon.domain.repository.DeaconRepository deaconRepository;
    @Mock
    private com.mikkytrionze.churchmanagement.elder.domain.repository.ElderRepository elderRepository;
    @Mock
    private BaptismRecordService baptismRecordService;
    @Mock
    private ChurchRepository churchRepository;
    @Mock
    private SecurityUtils securityUtils;
    @Mock
    private SelfTargetGuard selfTargetGuard;
    @Mock
    private SecurityDenialAuditService denialAuditService;
    @Mock
    private com.mikkytrionze.churchmanagement.member.infrastructure.directory.IdentityDirectoryClient identityDirectoryClient;
    @Mock
    private com.mikkytrionze.churchmanagement.church.domain.repository.UserChurchScopeRepository userChurchScopeRepository;
    @Mock
    private com.mikkytrionze.churchmanagement.churchAdmin.domain.repository.SubChurchAdminAssignmentRepository assignmentRepository;

    @Mock
    private org.springframework.jdbc.core.JdbcTemplate jdbcTemplate;

    @InjectMocks
    private MemberServiceImpl service;

    private final Pageable pageable = PageRequest.of(0, 20);
    private final Set<Long> scope = Set.of(1L);

    @BeforeEach
    void defaults() {
        org.mockito.Mockito.lenient().when(securityUtils.isSuperAdmin()).thenReturn(false);
        org.mockito.Mockito.lenient().when(securityUtils.getScopedChurchIds()).thenReturn(scope);
    }

    @Test
    void managementViewerSelfRowIsExcludedFromScopedListSearchAndChurchList() {
        when(securityUtils.isManagementViewer()).thenReturn(true);
        when(securityUtils.getCurrentMemberOrNull()).thenReturn(Member.builder().id(55L).build());
        when(memberRepository.findAllByChurchIdInExcluding(scope, 55L, pageable))
                .thenReturn(new PageImpl<>(List.of()));
        when(memberRepository.searchByChurchIdInExcluding(scope, "grace", 55L, pageable))
                .thenReturn(new PageImpl<>(List.of()));
        when(memberRepository.findAllByChurchIdExcluding(1L, 55L, pageable))
                .thenReturn(new PageImpl<>(List.of()));

        service.getAllMembers(pageable);
        service.searchMembers("grace", pageable);
        service.getAllChurchMembers(1L, pageable);

        verify(memberRepository).findAllByChurchIdInExcluding(scope, 55L, pageable);
        verify(memberRepository).searchByChurchIdInExcluding(scope, "grace", 55L, pageable);
        verify(memberRepository).findAllByChurchIdExcluding(1L, 55L, pageable);
    }

    @Test
    void managementViewerSelfRowIsExcludedFromTheBaptisedVariants() {
        when(securityUtils.isManagementViewer()).thenReturn(true);
        when(securityUtils.getCurrentMemberOrNull()).thenReturn(Member.builder().id(55L).build());
        when(memberRepository.findAllByChurchIdInAndIsBaptisedExcluding(scope, true, 55L, pageable))
                .thenReturn(new PageImpl<>(List.of()));
        when(memberRepository.searchByChurchIdInAndIsBaptisedExcluding(scope, "grace", true, 55L, pageable))
                .thenReturn(new PageImpl<>(List.of()));
        when(memberRepository.findAllByChurchIdAndIsBaptisedExcluding(1L, true, 55L, pageable))
                .thenReturn(new PageImpl<>(List.of()));

        service.getAllMembers(pageable, true);
        service.searchMembers("grace", pageable, true);
        service.getAllChurchMembers(1L, pageable, true);

        verify(memberRepository).findAllByChurchIdInAndIsBaptisedExcluding(scope, true, 55L, pageable);
        verify(memberRepository).searchByChurchIdInAndIsBaptisedExcluding(
                scope, "grace", true, 55L, pageable);
        verify(memberRepository).findAllByChurchIdAndIsBaptisedExcluding(1L, true, 55L, pageable);
    }

    @Test
    void readOnlyViewerKeepsTheAdministratorRow() {
        when(securityUtils.isManagementViewer()).thenReturn(false);
        when(memberRepository.findAllByChurchIdInExcluding(scope, null, pageable))
                .thenReturn(new PageImpl<>(List.of()));
        when(memberRepository.searchByChurchIdInExcluding(scope, "grace", null, pageable))
                .thenReturn(new PageImpl<>(List.of()));
        when(memberRepository.findAllByChurchIdExcluding(1L, null, pageable))
                .thenReturn(new PageImpl<>(List.of()));

        service.getAllMembers(pageable);
        service.searchMembers("grace", pageable);
        service.getAllChurchMembers(1L, pageable);

        verify(memberRepository).findAllByChurchIdInExcluding(scope, null, pageable);
        verify(securityUtils, never()).getCurrentMemberOrNull();
    }

    @Test
    void callerWithoutAMemberRowBehavesAsNoExclusion() {
        when(securityUtils.isManagementViewer()).thenReturn(true);
        when(securityUtils.getCurrentMemberOrNull()).thenReturn(null);
        when(memberRepository.findAllByChurchIdInExcluding(scope, null, pageable))
                .thenReturn(new PageImpl<>(List.of()));

        service.getAllMembers(pageable);

        verify(memberRepository).findAllByChurchIdInExcluding(scope, null, pageable);
    }

    @Test
    void superAdminNeverExcludesASelfRow() {
        when(securityUtils.isSuperAdmin()).thenReturn(true);
        when(memberRepository.findAll(pageable)).thenReturn(new PageImpl<>(List.of()));

        service.getAllMembers(pageable);

        verify(memberRepository).findAll(pageable);
        verify(memberRepository, never()).findAllByChurchIdInExcluding(any(), anyLong(), any());
        verify(securityUtils, never()).getCurrentMemberOrNull();
    }
}
