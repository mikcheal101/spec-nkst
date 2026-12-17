package com.mikkytrionze.churchmanagement.member.application.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.mikkytrionze.churchmanagement.church.domain.model.Church;
import com.mikkytrionze.churchmanagement.church.domain.repository.ChurchRepository;
import com.mikkytrionze.churchmanagement.church.domain.repository.UserChurchScopeRepository;
import com.mikkytrionze.churchmanagement.churchAdmin.domain.repository.SubChurchAdminAssignmentRepository;
import com.mikkytrionze.churchmanagement.deacon.domain.repository.DeaconRepository;
import com.mikkytrionze.churchmanagement.elder.domain.repository.ElderRepository;
import com.mikkytrionze.churchmanagement.member.application.validation.MemberContactValidator;
import com.mikkytrionze.churchmanagement.member.domain.enums.MemberTier;
import com.mikkytrionze.churchmanagement.member.domain.model.Member;
import com.mikkytrionze.churchmanagement.member.domain.repository.MemberRepository;
import com.mikkytrionze.churchmanagement.member.domain.service.BaptismRecordService;
import com.mikkytrionze.churchmanagement.member.infrastructure.credentials.CredentialProvisioningClient;
import com.mikkytrionze.churchmanagement.member.infrastructure.directory.IdentityDirectoryClient;
import com.mikkytrionze.churchmanagement.member.infrastructure.messaging.outbox.MemberEventOutbox;
import com.mikkytrionze.churchmanagement.member.tier.TierAuditEmitter;
import com.mikkytrionze.churchmanagement.shared.audit.MemberTierAuditPayload;
import com.mikkytrionze.churchmanagement.shared.audit.SecurityDenialAuditService;
import com.mikkytrionze.churchmanagement.shared.exception.ConflictException;
import com.mikkytrionze.churchmanagement.shared.security.SelfTargetGuard;
import com.mikkytrionze.churchmanagement.shared.security.SecurityUtils;
import com.mikkytrionze.churchmanagement.shared.security.TierScopeResolver;
import com.mikkytrionze.churchmanagement.shared.util.PhoneNumberNormalizer;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionStatus;

/**
 * T081 Round 4: guest-provisioning sides of {@link MemberServiceImpl}.
 */
@ExtendWith(MockitoExtension.class)
class CovPushMemberServiceRound4GuestTest {

    private static final TierScopeResolver.Actor ACTOR =
            new TierScopeResolver.Actor(2L, "clerk", "CLERK", "7");

    @Mock private MemberRepository memberRepository;
    @Mock private BaptismRecordService baptismRecordService;
    @Mock private ChurchRepository churchRepository;
    @Mock private SecurityUtils securityUtils;
    @Mock private MemberEventOutbox memberEventOutbox;
    @Mock private CredentialProvisioningClient credentialProvisioningClient;
    @Mock private PhoneNumberNormalizer phoneNumberNormalizer;
    @Mock private PlatformTransactionManager transactionManager;
    @Mock private JdbcTemplate jdbcTemplate;
    @Mock private SelfTargetGuard selfTargetGuard;
    @Mock private SecurityDenialAuditService denialAuditService;
    @Mock private IdentityDirectoryClient identityDirectoryClient;
    @Mock private UserChurchScopeRepository userChurchScopeRepository;
    @Mock private SubChurchAdminAssignmentRepository assignmentRepository;
    @Mock private DeaconRepository deaconRepository;
    @Mock private ElderRepository elderRepository;
    @Mock private TierScopeResolver tierScopeResolver;
    @Mock private TierAuditEmitter tierAuditEmitter;

    private MemberServiceImpl memberService() {
        return new MemberServiceImpl(memberRepository, baptismRecordService, churchRepository,
                securityUtils, memberEventOutbox, credentialProvisioningClient,
                phoneNumberNormalizer, transactionManager, jdbcTemplate, selfTargetGuard,
                denialAuditService, identityDirectoryClient, userChurchScopeRepository,
                assignmentRepository, deaconRepository, elderRepository, tierScopeResolver,
                tierAuditEmitter);
    }

    private static Church church(Long id, String status) {
        Church church = Church.builder().name("C").address("A").status(status).build();
        church.setId(id);
        return church;
    }

    private void stubGuestPersisted() {
        when(tierScopeResolver.currentActor(7L)).thenReturn(ACTOR);
        when(churchRepository.findById(7L)).thenReturn(Optional.of(church(7L, "ACTIVE")));
        when(phoneNumberNormalizer.normalize("08030000000")).thenReturn("08030000000");
        when(memberRepository.existsByTel("08030000000")).thenReturn(false);
        lenient().when(transactionManager.getTransaction(any()))
                .thenReturn(mock(TransactionStatus.class));
        when(memberRepository.saveAndFlush(any())).thenAnswer(inv -> {
            Member persisted = inv.getArgument(0);
            persisted.setId(78L);
            return persisted;
        });
        when(tierAuditEmitter.recordSuccess(any(), any(), any(), any(), any(), any()))
                .thenReturn(mock(MemberTierAuditPayload.class));
        when(memberEventOutbox.enqueueMemberCreated(eq(78L), eq("08030000000"), anyList()))
                .thenReturn(new MemberEventOutbox.Enqueued(22L, "evt-22"));
    }

