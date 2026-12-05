package com.mikkytrionze.churchmanagement.deacon.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

import com.mikkytrionze.churchmanagement.church.domain.model.Church;
import com.mikkytrionze.churchmanagement.church.domain.repository.ChurchRepository;
import com.mikkytrionze.churchmanagement.deacon.domain.repository.DeaconRepository;
import com.mikkytrionze.churchmanagement.member.domain.model.Member;
import com.mikkytrionze.churchmanagement.member.domain.repository.MemberRepository;
import com.mikkytrionze.churchmanagement.shared.audit.RoleAssignmentProvenanceService;
import com.mikkytrionze.churchmanagement.shared.audit.SecurityDenialAuditService;
import com.mikkytrionze.churchmanagement.shared.security.SecurityUtils;
import com.mikkytrionze.churchmanagement.shared.security.SelfTargetGuard;
import java.util.List;
import java.util.Map;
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
class DeaconListScopeTest {

    @Mock private DeaconRepository deaconRepository;
    @Mock private MemberRepository memberRepository;
    @Mock private SecurityUtils securityUtils;
    @Mock private ChurchRepository churchRepository;
    @Mock private com.mikkytrionze.churchmanagement.member.domain.service.BaptismRecordService baptismRecordService;
    @Mock private SelfTargetGuard selfTargetGuard;
    @Mock private SecurityDenialAuditService denialAuditService;
    @Mock private RoleAssignmentProvenanceService provenanceService;
    @Mock private com.mikkytrionze.churchmanagement.deacon.domain.gateway.DeaconEventPublisher deaconEventPublisher;

    @InjectMocks
    private DeaconServiceImpl service;

    private final Pageable pageable = PageRequest.of(0, 20);
    private final Set<Long> scope = Set.of(1L, 2L);

    @BeforeEach
    void defaults() {
        org.mockito.Mockito.lenient().when(provenanceService.provenanceFor(any())).thenReturn(Map.of());
    }

    @Test
    void emptyScopeReturnsAnEmptyRoleHolderPageWithoutAQuery() {
        when(securityUtils.isSuperAdmin()).thenReturn(false);
        when(securityUtils.getScopedChurchIds()).thenReturn(Set.of());

        assertThat(service.fetchDeacons(pageable).getTotalElements()).isZero();
    }

    @Test
    void everyScopedHolderRowCarriesTheProvenanceMarker() {
        Member holder = Member.builder().id(7L).userId(77L).firstName("Deacon")
                .church(Church.builder().id(1L).build()).build();
        when(securityUtils.isSuperAdmin()).thenReturn(false);
        when(securityUtils.getScopedChurchIds()).thenReturn(scope);
        when(deaconRepository.findAllByChurchIdIn(scope, pageable))
                .thenReturn(new PageImpl<>(List.of(holder), pageable, 1));
        when(provenanceService.provenanceFor(List.of(77L))).thenReturn(Map.of("77", "VERIFIED"));

        var page = service.fetchDeacons(pageable);

        assertThat(page.getContent()).hasSize(1);
        assertThat(page.getContent().getFirst().getRoleAuditProvenance()).isEqualTo("VERIFIED");
    }

    @Test
    void prospectiveSearchStaysAScopedMemberPageWithoutProvenance() {
        when(securityUtils.isSuperAdmin()).thenReturn(false);
        when(securityUtils.getScopedChurchIds()).thenReturn(scope);
        when(deaconRepository.searchEligibleMembersInScope(scope, "john", pageable))
                .thenReturn(new PageImpl<>(List.of(
                        Member.builder().id(9L).firstName("john").church(Church.builder().id(1L).build()).build()),
                        pageable, 1));

        var page = service.searchProspectiveDeacons("john", pageable);

        assertThat(page.getTotalElements()).isEqualTo(1);
        assertThat(page.getContent().getFirst()).isNotInstanceOf(
                com.mikkytrionze.churchmanagement.member.api.response.RoleHolderResponse.class);
    }
}
