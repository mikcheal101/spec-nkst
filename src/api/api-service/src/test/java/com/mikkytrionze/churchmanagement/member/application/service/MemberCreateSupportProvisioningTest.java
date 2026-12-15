package com.mikkytrionze.churchmanagement.member.application.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.mikkytrionze.churchmanagement.church.domain.model.Church;
import com.mikkytrionze.churchmanagement.church.domain.repository.ChurchRepository;
import com.mikkytrionze.churchmanagement.member.api.request.MemberRequest;
import com.mikkytrionze.churchmanagement.member.api.response.MemberCreateResponse;
import com.mikkytrionze.churchmanagement.member.domain.model.Member;
import com.mikkytrionze.churchmanagement.member.domain.repository.MemberRepository;
import com.mikkytrionze.churchmanagement.member.domain.service.BaptismRecordService;
import com.mikkytrionze.churchmanagement.member.infrastructure.credentials.CredentialProvisioningClient;
import com.mikkytrionze.churchmanagement.member.infrastructure.messaging.outbox.MemberEventOutbox;
import com.mikkytrionze.churchmanagement.shared.exception.ConflictException;
import com.mikkytrionze.churchmanagement.shared.security.SecurityUtils;
import com.mikkytrionze.churchmanagement.shared.util.PhoneNumberNormalizer;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.SimpleTransactionStatus;

/**
 * Commit and provisioning branches of {@link MemberCreateSupport}: role selection, username
 * fallback, credential attachment, and the account-link fail-closed path.
 */
@ExtendWith(MockitoExtension.class)
class MemberCreateSupportProvisioningTest {

    @Mock private MemberRepository memberRepository;
    @Mock private BaptismRecordService baptismRecordService;
    @Mock private ChurchRepository churchRepository;
    @Mock private SecurityUtils securityUtils;
    @Mock private MemberEventOutbox memberEventOutbox;
    @Mock private CredentialProvisioningClient credentialProvisioningClient;
    @Mock private PlatformTransactionManager transactionManager;
    @Mock private JdbcTemplate jdbcTemplate;

    private MemberCreateSupport support;

    @BeforeEach
    void setUp() {
        MemberCanonicalContactSupport contacts =
                new MemberCanonicalContactSupport(new PhoneNumberNormalizer(), jdbcTemplate);
        MemberSearchOutboxSupport outbox =
                new MemberSearchOutboxSupport(memberEventOutbox, () -> null);
        support = new MemberCreateSupport(memberRepository, baptismRecordService, churchRepository,
                securityUtils, memberEventOutbox, credentialProvisioningClient,
                transactionManager, contacts, outbox);
        lenient().when(jdbcTemplate.queryForObject(anyString(), eq(Integer.class), any()))
                .thenReturn(0);
        when(churchRepository.findById(7L)).thenReturn(Optional.of(activeChurch()));
        when(transactionManager.getTransaction(any())).thenReturn(new SimpleTransactionStatus());
        when(memberRepository.saveAndFlush(any())).thenAnswer(invocation -> {
            Member member = invocation.getArgument(0);
            member.setId(50L);
            return member;
        });
        when(memberEventOutbox.enqueueMemberCreated(any(), any(), any()))
                .thenReturn(new MemberEventOutbox.Enqueued(900L, "evt-1"));
    }

    private static MemberRequest validRequest() {
        return MemberRequest.builder()
                .firstName("Ada")
                .lastName("Obi")
                .gender("MALE")
                .tel("08030000001")
                .churchId(7L)
                .isBaptised(false)
                .build();
    }

    private static Church activeChurch() {
        Church church = Church.builder()
                .name("Grace")
                .address("1 Faith Rd")
                .status("ACTIVE")
                .build();
        church.setId(7L);
        return church;
    }

    @Test
    void unbaptisedCreateIssuesCredential() {
        when(credentialProvisioningClient.provision(any(), any(), any())).thenReturn(
                new CredentialProvisioningClient.ProvisionResult(
                        "ISSUED", "08030000001", "temp-secret", null, false, null));

        MemberCreateResponse response = support.saveMember(validRequest());

        assertEquals("ISSUED", response.getCredentialStatus());
        assertEquals("08030000001", response.getCredential().username());
        assertEquals("temp-secret", response.getCredential().temporaryPassword());
        assertNull(response.getEmailAddress());
        verify(baptismRecordService, never()).save(any());
        ArgumentCaptor<List> roles = ArgumentCaptor.forClass(List.class);
        verify(credentialProvisioningClient).provision(eq(50L), eq("08030000001"),
                roles.capture());
        assertEquals(List.of("MEMBER_UNBAPTISED"), roles.getValue());
    }