    @Test
    void createGuestCancelsLinkOnOwnershipChallenge() {
        stubGuestPersisted();
        var challenged = new CredentialProvisioningClient.ProvisionResult(
                "PENDING", null, null, null, false, "ACCOUNT_LINK_REQUIRES_VERIFICATION");
        when(credentialProvisioningClient.provision(eq(78L), eq("08030000000"), anyList()))
                .thenReturn(challenged);

        ConflictException thrown = assertThrows(ConflictException.class,
                () -> memberService().createGuest(7L, "08030000000", "Ada", "Obi"));

        assertEquals("ACCOUNT_LINK_REQUIRES_VERIFICATION", thrown.getCode());
        verify(memberEventOutbox).cancel(22L, "ACCOUNT_LINK_REQUIRES_VERIFICATION");
        verify(memberEventOutbox, never()).dispatch(anyLong());
    }

    @Test
    void createGuestIssuesCredentialWhenPasswordPresent() {
        stubGuestPersisted();
        var issued = new CredentialProvisioningClient.ProvisionResult(
                "ISSUED", "08030000000", "tmp", Instant.now(), false, null);
        when(credentialProvisioningClient.provision(eq(78L), eq("08030000000"), anyList()))
                .thenReturn(issued);

        var response = memberService().createGuest(7L, "08030000000", "Ada", "Obi");

        assertEquals("ISSUED", response.getCredentialStatus());
        assertNotNull(response.getCredential());
        assertEquals(MemberTier.GUEST.name(), response.getTier());
        assertEquals(0L, response.getTierVersion());
        verify(memberEventOutbox).dispatch(22L);
    }

    @Test
    void createGuestOmitsCredentialWithoutPassword() {
        stubGuestPersisted();
        var issued = new CredentialProvisioningClient.ProvisionResult(
                "ISSUED", "08030000000", null, Instant.now(), false, null);
        when(credentialProvisioningClient.provision(eq(78L), eq("08030000000"), anyList()))
                .thenReturn(issued);

        var response = memberService().createGuest(7L, "08030000000", "Ada", "Obi");

        assertEquals("ISSUED", response.getCredentialStatus());
        assertNull(response.getCredential());
        assertNull(response.getCredentialError());
    }

    @Test
    void createGuestReportsFailedCredential() {
        stubGuestPersisted();
        var failed = CredentialProvisioningClient.ProvisionResult.failed("PROVIDER_DOWN");
        when(credentialProvisioningClient.provision(eq(78L), eq("08030000000"), anyList()))
                .thenReturn(failed);

        var response = memberService().createGuest(7L, "08030000000", "Ada", "Obi");

        assertEquals("FAILED", response.getCredentialStatus());
        assertNull(response.getCredential());
        assertNotNull(response.getCredentialError());
    }

    @Test
    void createGuestRejectsLetterPhoneBeforeAnyWrite() {
        when(tierScopeResolver.currentActor(7L)).thenReturn(ACTOR);
        when(churchRepository.findById(7L)).thenReturn(Optional.of(church(7L, "ACTIVE")));

        MemberContactValidator.ValidationException thrown = assertThrows(
                MemberContactValidator.ValidationException.class,
                () -> memberService().createGuest(7L, "0803ABC0000", "Ada", "Obi"));

        assertEquals(Map.of("tel", "MEMBER_PHONE_INVALID"), thrown.getFieldErrors());
        verify(memberRepository, never()).existsByTel(anyString());
        verify(memberRepository, never()).saveAndFlush(any());
    }

    @Test
    void createGuestRejectsShortPhoneBeforeAnyWrite() {
        when(tierScopeResolver.currentActor(7L)).thenReturn(ACTOR);
        when(churchRepository.findById(7L)).thenReturn(Optional.of(church(7L, "ACTIVE")));

        MemberContactValidator.ValidationException thrown = assertThrows(
                MemberContactValidator.ValidationException.class,
                () -> memberService().createGuest(7L, "123", "Ada", "Obi"));

        assertEquals(Map.of("tel", "MEMBER_PHONE_INVALID"), thrown.getFieldErrors());
        verify(memberRepository, never()).existsByTel(anyString());
        verify(memberRepository, never()).saveAndFlush(any());
    }

    @Test
    void createGuestDetectsCanonicalDuplicateBeforeAnyWrite() {
        when(tierScopeResolver.currentActor(7L)).thenReturn(ACTOR);
        when(churchRepository.findById(7L)).thenReturn(Optional.of(church(7L, "ACTIVE")));
        when(phoneNumberNormalizer.normalize("0803 000 0000")).thenReturn("08030000000");
        when(memberRepository.existsByTel("08030000000")).thenReturn(true);

        ConflictException thrown = assertThrows(ConflictException.class,
                () -> memberService().createGuest(7L, "0803 000 0000", "Ada", "Obi"));

        assertEquals("MEMBER_PHONE_CONFLICT", thrown.getCode());
        verify(memberRepository).existsByTel("08030000000");
        verify(memberRepository, never()).saveAndFlush(any());
        verify(credentialProvisioningClient, never()).provision(anyLong(), anyString(), anyList());
    }

    @Test
    void createGuestRejectsUnnormalizablePhoneWithFieldError() {
        when(tierScopeResolver.currentActor(7L)).thenReturn(ACTOR);
        when(churchRepository.findById(7L)).thenReturn(Optional.of(church(7L, "ACTIVE")));
        when(phoneNumberNormalizer.normalize("0803000\n000"))
                .thenThrow(new IllegalArgumentException("Phone number must contain digits only"));

        MemberContactValidator.ValidationException thrown = assertThrows(
                MemberContactValidator.ValidationException.class,
                () -> memberService().createGuest(7L, "0803000\n000", "Ada", "Obi"));

        assertEquals(Map.of("tel", "MEMBER_PHONE_INVALID"), thrown.getFieldErrors());
        verify(memberRepository, never()).existsByTel(anyString());
        verify(memberRepository, never()).saveAndFlush(any());
    }
}
