package com.mikkytrionze.churchmanagement.member.application.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.mikkytrionze.churchmanagement.church.domain.model.Church;
import com.mikkytrionze.churchmanagement.church.domain.repository.ChurchRepository;
import com.mikkytrionze.churchmanagement.member.api.request.MemberRequest;
import com.mikkytrionze.churchmanagement.member.domain.model.Member;
import com.mikkytrionze.churchmanagement.member.domain.repository.MemberRepository;
import com.mikkytrionze.churchmanagement.shared.exception.ConflictException;
import com.mikkytrionze.churchmanagement.shared.security.SecurityUtils;
import com.mikkytrionze.churchmanagement.shared.security.SelfTargetGuard;
import java.time.Instant;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * T119 (019-member-mobile-onboarding, FR-121): canonical email pre-check plus exact
 * conflict-signal attribution on the admin-create path.
 */
@ExtendWith(MockitoExtension.class)
class MemberServiceImplCanonicalContactTest {

    @Mock private MemberRepository memberRepository;
    @Mock private com.mikkytrionze.churchmanagement.deacon.domain.repository.DeaconRepository deaconRepository;
    @Mock private com.mikkytrionze.churchmanagement.elder.domain.repository.ElderRepository elderRepository;
    @Mock private com.mikkytrionze.churchmanagement.member.domain.service.BaptismRecordService baptismRecordService;
    @Mock private ChurchRepository churchRepository;
    @Mock private SecurityUtils securityUtils;
    @Mock private com.mikkytrionze.churchmanagement.member.infrastructure.messaging.outbox.MemberEventOutbox memberEventOutbox;
    @Mock private com.mikkytrionze.churchmanagement.member.infrastructure.credentials.CredentialProvisioningClient credentialProvisioningClient;
    @Mock private com.mikkytrionze.churchmanagement.shared.util.PhoneNumberNormalizer phoneNumberNormalizer;
    @Mock private org.springframework.transaction.PlatformTransactionManager transactionManager;
    @Mock private SelfTargetGuard selfTargetGuard;
    @Mock private com.mikkytrionze.churchmanagement.shared.audit.SecurityDenialAuditService denialAuditService;
    @Mock private com.mikkytrionze.churchmanagement.member.infrastructure.directory.IdentityDirectoryClient identityDirectoryClient;
    @Mock private com.mikkytrionze.churchmanagement.church.domain.repository.UserChurchScopeRepository userChurchScopeRepository;
    @Mock private com.mikkytrionze.churchmanagement.churchAdmin.domain.repository.SubChurchAdminAssignmentRepository assignmentRepository;
    @Mock private JdbcTemplate jdbcTemplate;

    @InjectMocks private MemberServiceImpl memberService;

    @BeforeEach
    void setUp() {
        lenient().when(phoneNumberNormalizer.normalize(anyString())).thenAnswer(inv -> inv.getArgument(0));
        lenient().when(securityUtils.hasChurchScope(anyLong(), eq(true))).thenReturn(true);
        lenient().when(churchRepository.findById(1L)).thenReturn(Optional.of(
                Church.builder().id(1L).name("Test Church").address("123 Main St").status("ACTIVE").build()));
        lenient().when(memberEventOutbox.enqueueMemberCreated(anyLong(), anyString(), anyList()))
                .thenReturn(new com.mikkytrionze.churchmanagement.member.infrastructure.messaging.outbox.MemberEventOutbox.Enqueued(1L, "event-1"));
        lenient().when(credentialProvisioningClient.provision(anyLong(), anyString(), anyList()))
                .thenReturn(new com.mikkytrionze.churchmanagement.member.infrastructure.credentials.CredentialProvisioningClient.ProvisionResult(
                        "ISSUED", "1234567890", "Temp!Passw0rd1", Instant.now().plusSeconds(3600), false, null));
        lenient().when(memberRepository.saveAndFlush(any(Member.class))).thenAnswer(inv -> {
            Member member = inv.getArgument(0);
            if (member.getId() == null) member.setId(1L);
            return member;
        });
    }

    private MemberRequest request(String tel, String email) {
        return MemberRequest.builder()
                .firstName("John").lastName("Doe").tel(tel).gender("MALE")
                .isBaptised(false).emailAddress(email).churchId(1L).build();
    }

    private static DataIntegrityViolationException violation(String constraintRef) {
        return new DataIntegrityViolationException("could not execute statement",
                new RuntimeException("Unique index or primary key violation: " + constraintRef));
    }

    @Test
    void duplicateCanonicalEmailIsRejectedWithExactEmailSignal() {
        stubCanonicalCounts(0, 1);

        ConflictException ex = assertThrows(ConflictException.class,
                () -> memberService.saveMember(request("1234567890", "  JOHN@test.com ")));

        assertEquals("MEMBER_EMAIL_CONFLICT", ex.getCode());
        assertEquals("A member with this canonical email address already exists", ex.getMessage());
        verify(memberRepository, never()).saveAndFlush(any(Member.class));
        verify(credentialProvisioningClient, never()).provision(anyLong(), anyString(), anyList());
    }

