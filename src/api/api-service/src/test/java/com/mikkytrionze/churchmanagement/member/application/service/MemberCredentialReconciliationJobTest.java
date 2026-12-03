package com.mikkytrionze.churchmanagement.member.application.service;

import com.mikkytrionze.churchmanagement.member.domain.model.Member;
import com.mikkytrionze.churchmanagement.member.domain.repository.MemberRepository;
import com.mikkytrionze.churchmanagement.member.infrastructure.credentials.CredentialProvisioningClient;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * T147. Reconciliation links a missed/DLQ'd member exactly once, is a no-op for linked members,
 * stops at its bound, and never creates identities or credentials.
 */
@ExtendWith(MockitoExtension.class)
class MemberCredentialReconciliationJobTest {

    @Mock MemberRepository memberRepository;
    @Mock CredentialProvisioningClient credentialProvisioningClient;
    @Mock StringRedisTemplate redisTemplate;
    @Mock ValueOperations<String, String> valueOperations;
    @Mock ObjectProvider<StringRedisTemplate> redisProvider;

    private final SimpleMeterRegistry meterRegistry = new SimpleMeterRegistry();
    private MemberCredentialReconciliationJob job;

    @BeforeEach
    void setUp() {
        lenient().when(redisTemplate.opsForValue()).thenReturn(valueOperations);
        lenient().when(valueOperations.setIfAbsent(anyString(), anyString(), any(Duration.class)))
                .thenReturn(true);
        lenient().when(redisProvider.getIfAvailable()).thenReturn(redisTemplate);
        job = new MemberCredentialReconciliationJob(memberRepository, credentialProvisioningClient,
                redisProvider, meterRegistry, 1, 50, 3, 0, 120);
    }

    private Member member(long id, String tel, Long userId, boolean deleted) {
        return Member.builder()
                .id(id)
                .tel(tel)
                .firstName("Member")
                .lastName("Test")
                .createdAt(LocalDateTime.now().minusMinutes(30))
                .deleted(deleted)
                .userId(userId)
                .build();
    }

    private double counter(String name) {
        return meterRegistry.get(name).counter().count();
    }

    @Test
    void linksEachUnlinkedMemberExactlyOnceAndNeverSaves() {
        Member first = member(1L, "0240000001", null, false);
        Member second = member(2L, "0240000002", null, false);
        when(memberRepository.findUnlinkedCreatedBefore(any(LocalDateTime.class), any()))
                .thenReturn(List.of(first, second));
        when(credentialProvisioningClient.relink(1L, "0240000001")).thenReturn(true);
        when(credentialProvisioningClient.relink(2L, "0240000002")).thenReturn(true);

        job.reconcile();

        verify(credentialProvisioningClient).relink(1L, "0240000001");
        verify(credentialProvisioningClient).relink(2L, "0240000002");
        verify(credentialProvisioningClient, times(2)).relink(any(), anyString());
        verify(memberRepository, never()).save(any(Member.class));
        verify(memberRepository, never()).saveAll(any());
        verify(memberRepository, never()).delete(any(Member.class));
        assertEquals(2.0, counter("members.credential.reconciliation.linked"));
        assertEquals(2.0, counter("members.credential.reconciliation.scanned"));
    }

    @Test
    void aLinkedMemberIsANoOpBecauseTheQueryExcludesIt() {
        when(memberRepository.findUnlinkedCreatedBefore(any(LocalDateTime.class), any()))
                .thenReturn(List.of());

        job.reconcile();

        verifyNoInteractions(credentialProvisioningClient);
        verify(memberRepository, never()).save(any(Member.class));
    }

    @Test
    void retriesAreBoundedAndExhaustionStopsWithoutCreatingIdentities() {
        Member member = member(3L, "0240000003", null, false);
        when(memberRepository.findUnlinkedCreatedBefore(any(LocalDateTime.class), any()))
                .thenReturn(List.of(member));
        when(credentialProvisioningClient.relink(3L, "0240000003")).thenReturn(false);

        job.reconcile();

        verify(credentialProvisioningClient, times(3)).relink(3L, "0240000003");
        verify(memberRepository, never()).save(any(Member.class));
        verify(memberRepository, never()).saveAll(any());
        assertEquals(1.0, counter("members.credential.reconciliation.exhausted"));
    }

    @Test
    void skipsRowsThatAreDeletedOrAlreadyLinkedDefensively() {
        Member linked = member(4L, "0240000004", 99L, false);
        Member deleted = member(5L, "0240000005", null, true);
        when(memberRepository.findUnlinkedCreatedBefore(any(LocalDateTime.class), any()))
                .thenReturn(List.of(linked, deleted));

        job.reconcile();

        verifyNoInteractions(credentialProvisioningClient);
        verify(memberRepository, never()).save(any(Member.class));
    }

    @Test
    void skipsTheRunWhenAnotherInstanceOwnsTheLease() {
        when(valueOperations.setIfAbsent(anyString(), anyString(), any(Duration.class)))
                .thenReturn(false);

        job.reconcile();

        verifyNoInteractions(memberRepository, credentialProvisioningClient);
    }

    @Test
    void runsWithoutALeaseWhenRedisIsAbsent() {
        @SuppressWarnings("unchecked")
        org.springframework.beans.factory.ObjectProvider<StringRedisTemplate> empty = org.mockito.Mockito.mock(
                org.springframework.beans.factory.ObjectProvider.class);
        when(empty.getIfAvailable()).thenReturn(null);
        MemberCredentialReconciliationJob withoutRedis = new MemberCredentialReconciliationJob(
                memberRepository, credentialProvisioningClient, empty, meterRegistry, 1, 50, 3, 0, 120);
        when(memberRepository.findUnlinkedCreatedBefore(any(LocalDateTime.class), any()))
                .thenReturn(List.of());

        withoutRedis.reconcile();

        verify(memberRepository).findUnlinkedCreatedBefore(any(LocalDateTime.class), any());
        verifyNoInteractions(redisTemplate);
    }

    @Test
    void releasesOnlyItsOwnLease() {
        ArgumentCaptor<String> owner = ArgumentCaptor.forClass(String.class);
        when(valueOperations.setIfAbsent(eq(MemberCredentialReconciliationJob.LEASE_KEY),
                owner.capture(), any(Duration.class))).thenReturn(true);
        when(memberRepository.findUnlinkedCreatedBefore(any(LocalDateTime.class), any()))
                .thenReturn(List.of());
        when(valueOperations.get(MemberCredentialReconciliationJob.LEASE_KEY))
                .thenAnswer(invocation -> owner.getValue());

        job.reconcile();

        verify(redisTemplate, atLeastOnce()).delete(MemberCredentialReconciliationJob.LEASE_KEY);
    }
}
