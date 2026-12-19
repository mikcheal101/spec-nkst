package com.mikkytrionze.churchmanagement.member.application.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.mikkytrionze.churchmanagement.church.domain.model.Church;
import com.mikkytrionze.churchmanagement.church.domain.repository.ChurchRepository;
import com.mikkytrionze.churchmanagement.member.application.validation.MemberContactValidator;
import com.mikkytrionze.churchmanagement.member.domain.model.Member;
import com.mikkytrionze.churchmanagement.member.domain.repository.MemberRepository;
import com.mikkytrionze.churchmanagement.member.infrastructure.credentials.CredentialProvisioningClient;
import com.mikkytrionze.churchmanagement.member.infrastructure.messaging.outbox.MemberEventOutbox;
import com.mikkytrionze.churchmanagement.member.tier.TierAuditEmitter;
import com.mikkytrionze.churchmanagement.shared.audit.MemberTierAuditPayload;
import com.mikkytrionze.churchmanagement.shared.exception.ConflictException;
import com.mikkytrionze.churchmanagement.shared.exception.TierDenialProblem;
import com.mikkytrionze.churchmanagement.shared.security.TierScopeResolver;
import com.mikkytrionze.churchmanagement.shared.util.PhoneNumberNormalizer;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionStatus;

/**
 * Direct branch coverage for {@link MemberGuestCredentialSupport} (ASD-STE100).
 * Every test asserts fail-closed behavior and that no secret material
 * (password/token) leaks into messages, exceptions, or toString output.
 */
@ExtendWith(MockitoExtension.class)
class MemberGuestCredentialSupportDirectTest {

    private static final TierScopeResolver.Actor ACTOR = new TierScopeResolver.Actor(2L, "clerk", "CLERK", "7");
    private static final String RAW_TEL = "08030000000";
    private static final String TEST_CREDENTIAL = "TestCredential-Password-0000";

    @Mock private MemberRepository memberRepository;
    @Mock private ChurchRepository churchRepository;
    @Mock private MemberEventOutbox memberEventOutbox;
    @Mock private CredentialProvisioningClient credentialProvisioningClient;
    @Mock private PlatformTransactionManager transactionManager;
    @Mock private TierScopeResolver tierScopeResolver;
    @Mock private TierAuditEmitter tierAuditEmitter;
    @Mock private PhoneNumberNormalizer phoneNumberNormalizer;

    private MemberGuestCredentialSupport support() {
        return new MemberGuestCredentialSupport(memberRepository, churchRepository,
                memberEventOutbox, credentialProvisioningClient, transactionManager,
                tierScopeResolver, tierAuditEmitter,
                new MemberSearchOutboxSupport(memberEventOutbox, () -> null),
                phoneNumberNormalizer);
    }

    private static Church church(Long id, String status) {
        Church church = Church.builder().name("C").address("A").status(status).build();
        church.setId(id);
        return church;
    }

    private static void assertNoSecretEcho(Object value) {
        assertFalse(String.valueOf(value).contains(TEST_CREDENTIAL),
                "secret material leaked into message/exception output");
    }

    private void stubGuestPersisted() {
        when(tierScopeResolver.currentActor(7L)).thenReturn(ACTOR);
        when(churchRepository.findById(7L)).thenReturn(Optional.of(church(7L, "ACTIVE")));
        when(phoneNumberNormalizer.normalize(RAW_TEL)).thenReturn(RAW_TEL);
        when(memberRepository.existsByTel(RAW_TEL)).thenReturn(false);
        lenient().when(transactionManager.getTransaction(any()))
                .thenReturn(mock(TransactionStatus.class));
        when(memberRepository.saveAndFlush(any())).thenAnswer(inv -> {
            Member persisted = inv.getArgument(0);
            persisted.setId(78L);
            return persisted;
        });
        when(tierAuditEmitter.recordSuccess(any(), any(), any(), any(), any(), any()))
                .thenReturn(mock(MemberTierAuditPayload.class));
        when(memberEventOutbox.enqueueMemberCreated(eq(78L), eq(RAW_TEL), anyList()))
                .thenReturn(new MemberEventOutbox.Enqueued(22L, "evt-22"));
    }

    @Test
    void issuesCredentialWhenPasswordPresent() {
        stubGuestPersisted();
        var issued = new CredentialProvisioningClient.ProvisionResult(
                "ISSUED", RAW_TEL, TEST_CREDENTIAL, Instant.now(), false, null);
        when(credentialProvisioningClient.provision(eq(78L), eq(RAW_TEL), anyList()))
                .thenReturn(issued);

        var response = support().createGuest(7L, RAW_TEL, "Ada", "Obi");

        assertEquals("ISSUED", response.getCredentialStatus());
        assertNotNull(response.getCredential());
        assertEquals("GUEST", response.getTier());
        assertEquals(0L, response.getTierVersion());
        assertNoSecretEcho(response);
        assertNoSecretEcho(response.getCredential());
        verify(memberEventOutbox).dispatch(22L);
    }

