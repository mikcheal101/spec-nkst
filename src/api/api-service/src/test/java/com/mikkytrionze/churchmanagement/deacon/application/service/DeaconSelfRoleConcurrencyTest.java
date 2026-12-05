package com.mikkytrionze.churchmanagement.deacon.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.mikkytrionze.churchmanagement.church.domain.model.Church;
import com.mikkytrionze.churchmanagement.church.domain.repository.ChurchRepository;
import com.mikkytrionze.churchmanagement.deacon.api.request.MakeDeaconRequest;
import com.mikkytrionze.churchmanagement.deacon.domain.gateway.DeaconEventPublisher;
import com.mikkytrionze.churchmanagement.deacon.domain.repository.DeaconRepository;
import com.mikkytrionze.churchmanagement.member.domain.model.Member;
import com.mikkytrionze.churchmanagement.member.domain.repository.MemberRepository;
import com.mikkytrionze.churchmanagement.shared.audit.RoleAssignmentProvenanceService;
import com.mikkytrionze.churchmanagement.shared.audit.SecurityDenialAuditService;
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

@ExtendWith(MockitoExtension.class)
class DeaconSelfRoleConcurrencyTest {

    @Mock private DeaconRepository deaconRepository;
    @Mock private MemberRepository memberRepository;
    @Mock private SecurityUtils securityUtils;
    @Mock private ChurchRepository churchRepository;
    @Mock private com.mikkytrionze.churchmanagement.member.domain.service.BaptismRecordService baptismRecordService;
    @Mock private SelfTargetGuard selfTargetGuard;
    @Mock private SecurityDenialAuditService denialAuditService;
    @Mock private RoleAssignmentProvenanceService provenanceService;
    @Mock private DeaconEventPublisher deaconEventPublisher;

    @InjectMocks
    private DeaconServiceImpl service;

    @Test
    void twoParallelSelfDeaconCreationsBothDenyWithoutAnyRoleWrite() throws Exception {
        Member actor = Member.builder().id(7L).userId(100L)
                .church(Church.builder().id(1L).build()).build();
        when(memberRepository.findById(7L)).thenReturn(Optional.of(actor));
        org.mockito.Mockito.doThrow(new SelfRoleChangeNotAllowedException("DEACON"))
                .when(selfTargetGuard).assertNotSelfRoleChange(100L, 7L, "DEACON");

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

        verify(deaconRepository, never()).save(any());
        verify(deaconEventPublisher, never()).publishDeaconCreated(any());
        verify(provenanceService, never()).recordAssigned(any(), any(), any());
    }

    private Boolean denied(CountDownLatch start) throws Exception {
        start.await();
        try {
            service.createDeacon(MakeDeaconRequest.builder().memberId(7L).build());
            return false;
        } catch (SelfRoleChangeNotAllowedException expected) {
            return true;
        }
    }
}
