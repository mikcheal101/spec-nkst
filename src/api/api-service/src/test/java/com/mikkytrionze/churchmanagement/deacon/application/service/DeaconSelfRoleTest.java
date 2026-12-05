package com.mikkytrionze.churchmanagement.deacon.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.mikkytrionze.churchmanagement.church.domain.model.Church;
import com.mikkytrionze.churchmanagement.church.domain.repository.ChurchRepository;
import com.mikkytrionze.churchmanagement.deacon.api.request.MakeDeaconRequest;
import com.mikkytrionze.churchmanagement.deacon.domain.gateway.DeaconEventPublisher;
import com.mikkytrionze.churchmanagement.deacon.domain.model.Deacon;
import com.mikkytrionze.churchmanagement.deacon.domain.repository.DeaconRepository;
import com.mikkytrionze.churchmanagement.member.api.request.UpdateMemberRequest;
import com.mikkytrionze.churchmanagement.member.domain.model.Member;
import com.mikkytrionze.churchmanagement.member.domain.repository.MemberRepository;
import com.mikkytrionze.churchmanagement.shared.audit.RoleAssignmentProvenanceService;
import com.mikkytrionze.churchmanagement.shared.audit.SecurityDenialAuditService;
import com.mikkytrionze.churchmanagement.shared.exception.ResourceNotFoundException;
import com.mikkytrionze.churchmanagement.shared.exception.SelfRoleChangeNotAllowedException;
import com.mikkytrionze.churchmanagement.shared.security.SecurityUtils;
import com.mikkytrionze.churchmanagement.shared.security.SelfTargetGuard;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.access.AccessDeniedException;

@ExtendWith(MockitoExtension.class)
class DeaconSelfRoleTest {

    @Mock
    private DeaconRepository deaconRepository;
    @Mock
    private MemberRepository memberRepository;
    @Mock
    private SecurityUtils securityUtils;
    @Mock
    private ChurchRepository churchRepository;
    @Mock
    private com.mikkytrionze.churchmanagement.member.domain.service.BaptismRecordService baptismRecordService;
    @Mock
    private SelfTargetGuard selfTargetGuard;
    @Mock
    private SecurityDenialAuditService denialAuditService;
    @Mock
    private RoleAssignmentProvenanceService provenanceService;
    @Mock
    private DeaconEventPublisher deaconEventPublisher;

    @InjectMocks
    private DeaconServiceImpl service;

    private Church church;
    private Member target;

    @BeforeEach
    void setUp() {
        church = Church.builder().id(1L).name("A").build();
        target = Member.builder().id(7L).userId(100L).church(church).build();
    }

    @Test
    void selfDeaconCreationIsDeniedBeforeSaveOrEvent() {
        when(memberRepository.findById(7L)).thenReturn(Optional.of(target));
        org.mockito.Mockito.doThrow(new SelfRoleChangeNotAllowedException("DEACON"))
                .when(selfTargetGuard).assertNotSelfRoleChange(100L, 7L, "DEACON");

        assertThatThrownBy(() -> service.createDeacon(MakeDeaconRequest.builder().memberId(7L).build()))
                .isInstanceOf(SelfRoleChangeNotAllowedException.class);

        verify(deaconRepository, never()).save(any());
        verify(deaconEventPublisher, never()).publishDeaconCreated(any());
        verify(provenanceService, never()).recordAssigned(any(), any(), any());
    }

    @Test
    void accountlessMemberCanBePromotedByAnotherActor() {
        Member accountless = Member.builder().id(7L).church(church).build();
        when(memberRepository.findById(7L)).thenReturn(Optional.of(accountless));
        when(deaconRepository.findByMemberId(7L)).thenReturn(Optional.empty());
        when(deaconRepository.save(any(Deacon.class))).thenAnswer(invocation -> invocation.getArgument(0));

        assertThat(service.createDeacon(MakeDeaconRequest.builder().memberId(7L).build())).isTrue();

        verify(deaconRepository).save(any(Deacon.class));
        verify(provenanceService).recordAssigned(any(), any(), org.mockito.ArgumentMatchers.isNull());
    }