    @Test
    void baptisedCreateSavesRecordAndStaysPending() {
        when(baptismRecordService.save(any()))
                .thenAnswer(invocation -> invocation.getArgument(0));
        when(credentialProvisioningClient.provision(any(), any(), any())).thenReturn(
                CredentialProvisioningClient.ProvisionResult.pending("CREDENTIAL_QUEUE_DOWN"));
        MemberRequest request = validRequest().toBuilder()
                .isBaptised(true)
                .serialNumber(5)
                .dateOfBaptism(LocalDate.now().minusDays(1))
                .worshipCenter("Main Hall")
                .bibleVerse("John 3:16")
                .baptisedBy("Pastor Kay")
                .build();

        MemberCreateResponse response = support.saveMember(request);

        assertEquals("PENDING", response.getCredentialStatus());
        assertNull(response.getCredential());
        assertNull(response.getCredentialError());
        verify(baptismRecordService).save(any());
        ArgumentCaptor<List> roles = ArgumentCaptor.forClass(List.class);
        verify(credentialProvisioningClient).provision(eq(50L), eq("08030000001"),
                roles.capture());
        assertEquals(List.of("MEMBER_BAPTISED"), roles.getValue());
    }

    @Test
    void issuedWithoutPasswordLeavesNoCredentialOrError() {
        when(credentialProvisioningClient.provision(any(), any(), any())).thenReturn(
                new CredentialProvisioningClient.ProvisionResult(
                        "ISSUED", "08030000001", null, null, false, null));

        MemberCreateResponse response = support.saveMember(validRequest());

        assertEquals("ISSUED", response.getCredentialStatus());
        assertNull(response.getCredential());
        assertNull(response.getCredentialError());
    }

    @Test
    void failedProvisioningReportsCredentialError() {
        when(credentialProvisioningClient.provision(any(), any(), any())).thenReturn(
                CredentialProvisioningClient.ProvisionResult.failed("AUTH_DOWN"));

        MemberCreateResponse response = support.saveMember(validRequest());

        assertEquals("FAILED", response.getCredentialStatus());
        assertNull(response.getCredential());
        assertEquals("AUTH_DOWN", response.getCredentialError().code());
    }

    @Test
    void accountLinkVerificationCancelsOutboxAndConflicts() {
        when(credentialProvisioningClient.provision(any(), any(), any())).thenReturn(
                new CredentialProvisioningClient.ProvisionResult(
                        "PENDING", null, null, null, false,
                        "ACCOUNT_LINK_REQUIRES_VERIFICATION"));

        ConflictException rejected = assertThrows(ConflictException.class,
                () -> support.saveMember(validRequest()));

        assertEquals("ACCOUNT_LINK_REQUIRES_VERIFICATION", rejected.getCode());
        verify(memberEventOutbox).cancel(900L, "ACCOUNT_LINK_REQUIRES_VERIFICATION");
        verify(memberEventOutbox, never()).dispatch(any());
    }

    @Test
    void emailOnlyCreateUsesCanonicalEmailAsUsername() {
        when(credentialProvisioningClient.provision(any(), any(), any())).thenReturn(
                CredentialProvisioningClient.ProvisionResult.pending("CREDENTIAL_QUEUE_DOWN"));
        MemberRequest request = validRequest().toBuilder()
                .tel(null)
                .emailAddress("Taken@Example.test")
                .build();
        ArgumentCaptor<Member> persisted = ArgumentCaptor.forClass(Member.class);

        MemberCreateResponse response = support.saveMember(request);

        verify(memberRepository).saveAndFlush(persisted.capture());
        assertEquals("taken@example.test", persisted.getValue().getEmailAddress());
        assertEquals("taken@example.test", response.getEmailAddress());
        verify(credentialProvisioningClient).provision(eq(50L), eq("taken@example.test"), any());
    }
}
