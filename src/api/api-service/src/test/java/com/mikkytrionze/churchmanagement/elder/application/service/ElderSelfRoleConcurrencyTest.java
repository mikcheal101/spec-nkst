package com.mikkytrionze.churchmanagement.elder.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.mikkytrionze.churchmanagement.church.domain.model.Church;
import com.mikkytrionze.churchmanagement.elder.api.request.MakeElderRequest;
import com.mikkytrionze.churchmanagement.elder.domain.gateway.ElderEventPublisher;
import com.mikkytrionze.churchmanagement.elder.domain.repository.ElderRepository;
import com.mikkytrionze.churchmanagement.member.domain.model.Member;
import com.mikkytrionze.churchmanagement.member.domain.repository.MemberRepository;
import com.mikkytrionze.churchmanagement.shared.audit.RoleAssignmentProvenanceService;
import com.mikkytrionze.churchmanagement.shared.exception.SelfRoleChangeNotAllowedException;
import com.mikkytrionze.churchmanagement.shared.security.SecurityUtils;
import com.mikkytrionze.churchmanagement.shared.security.SelfTargetGuard;
import java.util.Optional;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/** T108 — two parallel self-elder promotions both deny and leave no role, event, or provenance. */
@ExtendWith(MockitoExtension.class)
class ElderSelfRoleConcurrencyTest {

    @Mock private ElderRepository elderRepository;
    @Mock private MemberRepository memberRepository;
    @Mock private SecurityUtils securityUtils;
    @Mock private SelfTargetGuard selfTargetGuard;
    @Mock private RoleAssignmentProvenanceService provenanceService;
    @Mock private ElderEventPublisher elderEventPublisher;

    @InjectMocks
    private ElderServiceImpl service;

    @Test
    void twoParallelSelfElderCreationsBothDenyWithoutAnyRoleWrite() throws Exception {
        Member actor = Member.builder().id(9L).userId(200L)
                .church(Church.builder().id(1L).build()).build();
        when(memberRepository.findById(9L)).thenReturn(Optional.of(actor));
        org.mockito.Mockito.doThrow(new SelfRoleChangeNotAllowedException("ELDER"))
                .when(selfTargetGuard).assertNotSelfRoleChange(200L, 9L, "ELDER");

        CountDownLatch start = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            Future<Boolean> first = pool.submit(() -> denied(start));
            Future<Boolean> second = pool.submit(() -> denied(start));
            start.countDown();
            assertThat(first.get()).isTrue();
            assertThat(second.get()).isTrue();
        } finally {
            pool.shutdownNow();
        }

        verify(elderRepository, never()).save(any());
        verify(elderEventPublisher, never()).publishElderCreated(any());
        verify(provenanceService, never()).recordAssigned(any(), any(), any());
    }

    private Boolean denied(CountDownLatch start) throws Exception {
        start.await();
        try {
            service.makeElder(MakeElderRequest.builder().memberId(9L).build());
            return false;
        } catch (SelfRoleChangeNotAllowedException expected) {
            return true;
        }
    }
}
