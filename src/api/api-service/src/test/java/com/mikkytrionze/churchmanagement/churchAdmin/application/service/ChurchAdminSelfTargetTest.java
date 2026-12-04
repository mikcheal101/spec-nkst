package com.mikkytrionze.churchmanagement.churchAdmin.application.service;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.mikkytrionze.churchmanagement.church.domain.model.Church;
import com.mikkytrionze.churchmanagement.church.domain.repository.ChurchRepository;
import com.mikkytrionze.churchmanagement.member.domain.model.Member;
import com.mikkytrionze.churchmanagement.member.domain.repository.MemberRepository;
import com.mikkytrionze.churchmanagement.shared.exception.SelfTargetNotAllowedException;
import com.mikkytrionze.churchmanagement.shared.security.SecurityUtils;
import com.mikkytrionze.churchmanagement.shared.security.SelfTargetGuard;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.access.AccessDeniedException;

@ExtendWith(MockitoExtension.class)
class ChurchAdminSelfTargetTest {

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
    private ChurchAdminServiceImpl service;

    @Test
    void selfPromotionIsDeniedBeforeAnyLookupOrMutation() {
        org.mockito.Mockito.doThrow(new SelfTargetNotAllowedException("this operation"))
                .when(selfTargetGuard).assertNotSelfMember(5L);

        assertThatThrownBy(() -> service.setChurchAdmin(5L))
                .isInstanceOf(SelfTargetNotAllowedException.class);

        verify(memberRepository, never()).findById(5L);
        verify(memberRepository, never()).save(org.mockito.ArgumentMatchers.any());
        verify(churchAdminEventOutbox, never()).enqueueChurchAdminUpdated(
                org.mockito.ArgumentMatchers.anyBoolean(), org.mockito.ArgumentMatchers.any(),
                org.mockito.ArgumentMatchers.any());
    }

    @Test
    void outOfScopeTargetIsDeniedBeforeAnyMutation() {
        Church foreign = Church.builder().id(9L).name("B").build();
        Member target = Member.builder().id(5L).church(foreign).isAdmin(false).build();
        when(memberRepository.findById(5L)).thenReturn(Optional.of(target));
        org.mockito.Mockito.doThrow(new AccessDeniedException("Church scope denied"))
                .when(securityUtils).assertChurchScope(9L);

        assertThatThrownBy(() -> service.setChurchAdmin(5L))
                .isInstanceOf(AccessDeniedException.class);

        org.assertj.core.api.Assertions.assertThat(target.isAdmin()).isFalse();
        verify(memberRepository, never()).save(org.mockito.ArgumentMatchers.any());
        verify(churchAdminEventOutbox, never()).enqueueChurchAdminUpdated(
                org.mockito.ArgumentMatchers.anyBoolean(), org.mockito.ArgumentMatchers.any(),
                org.mockito.ArgumentMatchers.any());
    }
}
