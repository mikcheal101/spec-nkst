package com.mikkytrionze.churchmanagement.member.application.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.mikkytrionze.churchmanagement.member.domain.model.Member;
import com.mikkytrionze.churchmanagement.member.domain.repository.MemberRepository;
import com.mikkytrionze.churchmanagement.member.infrastructure.credentials.CredentialProvisioningClient;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;

/**
 * T081 round-5: pins the reachable {@code MemberCredentialReconciliationJob}
 * branches (JaCoCo lines 99-101 tel guards, 123 backoff path, 125-129
 * interrupt path, 145 lease-unavailable, 147/148 foreign lease, 160/161
 * release failure). The null {@code ObjectProvider} guard (line 66) is
 * defensive-only and documented as dead in the round report.
 */
class CovPushProfSearchRound5ReconTest {

    private MemberRepository memberRepository;
    private CredentialProvisioningClient provisioningClient;
    private StringRedisTemplate redisTemplate;
    private ValueOperations<String, String> valueOperations;
    private ObjectProvider<StringRedisTemplate> redisProvider;
    private SimpleMeterRegistry meterRegistry;

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setUp() {
        memberRepository = mock(MemberRepository.class);
        provisioningClient = mock(CredentialProvisioningClient.class);
        redisTemplate = mock(StringRedisTemplate.class);
        valueOperations = mock(ValueOperations.class);
        redisProvider = mock(ObjectProvider.class);
        meterRegistry = new SimpleMeterRegistry();
        when(redisTemplate.opsForValue()).thenReturn(valueOperations);
        when(valueOperations.setIfAbsent(anyString(), anyString(), any(Duration.class)))
                .thenReturn(true);
        when(redisProvider.getIfAvailable()).thenReturn(redisTemplate);
    }

    private MemberCredentialReconciliationJob job(long backoffMs) {
        return new MemberCredentialReconciliationJob(memberRepository, provisioningClient,
                redisProvider, meterRegistry, 1, 50, 3, backoffMs, 120);
    }

    private Member member(long id, String tel) {
        return Member.builder().id(id).tel(tel).firstName("Member").lastName("Test")
                .createdAt(LocalDateTime.now().minusMinutes(30)).build();
    }

    private double counter(String name) {
        return meterRegistry.get(name).counter().count();
    }

    @Test
    void nullTelIsSkippedWithoutRelink() {
        when(memberRepository.findUnlinkedCreatedBefore(any(LocalDateTime.class), any()))
                .thenReturn(List.of(member(1L, null)));

        job(0).reconcile();

        verifyNoInteractions(provisioningClient);
        verify(memberRepository, never()).save(any(Member.class));
        assertEquals(1.0, counter("members.credential.reconciliation.scanned"));
    }

    @Test
    void blankTelIsSkippedWithoutRelink() {
        when(memberRepository.findUnlinkedCreatedBefore(any(LocalDateTime.class), any()))
                .thenReturn(List.of(member(2L, "   ")));

        job(0).reconcile();

        verifyNoInteractions(provisioningClient);
        verify(memberRepository, never()).save(any(Member.class));
        assertEquals(1.0, counter("members.credential.reconciliation.scanned"));
    }

    @Test
    void backoffSleepBetweenAttemptsThenLinks() {
        when(memberRepository.findUnlinkedCreatedBefore(any(LocalDateTime.class), any()))
                .thenReturn(List.of(member(3L, "0240000003")));
        when(provisioningClient.relink(3L, "0240000003")).thenReturn(false, true);

        job(5).reconcile();

        verify(provisioningClient, org.mockito.Mockito.times(2)).relink(3L, "0240000003");
        assertEquals(1.0, counter("members.credential.reconciliation.linked"));
    }

    @Test
    void interruptedSleepRestoresFlagAndExhausts() {
        when(memberRepository.findUnlinkedCreatedBefore(any(LocalDateTime.class), any()))
                .thenReturn(List.of(member(4L, "0240000004")));
        when(provisioningClient.relink(4L, "0240000004")).thenReturn(false);
        Thread.currentThread().interrupt();
        try {
            job(30_000).reconcile();
        } finally {
            assertTrue(Thread.currentThread().isInterrupted());
            Thread.interrupted();
        }

        verify(provisioningClient, org.mockito.Mockito.times(1)).relink(4L, "0240000004");
        assertEquals(1.0, counter("members.credential.reconciliation.exhausted"));
    }

    @Test
    void leaseUnavailableSkipsRun() {
        when(valueOperations.setIfAbsent(anyString(), anyString(), any(Duration.class)))
                .thenThrow(new IllegalStateException("redis down"));

        job(0).reconcile();

        verifyNoInteractions(memberRepository, provisioningClient);
    }

    @Test
    void foreignLeaseIsNotDeleted() {
        when(memberRepository.findUnlinkedCreatedBefore(any(LocalDateTime.class), any()))
                .thenReturn(List.of());
        when(valueOperations.get(MemberCredentialReconciliationJob.LEASE_KEY))
                .thenReturn("another-owner");

        job(0).reconcile();

        verify(memberRepository).findUnlinkedCreatedBefore(any(LocalDateTime.class), any());
        verify(redisTemplate, never()).delete(anyString());
    }

    @Test
    void releaseFailureIsSwallowed() {
        when(memberRepository.findUnlinkedCreatedBefore(any(LocalDateTime.class), any()))
                .thenReturn(List.of());
        when(valueOperations.get(MemberCredentialReconciliationJob.LEASE_KEY))
                .thenThrow(new IllegalStateException("redis down"));

        job(0).reconcile();

        verify(memberRepository).findUnlinkedCreatedBefore(any(LocalDateTime.class), any());
    }
}