    @Test
    void omitsCredentialWhenPasswordAbsent() {
        stubGuestPersisted();
        var issued = new CredentialProvisioningClient.ProvisionResult(
                "ISSUED", RAW_TEL, null, Instant.now(), false, null);
        when(credentialProvisioningClient.provision(eq(78L), eq(RAW_TEL), anyList()))
                .thenReturn(issued);

        var response = support().createGuest(7L, RAW_TEL, "Ada", "Obi");

        assertEquals("ISSUED", response.getCredentialStatus());
        assertNull(response.getCredential());
        assertNull(response.getCredentialError());
        assertNoSecretEcho(response);
        verify(memberEventOutbox).dispatch(22L);
    }

    @Test
    void reportsFailedCredential() {
        stubGuestPersisted();
        when(credentialProvisioningClient.provision(eq(78L), eq(RAW_TEL), anyList()))
                .thenReturn(CredentialProvisioningClient.ProvisionResult.failed("PROVIDER_DOWN"));

        var response = support().createGuest(7L, RAW_TEL, "Ada", "Obi");

        assertEquals("FAILED", response.getCredentialStatus());
        assertNull(response.getCredential());
        assertNotNull(response.getCredentialError());
        assertEquals("PROVIDER_DOWN", response.getCredentialError().code());
        assertNoSecretEcho(response);
        assertNoSecretEcho(response.getCredentialError());
        verify(memberEventOutbox).dispatch(22L);
    }

    @Test
    void treatsPendingAsNonCredential() {
        stubGuestPersisted();
        when(credentialProvisioningClient.provision(eq(78L), eq(RAW_TEL), anyList()))
                .thenReturn(CredentialProvisioningClient.ProvisionResult
                        .pending("CREDENTIAL_PROVISIONING_UNAVAILABLE"));

        var response = support().createGuest(7L, RAW_TEL, "Ada", "Obi");

        assertEquals("PENDING", response.getCredentialStatus());
        assertNull(response.getCredential());
        assertNull(response.getCredentialError());
        assertNoSecretEcho(response);
        verify(memberEventOutbox).dispatch(22L);
    }

    @Test
    void cancelsOutboxOnOwnershipChallenge() {
        stubGuestPersisted();
        var challenged = new CredentialProvisioningClient.ProvisionResult(
                "PENDING", null, null, null, false, "ACCOUNT_LINK_REQUIRES_VERIFICATION");
        when(credentialProvisioningClient.provision(eq(78L), eq(RAW_TEL), anyList()))
                .thenReturn(challenged);

        ConflictException thrown = assertThrows(ConflictException.class,
                () -> support().createGuest(7L, RAW_TEL, "Ada", "Obi"));

        assertEquals("ACCOUNT_LINK_REQUIRES_VERIFICATION", thrown.getCode());
        assertNoSecretEcho(thrown.getMessage());
        assertNoSecretEcho(thrown.getCode());
        verify(memberEventOutbox).cancel(22L, "ACCOUNT_LINK_REQUIRES_VERIFICATION");
        verify(memberEventOutbox, never()).dispatch(anyLong());
    }

    @Test
    void auditsBlockedAndRethrowsOnTierDenial() {
        when(tierScopeResolver.currentActor(7L)).thenReturn(ACTOR);
        doThrow(new TierDenialProblem()).when(tierScopeResolver).requireTierActor(7L);

        assertThrows(TierDenialProblem.class, () -> support().createGuest(7L, RAW_TEL, "Ada", "Obi"));

        verify(tierAuditEmitter).recordBlocked(eq(ACTOR), eq(7L), isNull(),
                eq("GUEST_CREATE_DENIED"));
        verify(memberRepository, never()).saveAndFlush(any());
        verify(credentialProvisioningClient, never()).provision(anyLong(), anyString(), anyList());
    }

    @Test
    void deniesMissingChurch() {
        when(tierScopeResolver.currentActor(7L)).thenReturn(ACTOR);
        when(churchRepository.findById(7L)).thenReturn(Optional.empty());

        TierDenialProblem thrown = assertThrows(TierDenialProblem.class,
                () -> support().createGuest(7L, RAW_TEL, "Ada", "Obi"));

        assertEquals(TierDenialProblem.MESSAGE, thrown.getMessage());
        assertNoSecretEcho(thrown.getMessage());
        verify(tierAuditEmitter).recordBlocked(eq(ACTOR), eq(7L), isNull(), eq("GUEST_CREATE_DENIED"));
        verify(memberRepository, never()).saveAndFlush(any());
    }

