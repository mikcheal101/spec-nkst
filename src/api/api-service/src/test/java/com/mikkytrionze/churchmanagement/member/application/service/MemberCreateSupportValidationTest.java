package com.mikkytrionze.churchmanagement.member.application.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.mikkytrionze.churchmanagement.church.domain.model.Church;
import com.mikkytrionze.churchmanagement.church.domain.repository.ChurchRepository;
import com.mikkytrionze.churchmanagement.member.api.request.MemberRequest;
import com.mikkytrionze.churchmanagement.member.domain.repository.MemberRepository;
import com.mikkytrionze.churchmanagement.member.domain.service.BaptismRecordService;
import com.mikkytrionze.churchmanagement.member.infrastructure.credentials.CredentialProvisioningClient;
import com.mikkytrionze.churchmanagement.member.infrastructure.messaging.outbox.MemberEventOutbox;
import com.mikkytrionze.churchmanagement.shared.exception.BadRequestException;
import com.mikkytrionze.churchmanagement.shared.exception.ConflictException;
import com.mikkytrionze.churchmanagement.shared.exception.ResourceNotFoundException;
import com.mikkytrionze.churchmanagement.shared.security.SecurityUtils;
import com.mikkytrionze.churchmanagement.shared.util.PhoneNumberNormalizer;

import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.MockedConstruction;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.SimpleTransactionStatus;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Fail-closed validation edges of {@link MemberCreateSupport}: every rejected create raises
 * before any member row, outbox entry, or credential call exists.
 */
@ExtendWith(MockitoExtension.class)
class MemberCreateSupportValidationTest {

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

    private void withActiveChurch() {
        when(churchRepository.findById(7L)).thenReturn(Optional.of(activeChurch()));
    }

    private void withTransaction() {
        when(transactionManager.getTransaction(any())).thenReturn(new SimpleTransactionStatus());
    }

    @Test
    void nullRequestRejectedBeforeScopeLookup() {
        BadRequestException rejected =
                assertThrows(BadRequestException.class, () -> support.saveMember(null));

        assertEquals("MEMBER_CHURCH_REQUIRED", rejected.getMessage());
        verify(churchRepository, never()).findById(any());
    }

    @Test
    void missingChurchIdRejectedBeforeScopeLookup() {
        MemberRequest request = validRequest().toBuilder().churchId(null).build();

        BadRequestException rejected =
                assertThrows(BadRequestException.class, () -> support.saveMember(request));

        assertEquals("MEMBER_CHURCH_REQUIRED", rejected.getMessage());
        verify(churchRepository, never()).findById(any());
    }

    @Test
    void unknownChurchRejectedAsNotFound() {
        when(churchRepository.findById(7L)).thenReturn(Optional.empty());

        ResourceNotFoundException rejected = assertThrows(ResourceNotFoundException.class,
                () -> support.saveMember(validRequest()));

        assertEquals("Church not found with id: 7", rejected.getMessage());
    }

    @Test
    void inactiveChurchRejectedAsBadRequest() {
        Church church = activeChurch();
        church.setStatus("INACTIVE");
        when(churchRepository.findById(7L)).thenReturn(Optional.of(church));

        BadRequestException rejected = assertThrows(BadRequestException.class,
                () -> support.saveMember(validRequest()));

        assertEquals("MEMBER_CHURCH_INACTIVE", rejected.getMessage());
        verify(memberRepository, never()).saveAndFlush(any());
    }

    @Test
    void baptisedWithoutRecordRejected() {
        withActiveChurch();
        MemberRequest request = validRequest().toBuilder().isBaptised(true).build();

        assertThrows(IllegalArgumentException.class, () -> support.saveMember(request));

        verify(memberRepository, never()).saveAndFlush(any());
    }

    @Test
    void blankContactsRejectedAsValidationError() {
        withActiveChurch();
        MemberRequest request = validRequest().toBuilder().tel(null).emailAddress(null).build();

        BadRequestException rejected = assertThrows(BadRequestException.class,
                () -> support.saveMember(request));

        assertEquals("VALIDATION_ERROR", rejected.getMessage());
        verify(memberRepository, never()).saveAndFlush(any());
    }

    @Test
    void existingTelRejectedAsPhoneConflict() {
        withActiveChurch();
        when(memberRepository.existsByTel("08030000001")).thenReturn(true);

        ConflictException rejected = assertThrows(ConflictException.class,
                () -> support.saveMember(validRequest()));

        assertEquals("MEMBER_PHONE_CONFLICT", rejected.getCode());
        verify(credentialProvisioningClient, never()).provision(any(), any(), any());
    }

    @Test
    void canonicalTelTakenRejectedAsPhoneConflict() {
        withActiveChurch();
        when(jdbcTemplate.queryForObject(anyString(), eq(Integer.class), any())).thenReturn(1);
        MemberRequest request = validRequest().toBuilder().emailAddress(null).build();

        ConflictException rejected = assertThrows(ConflictException.class,
                () -> support.saveMember(request));

        assertEquals("MEMBER_PHONE_CONFLICT", rejected.getCode());
    }

    @Test
    void canonicalEmailTakenRejectedAsEmailConflict() {
        withActiveChurch();
        when(jdbcTemplate.queryForObject(anyString(), eq(Integer.class), any())).thenReturn(1);
        MemberRequest request = validRequest().toBuilder()
                .tel(null)
                .emailAddress("Taken@Example.test")
                .build();

        ConflictException rejected = assertThrows(ConflictException.class,
                () -> support.saveMember(request));

        assertEquals("MEMBER_EMAIL_CONFLICT", rejected.getCode());
    }

    @Test
    void duplicateTelAtCommitAttributedAsPhoneConflict() {
        withActiveChurch();
        withTransaction();
        when(memberRepository.saveAndFlush(any())).thenThrow(
                new DataIntegrityViolationException("duplicate key value violates "
                        + "unique constraint \"uq_members_canonical_tel\""));

        ConflictException rejected = assertThrows(ConflictException.class,
                () -> support.saveMember(validRequest()));

        assertEquals("MEMBER_PHONE_CONFLICT", rejected.getCode());
        verify(credentialProvisioningClient, never()).provision(any(), any(), any());
    }

    @Test
    void duplicateEmailAtCommitAttributedAsEmailConflict() {
        withActiveChurch();
        withTransaction();
        when(memberRepository.saveAndFlush(any())).thenThrow(
                new DataIntegrityViolationException("duplicate key value violates "
                        + "unique constraint \"uq_members_canonical_email\""));

        ConflictException rejected = assertThrows(ConflictException.class,
                () -> support.saveMember(validRequest()));

        assertEquals("MEMBER_EMAIL_CONFLICT", rejected.getCode());
        verify(credentialProvisioningClient, never()).provision(any(), any(), any());
    }

    @Test
    void nullCommitFailsClosedWithoutSideEffects() {
        withActiveChurch();

        try (MockedConstruction<TransactionTemplate> templates = mockConstruction(
                TransactionTemplate.class,
                (tx, context) -> when(tx.execute(any())).thenReturn(null))) {
            IllegalStateException failed = assertThrows(IllegalStateException.class,
                    () -> support.saveMember(validRequest()));

            assertEquals("Member transaction did not commit", failed.getMessage());
            assertNotNull(templates);
        }
        verify(credentialProvisioningClient, never()).provision(any(), any(), any());
        verify(memberEventOutbox, never()).dispatch(any());
    }
}
