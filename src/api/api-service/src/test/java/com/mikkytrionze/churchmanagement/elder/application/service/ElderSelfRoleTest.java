package com.mikkytrionze.churchmanagement.elder.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.mikkytrionze.churchmanagement.church.domain.model.Church;
import com.mikkytrionze.churchmanagement.elder.api.request.MakeElderRequest;
import com.mikkytrionze.churchmanagement.elder.domain.gateway.ElderEventPublisher;
import com.mikkytrionze.churchmanagement.elder.domain.model.Elder;
import com.mikkytrionze.churchmanagement.elder.domain.repository.ElderRepository;
import com.mikkytrionze.churchmanagement.member.domain.model.Member;
import com.mikkytrionze.churchmanagement.member.domain.repository.MemberRepository;
import com.mikkytrionze.churchmanagement.shared.audit.RoleAssignmentProvenanceService;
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
class ElderSelfRoleTest {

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
    private ElderServiceImpl service;

    private Church church;
    private Member target;

    @BeforeEach
    void setUp() {
        church = Church.builder().id(1L).name("A").build();
        target = Member.builder().id(7L).userId(100L).church(church).build();
    }

    @Test
    void selfElderCreationIsDeniedBeforeSaveOrEvent() {
        when(memberRepository.findById(7L)).thenReturn(Optional.of(target));
        org.mockito.Mockito.doThrow(new SelfRoleChangeNotAllowedException("ELDER"))
                .when(selfTargetGuard).assertNotSelfRoleChange(100L, "ELDER");

        assertThatThrownBy(() -> service.makeElder(MakeElderRequest.builder().memberId(7L).build()))
                .isInstanceOf(SelfRoleChangeNotAllowedException.class);

        verify(elderRepository, never()).save(any());
        verify(elderEventPublisher, never()).publishElderCreated(any());
        verify(provenanceService, never()).recordAssigned(any(), any(), any());
    }

    @Test
    void outOfScopeElderCreationIsDeniedBeforeSaveOrEvent() {
        when(memberRepository.findById(7L)).thenReturn(Optional.of(target));
        org.mockito.Mockito.doThrow(new AccessDeniedException("Church scope denied"))
                .when(securityUtils).assertChurchScope(1L);

        assertThatThrownBy(() -> service.makeElder(MakeElderRequest.builder().memberId(7L).build()))
                .isInstanceOf(AccessDeniedException.class);

        verify(elderRepository, never()).save(any());
        verify(elderEventPublisher, never()).publishElderCreated(any());
    }

    @Test
    void independentInScopeMemberCanStillBeMadeElder() {
        when(memberRepository.findById(7L)).thenReturn(Optional.of(target));
        when(elderRepository.findByChurchId(1L, 7L)).thenReturn(Optional.empty());
        when(elderRepository.save(any(Elder.class))).thenAnswer(inv -> {
            Elder e = inv.getArgument(0);
            e.setId(11L);
            return e;
        });

        assertThat(service.makeElder(MakeElderRequest.builder().memberId(7L).build())).isTrue();

        verify(elderRepository).save(any(Elder.class));
        verify(elderEventPublisher).publishElderCreated(any());
        verify(provenanceService).recordAssigned(any(), any(), eq(100L));
    }
}