    @Test
    void deniesInactiveChurch() {
        when(tierScopeResolver.currentActor(7L)).thenReturn(ACTOR);
        when(churchRepository.findById(7L)).thenReturn(Optional.of(church(7L, "INACTIVE")));

        assertThrows(TierDenialProblem.class, () -> support().createGuest(7L, RAW_TEL, "Ada", "Obi"));

        verify(tierAuditEmitter).recordBlocked(eq(ACTOR), eq(7L), isNull(), eq("GUEST_CREATE_DENIED"));
        verify(memberRepository, never()).existsByTel(anyString());
        verify(memberRepository, never()).saveAndFlush(any());
    }

    @Test
    void rejectsInvalidContactBeforeAnyWrite() {
        when(tierScopeResolver.currentActor(7L)).thenReturn(ACTOR);
        when(churchRepository.findById(7L)).thenReturn(Optional.of(church(7L, "ACTIVE")));

        MemberContactValidator.ValidationException thrown = assertThrows(
                MemberContactValidator.ValidationException.class,
                () -> support().createGuest(7L, "123", "Ada", "Obi"));

        assertEquals(Map.of("tel", "MEMBER_PHONE_INVALID"), thrown.getFieldErrors());
        assertNoSecretEcho(thrown.getMessage());
        assertNoSecretEcho(thrown.getFieldErrors());
        verify(memberRepository, never()).existsByTel(anyString());
        verify(memberRepository, never()).saveAndFlush(any());
    }

    @Test
    void rejectsNullTelWithRequiredError() {
        when(tierScopeResolver.currentActor(7L)).thenReturn(ACTOR);
        when(churchRepository.findById(7L)).thenReturn(Optional.of(church(7L, "ACTIVE")));

        MemberContactValidator.ValidationException thrown = assertThrows(
                MemberContactValidator.ValidationException.class,
                () -> support().createGuest(7L, null, "Ada", "Obi"));

        assertEquals(Map.of("tel", "MEMBER_PHONE_REQUIRED"), thrown.getFieldErrors());
        assertNoSecretEcho(thrown.getMessage());
        assertNoSecretEcho(thrown.getFieldErrors());
        verify(memberRepository, never()).existsByTel(anyString());
        verify(memberRepository, never()).saveAndFlush(any());
    }

    @Test
    void rejectsUnnormalizablePhone() {
        when(tierScopeResolver.currentActor(7L)).thenReturn(ACTOR);
        when(churchRepository.findById(7L)).thenReturn(Optional.of(church(7L, "ACTIVE")));
        when(phoneNumberNormalizer.normalize("0803000\n000"))
                .thenThrow(new IllegalArgumentException("bad digits"));

        MemberContactValidator.ValidationException thrown = assertThrows(
                MemberContactValidator.ValidationException.class,
                () -> support().createGuest(7L, "0803000\n000", "Ada", "Obi"));

        assertEquals(Map.of("tel", "MEMBER_PHONE_INVALID"), thrown.getFieldErrors());
        assertNoSecretEcho(thrown.getMessage());
        verify(memberRepository, never()).existsByTel(anyString());
        verify(memberRepository, never()).saveAndFlush(any());
    }

    @Test
    void detectsCanonicalDuplicate() {
        when(tierScopeResolver.currentActor(7L)).thenReturn(ACTOR);
        when(churchRepository.findById(7L)).thenReturn(Optional.of(church(7L, "ACTIVE")));
        when(phoneNumberNormalizer.normalize("0803 000 0000")).thenReturn(RAW_TEL);
        when(memberRepository.existsByTel(RAW_TEL)).thenReturn(true);

        ConflictException thrown = assertThrows(ConflictException.class,
                () -> support().createGuest(7L, "0803 000 0000", "Ada", "Obi"));

        assertEquals("MEMBER_PHONE_CONFLICT", thrown.getCode());
        assertNoSecretEcho(thrown.getMessage());
        assertNoSecretEcho(thrown.getCode());
        verify(memberRepository, never()).saveAndFlush(any());
        verify(credentialProvisioningClient, never()).provision(anyLong(), anyString(), anyList());
    }

    @Test
    void mapsFlushRaceToConflict() {
        when(tierScopeResolver.currentActor(7L)).thenReturn(ACTOR);
        when(churchRepository.findById(7L)).thenReturn(Optional.of(church(7L, "ACTIVE")));
        when(phoneNumberNormalizer.normalize(RAW_TEL)).thenReturn(RAW_TEL);
        when(memberRepository.existsByTel(RAW_TEL)).thenReturn(false);
        lenient().when(transactionManager.getTransaction(any()))
                .thenReturn(mock(TransactionStatus.class));
        when(memberRepository.saveAndFlush(any()))
                .thenThrow(new DataIntegrityViolationException("tel unique race"));

        ConflictException thrown = assertThrows(ConflictException.class,
                () -> support().createGuest(7L, RAW_TEL, "Ada", "Obi"));

        assertEquals("MEMBER_PHONE_CONFLICT", thrown.getCode());
        assertNoSecretEcho(thrown.getMessage());
        verify(credentialProvisioningClient, never()).provision(anyLong(), anyString(), anyList());
    }
}