    @Test
    void outOfScopeDeaconCreationIsDeniedBeforeSaveOrEvent() {
        when(memberRepository.findById(7L)).thenReturn(Optional.of(target));
        org.mockito.Mockito.doThrow(new AccessDeniedException("Church scope denied"))
                .when(securityUtils).assertChurchScope(1L);

        assertThatThrownBy(() -> service.createDeacon(MakeDeaconRequest.builder().memberId(7L).build()))
                .isInstanceOf(AccessDeniedException.class);

        verify(deaconRepository, never()).save(any());
        verify(deaconEventPublisher, never()).publishDeaconCreated(any());
    }

    @Test
    void independentInScopeMemberCanStillBeMadeDeacon() {
        when(memberRepository.findById(7L)).thenReturn(Optional.of(target));
        when(deaconRepository.findByMemberId(7L)).thenReturn(Optional.empty());
        when(deaconRepository.save(any(Deacon.class))).thenAnswer(inv -> {
            Deacon d = inv.getArgument(0);
            d.setId(11L);
            return d;
        });

        assertThat(service.createDeacon(MakeDeaconRequest.builder().memberId(7L).build())).isTrue();

        verify(deaconRepository).save(any(Deacon.class));
        verify(deaconEventPublisher).publishDeaconCreated(any());
        verify(provenanceService).recordAssigned(any(), any(), eq(100L));
    }

    @Test
    void updateDeaconOutOfScopeTargetIs404AndMutatesNothing() {
        Deacon deacon = Deacon.builder().id(1L).member(target).church(church).build();
        when(deaconRepository.findByMemberId(7L)).thenReturn(Optional.of(deacon));
        when(securityUtils.hasChurchScope(1L, true)).thenReturn(false);
        UpdateMemberRequest request = UpdateMemberRequest.builder()
                .firstName("New").lastName("Name").gender("MALE").isBaptised(false).build();

        assertThatThrownBy(() -> service.updateDeacon(7L, request))
                .isInstanceOf(ResourceNotFoundException.class)
                .isNotInstanceOf(AccessDeniedException.class);
        verify(denialAuditService).recordDenied("DEACON_UPDATE", "MEMBER", "7", "MEMBER_OUTSIDE_SCOPE");
        verify(memberRepository, never()).save(any());
    }

    @Test
    void updateDeaconLoadsByMemberIdWhenTheRecordBelongsToASecondManagedChurch() {
        Church second = Church.builder().id(2L).name("A1").build();
        Member moved = Member.builder().id(7L).userId(100L).church(second).build();
        Deacon deacon = Deacon.builder().id(1L).member(moved).church(second).build();
        when(deaconRepository.findByMemberId(7L)).thenReturn(Optional.of(deacon));
        when(securityUtils.hasChurchScope(2L, true)).thenReturn(true);
        when(memberRepository.save(any(Member.class))).thenAnswer(inv -> inv.getArgument(0));
        UpdateMemberRequest request = UpdateMemberRequest.builder()
                .firstName("New").lastName("Name").gender("MALE").isBaptised(false).build();

        assertThat(service.updateDeacon(7L, request).getFirstName()).isEqualTo("New");

        verify(deaconRepository).findByMemberId(7L);
        verify(securityUtils, never()).getLoggedInUserChurch();
    }

    @Test
    void updateDeaconSelfTargetIs403BeforeTheScopeCheck() {
        Deacon deacon = Deacon.builder().id(1L).member(target).church(church).build();
        when(deaconRepository.findByMemberId(7L)).thenReturn(Optional.of(deacon));
        org.mockito.Mockito.doThrow(new com.mikkytrionze.churchmanagement.shared.exception.SelfTargetNotAllowedException(
                        "this operation"))
                .when(selfTargetGuard).assertNotSelfMember(7L);
        UpdateMemberRequest request = UpdateMemberRequest.builder()
                .firstName("New").lastName("Name").gender("MALE").isBaptised(false).build();

        assertThatThrownBy(() -> service.updateDeacon(7L, request))
                .isInstanceOf(com.mikkytrionze.churchmanagement.shared.exception.SelfTargetNotAllowedException.class);

        verify(securityUtils, never()).hasChurchScope(anyLong(), eq(true));
        verify(memberRepository, never()).save(any());
    }
}