    @Test
    void duplicateCanonicalPhoneIsStillRejectedWithPhoneSignal() {
        stubCanonicalCounts(1, 0);

        ConflictException ex = assertThrows(ConflictException.class,
                () -> memberService.saveMember(request("1234567890", "john@test.com")));

        assertEquals("MEMBER_PHONE_CONFLICT", ex.getCode());
        verify(memberRepository, never()).saveAndFlush(any(Member.class));
    }

    /**
     * T145 (019-member-mobile-onboarding, FR-117): a phone held by a soft-deleted
     * row is rejected by the early deleted-inclusive pre-check with the exact
     * {@code MEMBER_PHONE_CONFLICT} signal instead of passing the check and
     * failing at flush. Deleted contacts never free (MySQL/MariaDB has no
     * partial unique index); re-registration must use a new contact.
     */
    @Test
    void deletedHeldPhoneIsRejectedEarlyWithExactPhoneSignal() {
        when(memberRepository.existsByTel("2348037778888")).thenReturn(false);
        stubCanonicalCounts(1, 0);

        ConflictException ex = assertThrows(ConflictException.class,
                () -> memberService.saveMember(request("2348037778888", "heir@example.test")));

        assertEquals("MEMBER_PHONE_CONFLICT", ex.getCode());
        assertEquals("A member with this canonical phone number already exists", ex.getMessage());
        verify(memberRepository, never()).saveAndFlush(any(Member.class));
        verify(credentialProvisioningClient, never()).provision(anyLong(), anyString(), anyList());
    }

    /**
     * T145 (019-member-mobile-onboarding, FR-117): email mirror of
     * {@link #deletedHeldPhoneIsRejectedEarlyWithExactPhoneSignal}.
     */
    @Test
    void deletedHeldEmailIsRejectedEarlyWithExactEmailSignal() {
        stubCanonicalCounts(0, 1);

        ConflictException ex = assertThrows(ConflictException.class,
                () -> memberService.saveMember(request("2348037778899", "Gone.Holder@example.test")));

        assertEquals("MEMBER_EMAIL_CONFLICT", ex.getCode());
        assertEquals("A member with this canonical email address already exists", ex.getMessage());
        verify(memberRepository, never()).saveAndFlush(any(Member.class));
        verify(credentialProvisioningClient, never()).provision(anyLong(), anyString(), anyList());
    }

    /**
     * T145: routes the deleted-inclusive canonical lookup by column so one
     * stub covers the phone and email pre-checks independently.
     */
    private void stubCanonicalCounts(int telCount, int emailCount) {
        when(jdbcTemplate.queryForObject(anyString(), eq(Integer.class), any()))
                .thenAnswer(invocation -> {
                    String sql = invocation.getArgument(0);
                    return sql.contains("canonical_email") ? emailCount : telCount;
                });
    }

    @Test
    void adminCreateStoresCanonicalEmail() {
        memberService.saveMember(request("1234567890", "  John@TEST.com "));

        ArgumentCaptor<Member> captor = ArgumentCaptor.forClass(Member.class);
        verify(memberRepository).saveAndFlush(captor.capture());
        assertEquals("john@test.com", captor.getValue().getEmailAddress());
    }

    @Test
    void raceOnCanonicalEmailMapsToEmailSignal() {
        ConflictException ex = MemberServiceImpl.attributeCreateConflict(
                violation("\"PUBLIC.UQ_MEMBERS_CANONICAL_EMAIL_INDEX ON PUBLIC.MEMBERS(CANONICAL_EMAIL)\""),
                "1234567890", "john@test.com");

        assertEquals("MEMBER_EMAIL_CONFLICT", ex.getCode());
        assertEquals("A member with this canonical email address already exists", ex.getMessage());
    }

    @Test
    void raceOnCanonicalPhoneMapsToPhoneSignal() {
        ConflictException ex = MemberServiceImpl.attributeCreateConflict(
                violation("Duplicate entry '1234567890' for key 'uq_members_canonical_tel'"),
                "1234567890", "john@test.com");

        assertEquals("MEMBER_PHONE_CONFLICT", ex.getCode());
        assertEquals("A member with this canonical phone number already exists", ex.getMessage());
    }

    @Test
    void raceOnLegacyEmailUniqueMapsToEmailSignal() {
        ConflictException ex = MemberServiceImpl.attributeCreateConflict(
                violation("Duplicate entry 'a@b.c' for key 'email_address'"),
                "1234567890", "a@b.c");

        assertEquals("MEMBER_EMAIL_CONFLICT", ex.getCode());
    }

    @Test
    void unrecognizedRaceKeepsHistoricalPhoneSignal() {
        ConflictException ex = MemberServiceImpl.attributeCreateConflict(
                violation("some other constraint failure"), "1234567890", "john@test.com");

        assertEquals("MEMBER_PHONE_CONFLICT", ex.getCode());
    }
}
