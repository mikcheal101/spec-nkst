package com.mikkytrionze.churchmanagement.member.application.service;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.calls;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.mikkytrionze.churchmanagement.church.domain.model.Church;
import com.mikkytrionze.churchmanagement.member.api.request.CommunicantEvidenceValidator;
import com.mikkytrionze.churchmanagement.member.application.validation.MemberContactValidator;
import com.mikkytrionze.churchmanagement.member.domain.enums.Gender;
import com.mikkytrionze.churchmanagement.member.domain.enums.MemberTier;
import com.mikkytrionze.churchmanagement.member.domain.model.Member;
import com.mikkytrionze.churchmanagement.member.domain.model.MemberVerificationStatus;
import com.mikkytrionze.churchmanagement.member.domain.repository.MemberProfileRepository;
import com.mikkytrionze.churchmanagement.member.domain.repository.MemberRepository;
import com.mikkytrionze.churchmanagement.member.domain.repository.MemberVerificationStatusRepository;
import com.mikkytrionze.churchmanagement.member.infrastructure.messaging.outbox.MemberEventOutbox;
import com.mikkytrionze.churchmanagement.shared.audit.SecurityDenialAuditService;
import com.mikkytrionze.churchmanagement.shared.exception.BadRequestException;
import com.mikkytrionze.churchmanagement.shared.exception.ConflictException;
import com.mikkytrionze.churchmanagement.shared.exception.ResourceNotFoundException;
import com.mikkytrionze.churchmanagement.shared.exception.TierDenialProblem;
import com.mikkytrionze.churchmanagement.shared.security.SecurityUtils;
import com.mikkytrionze.churchmanagement.shared.security.TierScopeResolver;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.PreparedStatementCreator;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;

/**
 * T081 coverage push (in-scope only): fail-closed branch coverage for the member
 * application services — {@link MemberServiceImpl}, {@link MemberVerificationService}
 * and {@link MemberTierApprovalService}.
 *
 * <p>Pins: audit-on-denial with rollback semantics (a failed audit never masks the
 * denial, a denied mutation writes nothing), 422 validation preceding gates, and
 * no disclosure on cross-church denials.
 */
@ExtendWith(MockitoExtension.class)
class CovPushServiceBranchTest {

    // MemberServiceImpl collaborators
    @Mock private MemberRepository memberRepository;
    @Mock private com.mikkytrionze.churchmanagement.member.domain.service.BaptismRecordService baptismRecordService;
    @Mock private com.mikkytrionze.churchmanagement.church.domain.repository.ChurchRepository churchRepository;
    @Mock private SecurityUtils securityUtils;
    @Mock private MemberEventOutbox memberEventOutbox;
    @Mock private com.mikkytrionze.churchmanagement.member.infrastructure.credentials.CredentialProvisioningClient credentialProvisioningClient;
    @Mock private com.mikkytrionze.churchmanagement.shared.util.PhoneNumberNormalizer phoneNumberNormalizer;
    @Mock private org.springframework.transaction.PlatformTransactionManager transactionManager;
    @Mock private JdbcTemplate jdbcTemplate;
    @Mock private com.mikkytrionze.churchmanagement.shared.security.SelfTargetGuard selfTargetGuard;
    @Mock private SecurityDenialAuditService denialAuditService;
    @Mock private com.mikkytrionze.churchmanagement.member.infrastructure.directory.IdentityDirectoryClient identityDirectoryClient;
    @Mock private com.mikkytrionze.churchmanagement.church.domain.repository.UserChurchScopeRepository userChurchScopeRepository;
    @Mock private com.mikkytrionze.churchmanagement.churchAdmin.domain.repository.SubChurchAdminAssignmentRepository assignmentRepository;
    @Mock private com.mikkytrionze.churchmanagement.deacon.domain.repository.DeaconRepository deaconRepository;
    @Mock private com.mikkytrionze.churchmanagement.elder.domain.repository.ElderRepository elderRepository;
    @Mock private TierScopeResolver tierScopeResolver;
    @Mock private com.mikkytrionze.churchmanagement.member.tier.TierAuditEmitter tierAuditEmitter;

    // MemberVerificationService collaborators
    @Mock private MemberVerificationStatusRepository verificationStatusRepository;
    @Mock private MemberProfileService memberProfileService;

    // MemberTierApprovalService collaborators
    @Mock private MemberTierTransitionApplier applier;
    @Mock private MemberProfileRepository profileRepository;
    @Mock private CommunicantEvidenceValidator evidenceValidator;

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    private MemberServiceImpl memberService() {
        return new MemberServiceImpl(memberRepository, baptismRecordService, churchRepository,
                securityUtils, memberEventOutbox, credentialProvisioningClient,
                phoneNumberNormalizer, transactionManager, jdbcTemplate, selfTargetGuard,
                denialAuditService, identityDirectoryClient, userChurchScopeRepository,
                assignmentRepository, deaconRepository, elderRepository, tierScopeResolver,
                tierAuditEmitter);
    }

    private MemberVerificationService verificationService() {
        return new MemberVerificationService(memberRepository, verificationStatusRepository,
                memberProfileService, securityUtils, jdbcTemplate);
    }

    private MemberTierApprovalService approvalService() {
        return new MemberTierApprovalService(applier, tierScopeResolver, securityUtils,
                profileRepository, memberRepository, evidenceValidator, tierAuditEmitter);
    }

    /** Real {@link SecurityUtils} wired to the mocked repositories (round-2 scope tests). */
    private SecurityUtils realSecurityUtils() {
        return new SecurityUtils(memberRepository, churchRepository, userChurchScopeRepository,
                assignmentRepository);
    }

    private static Church church(Long id, String status) {
        Church church = Church.builder().name("C").address("A").status(status).build();
        church.setId(id);
        return church;
    }

    private static Member member(Long id, Long userId, Long churchId) {
        Member member = new Member();
        member.setId(id);
        member.setUserId(userId);
        member.setChurch(churchId == null ? null : church(churchId, "ACTIVE"));
        return member;
    }

    private static void authenticate(String name, String... authorities) {
        var grants = java.util.Arrays.stream(authorities)
                .map(SimpleGrantedAuthority::new).toList();
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(name, null, grants));
    }

    private static void adminAuth() {
        authenticate("cov-admin", "ROLE_ADMIN");
    }

    // ---------------------------------------------------------------------------------
    // MemberServiceImpl.attributeCreateConflict / createHint — exact signal, both sides
    // ---------------------------------------------------------------------------------

    private static DataIntegrityViolationException violation(String detail) {
        return new DataIntegrityViolationException("constraint failed",
                new RuntimeException(detail));
    }

    @Test
    void conflictHintReadsCanonicalColumnsFirst() {
        assertEquals("phone", MemberServiceImpl.createConflictHint(
                violation("Duplicate entry for key 'members.uk_canonical_tel'")));
        assertEquals("email", MemberServiceImpl.createConflictHint(
                violation("Duplicate entry for key 'members.uk_canonical_email'")));
        assertEquals("email", MemberServiceImpl.createConflictHint(
                violation("Duplicate entry 'a@x' for key 'members.email_address'")));
        assertEquals("phone", MemberServiceImpl.createConflictHint(
                violation("Duplicate entry for key 'members(tel)'")));
        assertNull(MemberServiceImpl.createConflictHint(violation("some other constraint")));
    }

    @Test
    void conflictAttributionPrefersEmailOnlyForEmailHint() {
        ConflictException email = MemberServiceImpl.attributeCreateConflict(
                violation("uk_canonical_email"), "080", "a@x.test");
        assertEquals("MEMBER_EMAIL_CONFLICT", email.getCode());

        ConflictException phone = MemberServiceImpl.attributeCreateConflict(
                violation("uk_canonical_tel"), "080", "a@x.test");
        assertEquals("MEMBER_PHONE_CONFLICT", phone.getCode());

        ConflictException unknown = MemberServiceImpl.attributeCreateConflict(
                violation("unrecognized"), "080", "a@x.test");
        assertEquals("MEMBER_PHONE_CONFLICT", unknown.getCode());
    }

    // ---------------------------------------------------------------------------------
    // MemberServiceImpl.saveMember — validation precedes any write
    // ---------------------------------------------------------------------------------

    @Test
    void saveMemberRejectsMissingRequestBeforeScope() {
        assertThrows(BadRequestException.class, () -> memberService().saveMember(null));

        var request = mock(com.mikkytrionze.churchmanagement.member.api.request.MemberRequest.class);
        when(request.getChurchId()).thenReturn(null);
        when(request.getTel()).thenReturn("08030000000");
        when(request.getEmailAddress()).thenReturn("a@x.test");
        assertThrows(BadRequestException.class, () -> memberService().saveMember(request));
        verifyNoInteractions(churchRepository);
    }

    @Test
    void saveMemberRejectsInactiveChurch() {
        var request = mock(com.mikkytrionze.churchmanagement.member.api.request.MemberRequest.class);
        when(request.getChurchId()).thenReturn(7L);
        when(request.getTel()).thenReturn("08030000000");
        when(request.getEmailAddress()).thenReturn("a@x.test");
        when(churchRepository.findById(7L)).thenReturn(Optional.of(church(7L, "INACTIVE")));

        assertThrows(BadRequestException.class, () -> memberService().saveMember(request));
        verify(memberRepository, never()).saveAndFlush(any());
    }

    @Test
    void saveMemberRejectsUnnormalizablePhone() {
        var request = mock(com.mikkytrionze.churchmanagement.member.api.request.MemberRequest.class);
        when(request.getTel()).thenReturn("bad!!!");
        when(request.getEmailAddress()).thenReturn("a@x.test");

        MemberContactValidator.ValidationException thrown = assertThrows(
                MemberContactValidator.ValidationException.class,
                () -> memberService().saveMember(request));

        assertEquals("MEMBER_PHONE_INVALID", thrown.getFieldErrors().get("tel"));
        verify(memberRepository, never()).saveAndFlush(any());
    }

    // ---------------------------------------------------------------------------------
    // MemberServiceImpl.deleteMember — soft-delete, role cleanup, deferred publish
    // ---------------------------------------------------------------------------------

    @Test
    void deleteMemberSoftDeletesAndDefersPublishPastCommit() {
        Member target = member(3L, 11L, 7L);
        target.setTel("08030000000");
        target.setAdmin(true);
        when(memberRepository.findById(3L)).thenReturn(Optional.of(target));
        when(securityUtils.hasChurchScope(7L, true)).thenReturn(true);
        when(deaconRepository.findByMemberId(3L)).thenReturn(Optional.empty());
        when(elderRepository.findByMemberId(3L)).thenReturn(Optional.empty());
        when(memberRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        when(memberEventOutbox.enqueueMemberDeleted(eq(3L), eq(11L), any()))
                .thenReturn(new MemberEventOutbox.Enqueued(9L, "evt-9"));
        doThrow(new RuntimeException("broker down")).when(memberEventOutbox).dispatch(9L);

        assertDoesNotThrow(() -> memberService().deleteMember(3L));

        assertTrue(target.isDeleted());
        assertFalse(target.isAdmin());
        verify(memberEventOutbox).enqueueMemberDeleted(eq(3L), eq(11L), any());
        verify(memberEventOutbox).dispatch(9L);
    }

    @Test
    void deleteMemberOutsideScopeAuditsAndThrowsNotFound() {
        Member target = member(3L, 11L, 9L);
        when(memberRepository.findById(3L)).thenReturn(Optional.of(target));
        when(securityUtils.hasChurchScope(9L, true)).thenReturn(false);

        assertThrows(ResourceNotFoundException.class, () -> memberService().deleteMember(3L));

        verify(denialAuditService).recordDenied(eq("MEMBER_DELETE"), eq("MEMBER"), eq("3"),
                eq("MEMBER_OUTSIDE_SCOPE"));
        verify(memberRepository, never()).save(any());
    }

    // ---------------------------------------------------------------------------------
    // MemberServiceImpl.retryCredential — both credential branches
    // ---------------------------------------------------------------------------------

    private Member credentialedMember() {
        Member target = member(1L, 11L, 7L);
        target.setTel(null);
        target.setEmailAddress("A@X.TEST");
        target.setBaptised(true);
        return target;
    }

    @Test
    void retryCredentialRejectsBlankId() {
        assertThrows(IllegalArgumentException.class, () -> memberService().retryCredential(null));
        assertThrows(IllegalArgumentException.class, () -> memberService().retryCredential(0L));
    }

    @Test
    void retryCredentialRelinksOnlyOnIssued() {
        when(memberRepository.findWithChurchById(1L)).thenReturn(Optional.of(credentialedMember()));
        var issued = new com.mikkytrionze.churchmanagement.member.infrastructure.credentials
                .CredentialProvisioningClient.ProvisionResult("ISSUED", "a@x.test", "tmp",
                        null, false, null);
        when(credentialProvisioningClient.provision(eq(1L), eq("a@x.test"), anyList()))
                .thenReturn(issued);

        var response = memberService().retryCredential(1L);

        assertEquals("ISSUED", response.credentialStatus());
        verify(credentialProvisioningClient).relink(1L, "a@x.test");
    }

    @Test
    void retryCredentialSkipsRelinkWhenNotIssued() {
        when(memberRepository.findWithChurchById(1L)).thenReturn(Optional.of(credentialedMember()));
        var failed = com.mikkytrionze.churchmanagement.member.infrastructure.credentials
                .CredentialProvisioningClient.ProvisionResult.failed("PROVIDER_DOWN");
        when(credentialProvisioningClient.provision(eq(1L), eq("a@x.test"), anyList()))
                .thenReturn(failed);

        var response = memberService().retryCredential(1L);

        assertEquals("FAILED", response.credentialStatus());
        verify(credentialProvisioningClient, never()).relink(anyLong(), anyString());
    }

    // ---------------------------------------------------------------------------------
    // MemberServiceImpl read paths — visibility, fallback, audit
    // ---------------------------------------------------------------------------------

    @Test
    void directoryReadRejectsBlankIdBeforeLookup() {
        assertThrows(IllegalArgumentException.class, () -> memberService().getDirectory(null));
        assertThrows(IllegalArgumentException.class, () -> memberService().getDirectory(0L));
        assertThrows(IllegalArgumentException.class, () -> memberService().getDirectoryByUser(-1L));
        verifyNoInteractions(memberRepository);
    }

    @Test
    void directoryReadOutsideScopeAuditsWithoutDisclosure() {
        Member target = member(3L, 11L, 9L);
        when(memberRepository.findWithChurchById(3L)).thenReturn(Optional.of(target));
        when(securityUtils.isSuperAdmin()).thenReturn(false);
        when(securityUtils.getScopedChurchIds()).thenReturn(Set.of(7L));

        ResourceNotFoundException thrown = assertThrows(ResourceNotFoundException.class,
                () -> memberService().getDirectory(3L));

        // Non-disclosing 404 carries no church detail.
        assertFalse(thrown.getMessage().contains("9"));
        verify(denialAuditService).recordDenied(eq("MEMBER_READ"), eq("MEMBER"), eq("3"),
                eq("MEMBER_OUTSIDE_SCOPE"));
    }

    @Test
    void accountDirectoryServesSuperAdminWithoutAffiliation() {
        authenticate("root", "ROLE_SUPER_ADMIN");
        when(securityUtils.isSuperAdmin()).thenReturn(true);
        when(assignmentRepository.findByAssigneeUserIdAndStatus(eq(5L), any()))
                .thenReturn(List.of());
        when(userChurchScopeRepository.findByUserId(5L)).thenReturn(List.of());
        var identity = new com.mikkytrionze.churchmanagement.member.infrastructure.directory
                .IdentityDirectoryClient.DirectoryIdentity(5L, "op", "Op Full", "op@x.test", "080");
        when(identityDirectoryClient.find(5L)).thenReturn(Optional.of(identity));

        var response = memberService().getDirectoryByUser(5L);

        assertEquals(5L, response.getUserId());
        assertTrue(response.isReadOnly());
        assertNull(response.getChurch());
    }

    @Test
    void accountDirectoryDeniesUnaffiliatedNonAdmin() {
        authenticate("viewer", "MEMBERS:VIEW");
        when(securityUtils.isSuperAdmin()).thenReturn(false);
        when(assignmentRepository.findByAssigneeUserIdAndStatus(eq(5L), any()))
                .thenReturn(List.of());
        when(userChurchScopeRepository.findByUserId(5L)).thenReturn(List.of());

        assertThrows(ResourceNotFoundException.class, () -> memberService().getDirectoryByUser(5L));
        verify(denialAuditService).recordDenied(eq("MEMBER_READ"), eq("MEMBER"), eq("5"),
                eq("MEMBER_OUTSIDE_SCOPE"));
    }

    @Test
    void deprecatedChurchMemberRouteNeverDisclosesScope() {
        when(securityUtils.isSuperAdmin()).thenReturn(false);
        when(securityUtils.getScopedChurchIds()).thenReturn(Set.of(7L));

        // Invisible church: same 404 as a missing member.
        assertThrows(ResourceNotFoundException.class,
                () -> memberService().getChurchMember(9L, 3L));

        // Visible church but blank member id: fail closed before lookup.
        assertThrows(IllegalArgumentException.class,
                () -> memberService().getChurchMember(7L, null));

        // Member of another church: 404, not 403.
        Member other = member(3L, 11L, 9L);
        when(memberRepository.findById(3L)).thenReturn(Optional.of(other));
        assertThrows(ResourceNotFoundException.class,
                () -> memberService().getChurchMember(7L, 3L));
    }

    @Test
    void scopedListsShortCircuitOnEmptyScope() {
        when(securityUtils.isSuperAdmin()).thenReturn(false);
        when(securityUtils.getScopedChurchIds()).thenReturn(Set.of());
        var pageable = Pageable.unpaged();

        assertTrue(memberService().getAllMembers(pageable, null).isEmpty());
        assertTrue(memberService().getAllMembers(pageable, true).isEmpty());
        assertTrue(memberService().searchMembers("ada", pageable, null).isEmpty());
        verifyNoInteractions(memberRepository);
    }

    @Test
    void superAdminReadsBypassScope() {
        when(securityUtils.isSuperAdmin()).thenReturn(true);
        var pageable = Pageable.unpaged();
        when(memberRepository.findAll(pageable)).thenReturn(new PageImpl<>(List.of()));
        when(memberRepository.findAllByIsBaptised(eq(true), eq(pageable)))
                .thenReturn(new PageImpl<>(List.of()));

        memberService().getAllMembers(pageable, null);
        memberService().getAllMembers(pageable, true);
        verify(memberRepository).findAll(pageable);
        verify(memberRepository).findAllByIsBaptised(eq(true), eq(pageable));
    }

    @Test
    void managementViewerExcludesSelfRow() {
        authenticate("mgr", "MEMBERS:UPDATE");
        when(securityUtils.isSuperAdmin()).thenReturn(false);
        when(securityUtils.isManagementViewer()).thenReturn(true);
        when(securityUtils.getScopedChurchIds()).thenReturn(Set.of(7L));
        when(securityUtils.getCurrentMemberOrNull()).thenReturn(member(5L, 42L, 7L));
        var pageable = Pageable.unpaged();
        when(memberRepository.findAllByChurchIdInExcluding(eq(Set.of(7L)), eq(5L), eq(pageable)))
                .thenReturn(new PageImpl<>(List.of()));
        when(memberRepository.findAllByChurchIdInAndIsBaptisedExcluding(
                eq(Set.of(7L)), eq(true), eq(5L), eq(pageable)))
                .thenReturn(new PageImpl<>(List.of()));

        memberService().getAllMembers(pageable, null);
        memberService().getAllMembers(pageable, true);
        verify(memberRepository).findAllByChurchIdInExcluding(eq(Set.of(7L)), eq(5L), eq(pageable));
    }

    @Test
    void churchMembersListRequiresVisibility() {
        when(securityUtils.isSuperAdmin()).thenReturn(false);
        when(securityUtils.getScopedChurchIds()).thenReturn(Set.of(7L));

        assertThrows(AccessDeniedException.class,
                () -> memberService().getAllChurchMembers(9L, Pageable.unpaged()));
    }

    // ---------------------------------------------------------------------------------
    // MemberVerificationService — guards, validation, transitions, replays
    // ---------------------------------------------------------------------------------

    private Member churchMember(Long id, Long churchId) {
        Member m = new Member();
        m.setId(id);
        m.setUserId(901L);
        m.setTel("+234800009001");
        m.setFirstName("Odin");
        m.setLastName("Unit");
        m.setGender(Gender.MALE);
        m.setChurch(church(churchId, "ACTIVE"));
        return m;
    }

    private MemberVerificationStatus row(Long memberId, String status) {
        return MemberVerificationStatus.builder().memberId(memberId).status(status)
                .effectiveAt(LocalDateTime.now().withSecond(0).withNano(0)).build();
    }

    private void stubReplayLookup(List<Map<String, Object>> first, List<Map<String, Object>> second) {
        when(jdbcTemplate.queryForList(anyString(), anyLong(), anyString(), anyString(),
                anyString(), anyString())).thenReturn(first, second);
    }

    private void stubAuditInsert(long generatedId) {
        doAnswer(inv -> {
            KeyHolder keys = inv.getArgument(1);
            keys.getKeyList().add(Map.of("GENERATED_KEY", generatedId));
            return 1;
        }).when(jdbcTemplate).update(any(PreparedStatementCreator.class), any(KeyHolder.class));
        lenient().when(verificationStatusRepository.saveAndFlush(any()))
                .thenAnswer(inv -> inv.getArgument(0));
    }

    @Test
    void approveValidatesIdentifiersBeforeGates() {
        adminAuth();
        var bothMissing = assertThrows(
                MemberVerificationService.VerificationValidationException.class,
                () -> verificationService().approve(null, null, null, "k"));
        assertTrue(bothMissing.getFields().containsKey("memberId"));
        assertTrue(bothMissing.getFields().containsKey("churchId"));

        var churchOnly = assertThrows(
                MemberVerificationService.VerificationValidationException.class,
                () -> verificationService().approve(null, 1L, null, "k"));
        assertEquals(Set.of("memberId"), churchOnly.getFields().keySet());
    }

    @Test
    void approveDeniesNonAdminAndAnonymous() {
        authenticate("plain", "ROLE_USER");
        assertThrows(MemberVerificationService.VerificationAdminOnlyException.class,
                () -> verificationService().approve(1L, 1L, null, "k"));

        SecurityContextHolder.getContext().setAuthentication(
                new AnonymousAuthenticationToken("key", "anon",
                        List.of(new SimpleGrantedAuthority("ROLE_ANONYMOUS"))));
        assertThrows(MemberProfileService.UnauthenticatedException.class,
                () -> verificationService().approve(1L, 1L, null, "k"));
    }

    @Test
    void approveMapsUnknownMemberToValidation() {
        adminAuth();
        when(memberRepository.findById(99L)).thenReturn(Optional.empty());

        assertThrows(MemberVerificationService.VerificationSubjectNotFoundException.class,
                () -> verificationService().approve(99L, 1L, null, "k"));
    }

    @Test
    void approveDeniesCrossChurchWithoutDisclosure() {
        adminAuth();
        when(memberRepository.findById(301L)).thenReturn(Optional.of(churchMember(301L, 1L)));
        lenient().when(securityUtils.getCurrentMemberOrNull()).thenReturn(null);

        var thrown = assertThrows(
                MemberVerificationService.VerificationCrossChurchException.class,
                () -> verificationService().approve(301L, 2L, null, "k"));
        assertFalse(thrown.getMessage().contains("2"));
    }

    @Test
    void approveDeniesCallerOutsideTargetScope() {
        adminAuth();
        when(memberRepository.findById(301L)).thenReturn(Optional.of(churchMember(301L, 1L)));
        when(securityUtils.getCurrentMemberOrNull()).thenReturn(churchMember(77L, 1L));
        when(securityUtils.hasChurchScope(1L, true)).thenReturn(false);

        assertThrows(MemberVerificationService.VerificationCrossChurchException.class,
                () -> verificationService().approve(301L, 1L, null, "k"));
    }

    @Test
    void approveRejectsNonPendingTransition() {
        adminAuth();
        when(memberRepository.findById(301L)).thenReturn(Optional.of(churchMember(301L, 1L)));
        lenient().when(securityUtils.getCurrentMemberOrNull()).thenReturn(null);
        when(verificationStatusRepository.findById(301L))
                .thenReturn(Optional.of(row(301L, MemberVerificationStatus.VERIFIED)));
        stubReplayLookup(List.of(), List.of());

        var thrown = assertThrows(
                MemberVerificationService.VerificationTransitionException.class,
                () -> verificationService().approve(301L, 1L, null, "k"));
        assertEquals(MemberVerificationStatus.VERIFIED, thrown.getCurrentStatus());
        assertEquals(MemberVerificationStatus.VERIFIED, thrown.getRequestedStatus());
    }

    @Test
    void approveSuccessRecordsNoteBranches() {
        adminAuth();
        when(memberRepository.findById(301L)).thenReturn(Optional.of(churchMember(301L, 1L)));
        lenient().when(securityUtils.getCurrentMemberOrNull()).thenReturn(null);
        lenient().when(securityUtils.getCurrentUserIdOrNull()).thenReturn(901L);
        when(verificationStatusRepository.findById(301L))
                .thenAnswer(inv -> Optional.of(row(301L, MemberVerificationStatus.PENDING_VERIFICATION)));
        stubReplayLookup(List.of(), List.of());
        stubAuditInsert(55L);

        Map<String, Object> withNote = verificationService().approve(301L, 1L, "reviewed", "k-1");
        assertEquals(MemberVerificationStatus.VERIFIED, withNote.get("newStatus"));
        assertEquals("reviewed", withNote.get("note"));
        assertEquals(901L, withNote.get("actor"));

        Map<String, Object> withoutNote = verificationService().approve(301L, 1L, "   ", "k-2");
        assertFalse(withoutNote.containsKey("note"));
    }

    @Test
    void approveReplayCarriesStoredNote() {
        adminAuth();
        when(memberRepository.findById(301L)).thenReturn(Optional.of(churchMember(301L, 1L)));
        lenient().when(securityUtils.getCurrentMemberOrNull()).thenReturn(null);
        when(verificationStatusRepository.findById(301L))
                .thenReturn(Optional.of(row(301L, MemberVerificationStatus.VERIFIED)));
        Map<String, Object> stored = new java.util.LinkedHashMap<>();
        stored.put("actor_id", 901L);
        stored.put("subject_member_id", 301L);
        stored.put("church_id", 1L);
        stored.put("prior_status", MemberVerificationStatus.PENDING_VERIFICATION);
        stored.put("new_status", MemberVerificationStatus.VERIFIED);
        stored.put("reason_text", "{\"reasons\":[],\"correctionSteps\":[],\"note\":\"first look\"}");
        stored.put("event_at", Timestamp.valueOf(LocalDateTime.now().withSecond(0).withNano(0)));
        stubReplayLookup(List.of(stored), List.of());

        Map<String, Object> replay = verificationService().approve(301L, 1L, null, "k-1");

        assertEquals("first look", replay.get("note"));
        assertEquals(MemberVerificationStatus.VERIFIED, replay.get("newStatus"));
    }

    @Test
    void rejectRequiresNonBlankReasonsAndNormalizesSteps() {
        adminAuth();
        when(memberRepository.findById(301L)).thenReturn(Optional.of(churchMember(301L, 1L)));
        lenient().when(securityUtils.getCurrentMemberOrNull()).thenReturn(null);
        when(verificationStatusRepository.findById(301L))
                .thenReturn(Optional.of(row(301L, MemberVerificationStatus.PENDING_VERIFICATION)));
        stubReplayLookup(List.of(), List.of());

        assertThrows(MemberVerificationService.VerificationValidationException.class,
                () -> verificationService().reject(301L, 1L,
                        new java.util.ArrayList<>(java.util.Arrays.asList("  ", null)),
                        null, "k"));

        stubAuditInsert(56L);
        Map<String, Object> result = verificationService()
                .reject(301L, 1L,
                        new java.util.ArrayList<>(java.util.Arrays.asList("ok", null, "  ", " x ")),
                        null, "k");
        assertEquals(List.of("ok", "x"), result.get("reasons"));
        assertEquals(List.of(), result.get("correctionSteps"));
    }

    @Test
    void rejectReplayRebuildsLegacyEnvelopeBranches() {
        adminAuth();
        when(memberRepository.findById(301L)).thenReturn(Optional.of(churchMember(301L, 1L)));
        lenient().when(securityUtils.getCurrentMemberOrNull()).thenReturn(null);
        when(verificationStatusRepository.findById(301L))
                .thenReturn(Optional.of(row(301L, MemberVerificationStatus.REJECTED)));
        Map<String, Object> stored = new java.util.LinkedHashMap<>();
        stored.put("actor_id", "not-a-number");
        stored.put("subject_member_id", 301L);
        stored.put("church_id", 1L);
        stored.put("prior_status", MemberVerificationStatus.PENDING_VERIFICATION);
        stored.put("new_status", MemberVerificationStatus.REJECTED);
        stored.put("reason_text",
                "{\"reasons\":\"[not json\",\"correctionSteps\":[],\"profileId\":\"ext-9\"}");
        stored.put("event_at", LocalDateTime.now().withSecond(0).withNano(0));
        stubReplayLookup(List.of(stored), List.of());

        Map<String, Object> replay = verificationService()
                .reject(301L, 1L, List.of("other"), List.of(), "k");

        assertEquals(List.of("[not json"), replay.get("reasons"));
        assertNull(replay.get("actor"));
    }

    @Test
    void duplicateAuditWithoutReplayRethrows() {
        adminAuth();
        when(memberRepository.findById(301L)).thenReturn(Optional.of(churchMember(301L, 1L)));
        lenient().when(securityUtils.getCurrentMemberOrNull()).thenReturn(null);
        when(verificationStatusRepository.findById(301L))
                .thenReturn(Optional.of(row(301L, MemberVerificationStatus.PENDING_VERIFICATION)));
        stubReplayLookup(List.of(), List.of());
        doThrow(new DataIntegrityViolationException("uq_member_audit_idem_replay"))
                .when(jdbcTemplate).update(any(PreparedStatementCreator.class), any(KeyHolder.class));

        MemberVerificationService.VerificationAuditWriteFailedException thrown = assertThrows(
                MemberVerificationService.VerificationAuditWriteFailedException.class,
                () -> verificationService().approve(301L, 1L, null, "k"));
        assertInstanceOf(DataIntegrityViolationException.class, thrown.getCause());
    }

    @Test
    void resubmitValidatesKeyAndMemberBeforeState() {
        var noMember = assertThrows(
                MemberVerificationService.VerificationValidationException.class,
                () -> verificationService().resubmit(null, Map.of(), null, "k"));
        assertEquals(Set.of("memberId"), noMember.getFields().keySet());

        var noKey = assertThrows(
                MemberVerificationService.VerificationValidationException.class,
                () -> verificationService().resubmit(301L, Map.of(), null, "  "));
        assertEquals(Set.of("idempotencyKey"), noKey.getFields().keySet());
    }

    @Test
    void resubmitGatesNonRejectedWithoutSideEffects() {
        when(verificationStatusRepository.findById(301L))
                .thenReturn(Optional.of(row(301L, MemberVerificationStatus.VERIFIED)));
        stubReplayLookup(List.of(), List.of());

        var thrown = assertThrows(
                MemberVerificationService.VerificationGatedException.class,
                () -> verificationService().resubmit(301L, Map.of(), null, "k"));
        assertEquals(MemberVerificationStatus.VERIFIED, thrown.getCurrentStatus());
        assertEquals(MemberVerificationStatus.PENDING_VERIFICATION, thrown.getRequestedStatus());
        verifyNoInteractions(memberProfileService);
    }

    @Test
    void resubmitSuccessLinksAuditToSubmittedRow() {
        when(memberRepository.findById(301L)).thenReturn(Optional.of(churchMember(301L, 1L)));
        when(verificationStatusRepository.findById(301L))
                .thenReturn(Optional.of(row(301L, MemberVerificationStatus.REJECTED)));
        stubReplayLookup(List.of(), List.of());
        when(memberProfileService.submitProfile(any())).thenReturn(Map.of("profileId", 9L));
        stubAuditInsert(57L);

        Map<String, Object> result = verificationService()
                .resubmit(301L, Map.of("displayName", "Ada"), "photo-1", "k-9");

        assertEquals(MemberVerificationStatus.PENDING_VERIFICATION, result.get("newStatus"));
        assertEquals(9L, result.get("profileId"));
    }

    @Test
    void resubmitWithoutStatusRowFailsWithoutSilentCreate() {
        when(memberRepository.findById(301L)).thenReturn(Optional.of(churchMember(301L, 1L)));
        when(verificationStatusRepository.findById(301L))
                .thenReturn(Optional.of(row(301L, MemberVerificationStatus.REJECTED)),
                        Optional.empty());
        stubReplayLookup(List.of(), List.of());
        when(memberProfileService.submitProfile(any())).thenReturn(Map.of("profileId", 9L));

        MemberVerificationService.VerificationAuditWriteFailedException thrown = assertThrows(
                MemberVerificationService.VerificationAuditWriteFailedException.class,
                () -> verificationService().resubmit(301L, null, null, "k-9"));
        assertInstanceOf(IllegalStateException.class, thrown.getCause());
    }

    @Test
    void statusReadsNormalizeUnknownAndMissingRows() {
        when(memberRepository.findById(301L)).thenReturn(Optional.of(churchMember(301L, 1L)));

        assertEquals(MemberVerificationStatus.ONBOARDING_INCOMPLETE,
                verificationService().currentStatusOf(null));
        when(verificationStatusRepository.findById(301L))
                .thenReturn(Optional.of(row(301L, "archived_legacy")));
        assertEquals(MemberVerificationStatus.ONBOARDING_INCOMPLETE,
                verificationService().currentStatusOf(301L));
        assertTrue(verificationService().currentRowOf(null).isEmpty());

        MemberVerificationStatus bare = MemberVerificationStatus.builder()
                .memberId(301L).status("archived_legacy").build();
        when(verificationStatusRepository.findById(301L)).thenReturn(Optional.of(bare));
        Map<String, Object> view = verificationService().statusViewOf(301L);
        assertEquals(MemberVerificationStatus.ONBOARDING_INCOMPLETE, view.get("status"));
        assertNull(view.get("effectiveTime"));
        assertEquals(List.of(), view.get("reasons"));
        assertEquals(List.of(), view.get("correctionSteps"));
    }

    // ---------------------------------------------------------------------------------
    // MemberTierApprovalService — denial accounting on every in-attempt denial
    // ---------------------------------------------------------------------------------

    private static final TierScopeResolver.Actor ACTOR =
            new TierScopeResolver.Actor(2L, "clerk", "CLERK", "7");

    @Test
    void tierScopeDenialInsideAttemptIsAudited() {
        when(tierScopeResolver.currentActor(7L)).thenReturn(ACTOR);
        doThrow(new TierDenialProblem()).when(tierScopeResolver).requireTierActor(7L);

        assertThrows(TierDenialProblem.class,
                () -> approvalService().approveToVerified(5L, 7L, 0L));
        verify(tierAuditEmitter).recordBlocked(ACTOR, 7L, 5L, "TIER_APPROVAL_DENIED");
    }

    @Test
    void guestScopeDenialInsideAttemptIsAudited() {
        when(tierScopeResolver.currentActor(7L)).thenReturn(ACTOR);
        doThrow(new TierDenialProblem()).when(tierScopeResolver).requireTierActor(7L);

        assertThrows(TierDenialProblem.class,
                () -> memberService().createGuest(7L, "08030000000", "Ada", "Obi"));
        verify(tierAuditEmitter).recordBlocked(ACTOR, 7L, null, "GUEST_CREATE_DENIED");
    }

    @Test
    void resolutionFailureDeniesBeforeAnyAudit() {
        when(tierScopeResolver.currentActor(7L)).thenThrow(new TierDenialProblem());

        assertThrows(TierDenialProblem.class,
                () -> approvalService().approveToVerified(5L, 7L, 0L));
        verifyNoInteractions(tierAuditEmitter);
    }

    // ---------------------------------------------------------------------------------
    // Round 2: remaining fail-closed sides — SecurityUtils
    // ---------------------------------------------------------------------------------

    @Test
    void loggedInUserMapsRepositoryFailures() {
        authenticate("member@x.test");
        doThrow(new NullPointerException("gone")).when(memberRepository)
                .findByIdentifier("member@x.test");
        assertThrows(ResourceNotFoundException.class, () -> realSecurityUtils().getLoggedInUser());

        doThrow(new IllegalStateException("down")).when(memberRepository)
                .findByIdentifier("member@x.test");
        assertThrows(ResourceNotFoundException.class, () -> realSecurityUtils().getLoggedInUser());
    }

    @Test
    void currentMemberResolvesThroughUidFallback() {
        authenticate("member@x.test");
        when(memberRepository.findByIdentifier("member@x.test")).thenReturn(Optional.empty());
        var auth = new UsernamePasswordAuthenticationToken("member@x.test", null, List.of());
        auth.setDetails(Map.of("uid", 42L));
        SecurityContextHolder.getContext().setAuthentication(auth);
        Member linked = member(5L, 42L, 7L);
        when(memberRepository.findByUserId(42L)).thenReturn(Optional.of(linked));

        assertSame(linked, realSecurityUtils().getCurrentMemberOrNull());
    }

    @Test
    void loggedInUserResolvesThroughUidFallback() {
        authenticate("member@x.test");
        when(memberRepository.findByIdentifier("member@x.test")).thenReturn(Optional.empty());
        var auth = new UsernamePasswordAuthenticationToken("member@x.test", null, List.of());
        auth.setDetails(Map.of("uid", 42L));
        SecurityContextHolder.getContext().setAuthentication(auth);
        Member linked = member(5L, 42L, 7L);
        when(memberRepository.findByUserId(42L)).thenReturn(Optional.of(linked));

        assertSame(linked, realSecurityUtils().getLoggedInUser());
    }

    @Test
    void unauthenticatedSecurityChecksFailClosed() {
        SecurityContextHolder.clearContext();

        assertFalse(realSecurityUtils().isSuperAdmin());
        assertFalse(realSecurityUtils().isManagementViewer());
    }

    @Test
    void hierarchyWalkStopsAtMissingChurch() {
        Church parent = church(7L, "ACTIVE");
        com.mikkytrionze.churchmanagement.church.domain.model.UserChurchScope scope =
                com.mikkytrionze.churchmanagement.church.domain.model.UserChurchScope
                        .builder().userId(42L).church(parent).build();
        when(userChurchScopeRepository.findByUserId(42L)).thenReturn(List.of(scope));
        when(assignmentRepository.findByAssigneeUserIdAndStatus(eq(42L), any()))
                .thenReturn(List.of());
        when(churchRepository.findById(9L)).thenReturn(Optional.empty());

        assertFalse(realSecurityUtils().isWithinAdministeredHierarchy(42L, 9L));
    }

    @Test
    void subChurchTargetWithoutRowDenies() {
        authenticate("member@x.test");
        when(memberRepository.findByIdentifier("member@x.test"))
                .thenReturn(Optional.of(member(5L, 42L, 7L)));
        when(userChurchScopeRepository.existsByUserIdAndChurchId(42L, 9L)).thenReturn(false);
        when(assignmentRepository.findByAssigneeUserIdAndStatus(eq(42L), any()))
                .thenReturn(List.of());
        when(churchRepository.findById(9L)).thenReturn(Optional.empty());

        assertFalse(realSecurityUtils().canManageSubChurchTarget(9L));
    }

    @Test
    void nullChurchScopesAndAssignmentsAreSkipped() {
        authenticate("viewer@x.test", "MEMBERS:VIEW");
        when(memberRepository.findByIdentifier("viewer@x.test"))
                .thenReturn(Optional.of(member(5L, 42L, 7L)));
        com.mikkytrionze.churchmanagement.church.domain.model.UserChurchScope nullScope =
                com.mikkytrionze.churchmanagement.church.domain.model.UserChurchScope
                        .builder().userId(42L).church(null).build();
        when(userChurchScopeRepository.findByUserId(42L)).thenReturn(List.of(nullScope));
        com.mikkytrionze.churchmanagement.churchAdmin.domain.model.SubChurchAdminAssignment nullAssignment =
                com.mikkytrionze.churchmanagement.churchAdmin.domain.model.SubChurchAdminAssignment
                        .builder().assigneeUserId(42L).church(null)
                        .status(com.mikkytrionze.churchmanagement.churchAdmin.domain.model
                                .SubChurchAdminAssignment.Status.ACTIVE)
                        .build();
        when(assignmentRepository.findByAssigneeUserIdAndStatus(eq(42L), any()))
                .thenReturn(List.of(nullAssignment));
        when(churchRepository.findIdsByParentChurchIdIn(Set.of(7L))).thenReturn(List.of());

        assertEquals(Set.of(7L), realSecurityUtils().getScopedChurchIds());
    }

    @Test
    void inactiveAssignmentIsIgnored() {
        authenticate("viewer@x.test", "MEMBERS:VIEW");
        when(memberRepository.findByIdentifier("viewer@x.test"))
                .thenReturn(Optional.of(member(5L, 42L, 7L)));
        when(userChurchScopeRepository.findByUserId(42L)).thenReturn(List.of());
        com.mikkytrionze.churchmanagement.churchAdmin.domain.model.SubChurchAdminAssignment retired =
                com.mikkytrionze.churchmanagement.churchAdmin.domain.model.SubChurchAdminAssignment
                        .builder().assigneeUserId(42L).church(church(9L, "ACTIVE"))
                        .status(com.mikkytrionze.churchmanagement.churchAdmin.domain.model
                                .SubChurchAdminAssignment.Status.REMOVED)
                        .build();
        when(assignmentRepository.findByAssigneeUserIdAndStatus(eq(42L), any()))
                .thenReturn(List.of(retired));
        when(churchRepository.findIdsByParentChurchIdIn(Set.of(7L))).thenReturn(List.of());

        assertEquals(Set.of(7L), realSecurityUtils().getScopedChurchIds());
    }

    @Test
    void viewerWithoutChurchSeesNothing() {
        authenticate("viewer@x.test", "MEMBERS:VIEW");
        Member churchless = new Member();
        churchless.setId(5L);
        churchless.setUserId(42L);
        when(memberRepository.findByIdentifier("viewer@x.test")).thenReturn(Optional.of(churchless));
        when(userChurchScopeRepository.findByUserId(42L)).thenReturn(List.of());
        when(assignmentRepository.findByAssigneeUserIdAndStatus(eq(42L), any()))
                .thenReturn(List.of());

        assertTrue(realSecurityUtils().getScopedChurchIds().isEmpty());
    }

    @Test
    void hierarchyWalkSkipsNullChildIds() {
        authenticate("viewer@x.test", "MEMBERS:VIEW");
        when(memberRepository.findByIdentifier("viewer@x.test"))
                .thenReturn(Optional.of(member(5L, 42L, 7L)));
        when(userChurchScopeRepository.findByUserId(42L)).thenReturn(List.of());
        when(assignmentRepository.findByAssigneeUserIdAndStatus(eq(42L), any()))
                .thenReturn(List.of());
        java.util.List<Long> children = new java.util.ArrayList<>();
        children.add(null);
        children.add(8L);
        when(churchRepository.findIdsByParentChurchIdIn(Set.of(7L))).thenReturn(children);
        when(churchRepository.findIdsByParentChurchIdIn(Set.of(8L))).thenReturn(List.of());

        assertEquals(Set.of(7L, 8L), realSecurityUtils().getScopedChurchIds());
    }

    // ---------------------------------------------------------------------------------
    // Round 2: remaining fail-closed sides — MemberVerificationService
    // ---------------------------------------------------------------------------------

    private Map<String, Object> winnerRow(String target, String current) {
        Map<String, Object> row = new java.util.LinkedHashMap<>();
        row.put("actor_id", 901L);
        row.put("subject_member_id", 301L);
        row.put("church_id", 1L);
        row.put("prior_status", current);
        row.put("new_status", target);
        row.put("reason_text", "{\"reasons\":[],\"correctionSteps\":[]}");
        row.put("event_at", Timestamp.valueOf(LocalDateTime.now().withSecond(0).withNano(0)));
        return row;
    }

    @Test
    void staleApproveReplayFallsThroughToTransitionCheck() {
        adminAuth();
        when(memberRepository.findById(301L)).thenReturn(Optional.of(churchMember(301L, 1L)));
        lenient().when(securityUtils.getCurrentMemberOrNull()).thenReturn(null);
        when(verificationStatusRepository.findById(301L))
                .thenReturn(Optional.of(row(301L, MemberVerificationStatus.REJECTED)));
        stubReplayLookup(List.of(winnerRow(MemberVerificationStatus.VERIFIED,
                MemberVerificationStatus.PENDING_VERIFICATION)), List.of());

        var thrown = assertThrows(
                MemberVerificationService.VerificationTransitionException.class,
                () -> verificationService().approve(301L, 1L, null, "stale-key"));
        assertEquals(MemberVerificationStatus.REJECTED, thrown.getCurrentStatus());
    }

    @Test
    void staleRejectReplayFallsThroughToTransitionCheck() {
        adminAuth();
        when(memberRepository.findById(301L)).thenReturn(Optional.of(churchMember(301L, 1L)));
        lenient().when(securityUtils.getCurrentMemberOrNull()).thenReturn(null);
        when(verificationStatusRepository.findById(301L))
                .thenReturn(Optional.of(row(301L, MemberVerificationStatus.VERIFIED)));
        stubReplayLookup(List.of(winnerRow(MemberVerificationStatus.REJECTED,
                MemberVerificationStatus.PENDING_VERIFICATION)), List.of());

        var thrown = assertThrows(
                MemberVerificationService.VerificationTransitionException.class,
                () -> verificationService().reject(301L, 1L, List.of("x"), List.of(), "stale-key"));
        assertEquals(MemberVerificationStatus.VERIFIED, thrown.getCurrentStatus());
    }

    @Test
    void staleResubmitReplayProceedsAsFreshAttempt() {
        when(memberRepository.findById(301L)).thenReturn(Optional.of(churchMember(301L, 1L)));
        when(verificationStatusRepository.findById(301L))
                .thenReturn(Optional.of(row(301L, MemberVerificationStatus.REJECTED)));
        stubReplayLookup(List.of(winnerRow(MemberVerificationStatus.PENDING_VERIFICATION,
                MemberVerificationStatus.REJECTED)), List.of());
        when(memberProfileService.submitProfile(any())).thenReturn(Map.of("profileId", 9L));
        stubAuditInsert(58L);

        Map<String, Object> result =
                verificationService().resubmit(301L, Map.of(), null, "stale-key");

        assertEquals(MemberVerificationStatus.PENDING_VERIFICATION, result.get("newStatus"));
    }

    @Test
    void churchIdOnlyMissingIsReported() {
        adminAuth();

        var fields = assertThrows(
                MemberVerificationService.VerificationValidationException.class,
                () -> verificationService().approve(5L, null, null, "k")).getFields();

        assertEquals(Set.of("churchId"), fields.keySet());
    }

    @Test
    void nullAuthorityGrantsAreIgnored() {
        org.springframework.security.core.GrantedAuthority nullGrant = () -> null;
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken("plain", null,
                        List.of(nullGrant,
                                new SimpleGrantedAuthority("ROLE_USER"))));

        assertThrows(MemberVerificationService.VerificationAdminOnlyException.class,
                () -> verificationService().approve(1L, 1L, null, "k"));
    }

    @Test
    void callerInScopeProceedsToTransition() {
        adminAuth();
        when(memberRepository.findById(301L)).thenReturn(Optional.of(churchMember(301L, 1L)));
        when(securityUtils.getCurrentMemberOrNull()).thenReturn(churchMember(77L, 1L));
        when(securityUtils.hasChurchScope(1L, true)).thenReturn(true);
        when(verificationStatusRepository.findById(301L))
                .thenAnswer(inv -> Optional.of(row(301L, MemberVerificationStatus.PENDING_VERIFICATION)));
        stubReplayLookup(List.of(), List.of());
        stubAuditInsert(59L);

        Map<String, Object> result = verificationService().approve(301L, 1L, null, "k-scope");

        assertEquals(MemberVerificationStatus.VERIFIED, result.get("newStatus"));
    }

    @Test
    void approveWithoutKeySkipsReplayLookup() {
        adminAuth();
        when(memberRepository.findById(301L)).thenReturn(Optional.of(churchMember(301L, 1L)));
        lenient().when(securityUtils.getCurrentMemberOrNull()).thenReturn(null);
        java.util.concurrent.atomic.AtomicInteger calls = new java.util.concurrent.atomic.AtomicInteger();
        when(verificationStatusRepository.findById(301L)).thenAnswer(inv -> {
            if (calls.getAndIncrement() == 0) {
                return Optional.of(row(301L, MemberVerificationStatus.PENDING_VERIFICATION));
            }
            return Optional.empty();
        });
        stubAuditInsert(60L);

        Map<String, Object> result = verificationService().approve(301L, 1L, "keyless", null);

        assertEquals(MemberVerificationStatus.VERIFIED, result.get("newStatus"));
        assertEquals("keyless", result.get("note"));
        verify(jdbcTemplate, never()).queryForList(anyString(), anyLong(), anyString(),
                anyString(), anyString(), anyString());
    }

    @Test
    void rejectReplayRebuildsGarbageEnvelope() {
        adminAuth();
        when(memberRepository.findById(301L)).thenReturn(Optional.of(churchMember(301L, 1L)));
        lenient().when(securityUtils.getCurrentMemberOrNull()).thenReturn(null);
        when(verificationStatusRepository.findById(301L))
                .thenReturn(Optional.of(row(301L, MemberVerificationStatus.REJECTED)));
        Map<String, Object> stored = winnerRow(MemberVerificationStatus.REJECTED,
                MemberVerificationStatus.PENDING_VERIFICATION);
        stored.put("reason_text", "not json at all");
        stubReplayLookup(List.of(stored), List.of());

        Map<String, Object> replay = verificationService()
                .reject(301L, 1L, List.of("other"), List.of(), "k");

        assertEquals(List.of(), replay.get("reasons"));
        assertEquals(901L, replay.get("actor"));
    }

    @Test
    void envelopeNullValuesAreSkipped() {
        adminAuth();
        when(memberRepository.findById(301L)).thenReturn(Optional.of(churchMember(301L, 1L)));
        lenient().when(securityUtils.getCurrentMemberOrNull()).thenReturn(null);
        when(verificationStatusRepository.findById(301L))
                .thenReturn(Optional.of(row(301L, MemberVerificationStatus.VERIFIED)));
        Map<String, Object> stored = winnerRow(MemberVerificationStatus.VERIFIED,
                MemberVerificationStatus.PENDING_VERIFICATION);
        stored.put("reason_text",
                "{\"reasons\":null,\"correctionSteps\":[],\"note\":null}");
        stubReplayLookup(List.of(stored), List.of());

        Map<String, Object> replay = verificationService().approve(301L, 1L, null, "k");

        assertFalse(replay.containsKey("note"));
        assertNull(replay.get("correctionSteps"));
    }

    @Test
    void stringIdsInReplayCoerceToNull() {
        adminAuth();
        when(memberRepository.findById(301L)).thenReturn(Optional.of(churchMember(301L, 1L)));
        lenient().when(securityUtils.getCurrentMemberOrNull()).thenReturn(null);
        when(verificationStatusRepository.findById(301L))
                .thenReturn(Optional.of(row(301L, MemberVerificationStatus.VERIFIED)));
        Map<String, Object> stored = winnerRow(MemberVerificationStatus.VERIFIED,
                MemberVerificationStatus.PENDING_VERIFICATION);
        stored.put("actor_id", "not-a-number");
        stored.put("subject_member_id", "301");
        stored.put("church_id", "1");
        stubReplayLookup(List.of(stored), List.of());

        Map<String, Object> replay = verificationService().approve(301L, 1L, null, "k");

        assertNull(replay.get("memberId"));
        assertNull(replay.get("actor"));
    }

    @Test
    void resubmitReplayWithoutProfileCarriesNulls() {
        when(verificationStatusRepository.findById(301L))
                .thenReturn(Optional.of(row(301L, MemberVerificationStatus.PENDING_VERIFICATION)));
        Map<String, Object> stored = winnerRow(MemberVerificationStatus.PENDING_VERIFICATION,
                MemberVerificationStatus.REJECTED);
        stored.put("reason_text", "{}");
        stored.put("event_at", null);
        stubReplayLookup(List.of(stored), List.of());

        Map<String, Object> replay = verificationService().resubmit(301L, Map.of(), null, "k");

        assertEquals(MemberVerificationStatus.PENDING_VERIFICATION, replay.get("newStatus"));
        assertNull(replay.get("submitTime"));
        assertNull(replay.get("profileId"));
    }

    @Test
    void subjectNotFoundCarriesMemberId() {
        var thrown = new MemberVerificationService.VerificationSubjectNotFoundException(99L);

        assertEquals(99L, thrown.getMemberId());
    }

    // ---------------------------------------------------------------------------------
    // Round 2: remaining fail-closed sides — MemberServiceImpl
    // ---------------------------------------------------------------------------------

    @Test
    void dispatchAfterCommitRunsAfterCommitWhenActive() {
        Member target = member(3L, 11L, 7L);
        target.setTel("08030000000");
        when(memberRepository.findById(3L)).thenReturn(Optional.of(target));
        when(securityUtils.hasChurchScope(7L, true)).thenReturn(true);
        when(deaconRepository.findByMemberId(3L)).thenReturn(Optional.empty());
        when(elderRepository.findByMemberId(3L)).thenReturn(Optional.empty());
        when(memberRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        when(memberEventOutbox.enqueueMemberDeleted(eq(3L), eq(11L), any()))
                .thenReturn(new MemberEventOutbox.Enqueued(9L, "evt-9"));
        doThrow(new RuntimeException("broker down")).when(memberEventOutbox).dispatch(9L);
        org.springframework.transaction.support.TransactionSynchronizationManager
                .initSynchronization();
        try {
            assertDoesNotThrow(() -> memberService().deleteMember(3L));
            // The broker call must not run inside the member transaction.
            verify(memberEventOutbox, never()).dispatch(anyLong());
            for (var sync : org.springframework.transaction.support
                    .TransactionSynchronizationManager.getSynchronizations()) {
                sync.afterCommit();
            }
            verify(memberEventOutbox).dispatch(9L);
        } finally {
            org.springframework.transaction.support.TransactionSynchronizationManager
                    .clearSynchronization();
        }
    }

    private com.mikkytrionze.churchmanagement.member.api.request.MemberRequest saveRequest(
            boolean baptised) {
        var request = mock(com.mikkytrionze.churchmanagement.member.api.request.MemberRequest.class);
        lenient().when(request.getChurchId()).thenReturn(7L);
        lenient().when(request.getIsBaptised()).thenReturn(baptised);
        lenient().when(request.getTel()).thenReturn("08030000000");
        lenient().when(request.getEmailAddress()).thenReturn("a@x.test");
        lenient().when(request.getFirstName()).thenReturn("Ada");
        lenient().when(request.getLastName()).thenReturn("Obi");
        lenient().when(request.getMiddleName()).thenReturn("N");
        lenient().when(request.getAddress()).thenReturn("1 Way");
        lenient().when(request.getGender()).thenReturn("MALE");
        lenient().when(request.getSerialNumber()).thenReturn(5);
        lenient().when(request.getDateOfBaptism()).thenReturn(java.time.LocalDate.now().minusDays(1));
        lenient().when(request.getWorshipCenter()).thenReturn("Chapel");
        lenient().when(request.getBibleVerse()).thenReturn("Ps 23");
        lenient().when(request.getBaptisedBy()).thenReturn("Pastor");
        lenient().when(request.getRemark()).thenReturn("ok");
        return request;
    }

    private void stubCanonicalCounts(int telCount, int emailCount) {
        lenient().when(memberRepository.existsByTel(anyString())).thenReturn(false);
        lenient().doAnswer(inv -> {
            String sql = inv.getArgument(0);
            return sql.contains("canonical_email") ? emailCount : telCount;
        }).when(jdbcTemplate).queryForObject(anyString(), eq(Integer.class), any());
    }

    private void stubSaveMemberWrites(long id) {
        lenient().when(churchRepository.findById(7L)).thenReturn(Optional.of(church(7L, "ACTIVE")));
        lenient().when(phoneNumberNormalizer.normalize("08030000000")).thenReturn("08030000000");
        stubCanonicalCounts(0, 0);
        lenient().when(memberRepository.saveAndFlush(any())).thenAnswer(inv -> {
            Member persisted = inv.getArgument(0);
            persisted.setId(id);
            return persisted;
        });
        lenient().when(baptismRecordService.save(any())).thenAnswer(inv -> inv.getArgument(0));
        lenient().when(memberEventOutbox.enqueueMemberCreated(eq(id), eq("08030000000"), anyList()))
                .thenReturn(new MemberEventOutbox.Enqueued(21L, "evt-21"));
        lenient().when(transactionManager.getTransaction(any()))
                .thenReturn(mock(org.springframework.transaction.TransactionStatus.class));
    }

    @Test
    void saveMemberRejectsBlankIdentity() {
        var request = saveRequest(false);
        when(request.getTel()).thenReturn("   ");
        when(request.getEmailAddress()).thenReturn(" ");

        MemberContactValidator.ValidationException thrown = assertThrows(
                MemberContactValidator.ValidationException.class,
                () -> memberService().saveMember(request));

        assertEquals("MEMBER_PHONE_REQUIRED", thrown.getFieldErrors().get("tel"));
        verify(memberRepository, never()).saveAndFlush(any());
    }

    @Test
    void saveMemberRejectsTakenEmailBeforeWrite() {
        var request = saveRequest(false);
        when(churchRepository.findById(7L)).thenReturn(Optional.of(church(7L, "ACTIVE")));
        when(phoneNumberNormalizer.normalize("08030000000")).thenReturn("08030000000");
        stubCanonicalCounts(0, 1);

        ConflictException thrown = assertThrows(ConflictException.class,
                () -> memberService().saveMember(request));
        assertEquals("MEMBER_EMAIL_CONFLICT", thrown.getCode());
        verify(memberRepository, never()).saveAndFlush(any());
    }

    @Test
    void saveMemberProvisionsAndPublishes() {
        stubSaveMemberWrites(77L);
        var issued = new com.mikkytrionze.churchmanagement.member.infrastructure.credentials
                .CredentialProvisioningClient.ProvisionResult("ISSUED", "08030000000", "tmp",
                        java.time.Instant.now(), false, null);
        when(credentialProvisioningClient.provision(eq(77L), eq("08030000000"), anyList()))
                .thenReturn(issued);

        var response = memberService().saveMember(saveRequest(true));

        assertEquals("ISSUED", response.getCredentialStatus());
        assertNotNull(response.getCredential());
        verify(memberEventOutbox).dispatch(21L);
        verify(baptismRecordService).save(any());
    }

    @Test
    void saveMemberCancelsLinkOnOwnershipChallenge() {
        stubSaveMemberWrites(77L);
        var pending = new com.mikkytrionze.churchmanagement.member.infrastructure.credentials
                .CredentialProvisioningClient.ProvisionResult("PENDING", null, null, null,
                        false, "ACCOUNT_LINK_REQUIRES_VERIFICATION");
        when(credentialProvisioningClient.provision(eq(77L), eq("08030000000"), anyList()))
                .thenReturn(pending);

        ConflictException thrown = assertThrows(ConflictException.class,
                () -> memberService().saveMember(saveRequest(false)));
        assertEquals("ACCOUNT_LINK_REQUIRES_VERIFICATION", thrown.getCode());
        verify(memberEventOutbox).cancel(21L, "ACCOUNT_LINK_REQUIRES_VERIFICATION");
        verify(memberEventOutbox, never()).dispatch(anyLong());
    }

    @Test
    void saveMemberReportsFailedCredential() {
        stubSaveMemberWrites(77L);
        var failed = com.mikkytrionze.churchmanagement.member.infrastructure.credentials
                .CredentialProvisioningClient.ProvisionResult.failed("PROVIDER_DOWN");
        when(credentialProvisioningClient.provision(eq(77L), eq("08030000000"), anyList()))
                .thenReturn(failed);

        var response = memberService().saveMember(saveRequest(false));

        assertEquals("FAILED", response.getCredentialStatus());
        assertNull(response.getCredential());
        assertNotNull(response.getCredentialError());
    }

    @Test
    void saveMemberWithoutTemporaryPasswordIssuesNoCredential() {
        stubSaveMemberWrites(77L);
        var issued = new com.mikkytrionze.churchmanagement.member.infrastructure.credentials
                .CredentialProvisioningClient.ProvisionResult("ISSUED", "08030000000", null,
                        java.time.Instant.now(), false, null);
        when(credentialProvisioningClient.provision(eq(77L), eq("08030000000"), anyList()))
                .thenReturn(issued);

        var response = memberService().saveMember(saveRequest(false));

        assertEquals("ISSUED", response.getCredentialStatus());
        assertNull(response.getCredential());
    }

    @Test
    void createGuestGuardsChurchStateAndContact() {
        when(tierScopeResolver.currentActor(7L)).thenReturn(ACTOR);

        when(churchRepository.findById(7L)).thenReturn(Optional.of(church(7L, "INACTIVE")));
        assertThrows(TierDenialProblem.class,
                () -> memberService().createGuest(7L, "08030000000", "Ada", "Obi"));
        verify(tierAuditEmitter).recordBlocked(ACTOR, 7L, null, "GUEST_CREATE_DENIED");

        when(churchRepository.findById(7L)).thenReturn(Optional.of(church(7L, "ACTIVE")));
        MemberContactValidator.ValidationException blankTel = assertThrows(
                MemberContactValidator.ValidationException.class,
                () -> memberService().createGuest(7L, "  ", "Ada", "Obi"));
        assertEquals(Map.of("tel", "MEMBER_PHONE_REQUIRED"), blankTel.getFieldErrors());
        when(phoneNumberNormalizer.normalize("08030000000")).thenReturn("08030000000");
        when(memberRepository.existsByTel("08030000000")).thenReturn(true);
        assertThrows(ConflictException.class,
                () -> memberService().createGuest(7L, "08030000000", "Ada", "Obi"));
        verify(tierAuditEmitter, times(1)).recordBlocked(any(), any(), any(), any());
    }

    @Test
    void retryCredentialRequiresExistingMember() {
        when(memberRepository.findWithChurchById(9L)).thenReturn(Optional.empty());

        assertThrows(ResourceNotFoundException.class, () -> memberService().retryCredential(9L));
        verifyNoInteractions(credentialProvisioningClient);
    }

    @Test
    void retryCredentialPropagatesScopeDenial() {
        when(memberRepository.findWithChurchById(1L)).thenReturn(Optional.of(credentialedMember()));
        doThrow(new AccessDeniedException("Church scope denied"))
                .when(securityUtils).assertChurchScope(7L);

        assertThrows(AccessDeniedException.class, () -> memberService().retryCredential(1L));
        verifyNoInteractions(credentialProvisioningClient);
    }

    @Test
    void findMemberByIdDelegatesToScopedLookup() {
        Member target = member(3L, 11L, 7L);
        when(memberRepository.findById(3L)).thenReturn(Optional.of(target));

        assertSame(target, memberService().findMemberById(3L));
        assertThrows(IllegalArgumentException.class, () -> memberService().findMemberById(null));
    }

    @Test
    void getByIdAuditsChurchlessRow() {
        Member churchless = member(3L, 11L, null);
        when(memberRepository.findById(3L)).thenReturn(Optional.of(churchless));

        assertThrows(ResourceNotFoundException.class, () -> memberService().getById(3L));
        verify(denialAuditService).recordDenied(eq("MEMBER_READ"), eq("MEMBER"), eq("3"),
                eq("MEMBER_OUTSIDE_SCOPE"));
    }

    private com.mikkytrionze.churchmanagement.member.api.request.UpdateMemberRequest updateRequest(
            Long churchId, boolean baptised) {
        var request = mock(
                com.mikkytrionze.churchmanagement.member.api.request.UpdateMemberRequest.class);
        lenient().when(request.getIsBaptised()).thenReturn(baptised);
        lenient().when(request.getGender()).thenReturn("MALE");
        lenient().when(request.getFirstName()).thenReturn("Ada");
        lenient().when(request.getLastName()).thenReturn("Obi");
        lenient().when(request.getMiddleName()).thenReturn("N");
        lenient().when(request.getAddress()).thenReturn("1 Way");
        lenient().when(request.getChurchId()).thenReturn(churchId);
        return request;
    }

    @Test
    void updateMemberAppliesFieldChanges() {
        Member saved = member(3L, 11L, 7L);
        saved.setTel("08030000000");
        when(memberRepository.findById(3L)).thenReturn(Optional.of(saved));
        when(securityUtils.hasChurchScope(7L, true)).thenReturn(true);
        when(memberRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        var response = memberService().updateMember(3L, updateRequest(null, false));

        assertEquals(3L, response.getId());
        verify(denialAuditService, never()).recordDenied(any(), any(), any(), any());
    }

    @Test
    void updateMemberMovesChurchAndSyncsRoles() {
        Member saved = member(3L, 11L, 7L);
        saved.setTel("08030000000");
        when(memberRepository.findById(3L)).thenReturn(Optional.of(saved));
        when(securityUtils.hasChurchScope(7L, true)).thenReturn(true);
        when(churchRepository.findById(9L)).thenReturn(Optional.of(church(9L, "ACTIVE")));
        var deacon = mock(com.mikkytrionze.churchmanagement.deacon.domain.model.Deacon.class);
        when(deaconRepository.findByMemberId(3L)).thenReturn(Optional.of(deacon));
        when(elderRepository.findByMemberId(3L)).thenReturn(Optional.empty());
        when(memberRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        memberService().updateMember(3L, updateRequest(9L, false));

        verify(deacon).setChurch(any());
        verify(deaconRepository).save(deacon);
        verify(elderRepository, never()).save(any());
    }

    @Test
    void affiliationOrderingIgnoresNullChurches() {
        when(securityUtils.isSuperAdmin()).thenReturn(false);
        when(securityUtils.getScopedChurchIds()).thenReturn(Set.of(9L, 5L));
        com.mikkytrionze.churchmanagement.churchAdmin.domain.model.SubChurchAdminAssignment nullAssignment =
                com.mikkytrionze.churchmanagement.churchAdmin.domain.model.SubChurchAdminAssignment
                        .builder().assigneeUserId(5L).church(null)
                        .status(com.mikkytrionze.churchmanagement.churchAdmin.domain.model
                                .SubChurchAdminAssignment.Status.ACTIVE)
                        .build();
        com.mikkytrionze.churchmanagement.churchAdmin.domain.model.SubChurchAdminAssignment active =
                com.mikkytrionze.churchmanagement.churchAdmin.domain.model.SubChurchAdminAssignment
                        .builder().assigneeUserId(5L).church(church(9L, "ACTIVE"))
                        .status(com.mikkytrionze.churchmanagement.churchAdmin.domain.model
                                .SubChurchAdminAssignment.Status.ACTIVE)
                        .build();
        when(assignmentRepository.findByAssigneeUserIdAndStatus(eq(5L), any()))
                .thenReturn(List.of(nullAssignment, active));
        com.mikkytrionze.churchmanagement.church.domain.model.UserChurchScope nullScope =
                com.mikkytrionze.churchmanagement.church.domain.model.UserChurchScope
                        .builder().userId(5L).church(null).build();
        com.mikkytrionze.churchmanagement.church.domain.model.UserChurchScope validScope =
                com.mikkytrionze.churchmanagement.church.domain.model.UserChurchScope
                        .builder().userId(5L).church(church(5L, "ACTIVE")).build();
        when(userChurchScopeRepository.findByUserId(5L)).thenReturn(List.of(nullScope, validScope));
        when(churchRepository.findById(9L)).thenReturn(Optional.of(church(9L, "ACTIVE")));
        var identity = new com.mikkytrionze.churchmanagement.member.infrastructure.directory
                .IdentityDirectoryClient.DirectoryIdentity(5L, "op", "Op Full", "op@x.test", "080");
        when(identityDirectoryClient.find(5L)).thenReturn(Optional.of(identity));

        var response = memberService().getDirectoryByUser(5L);

        assertEquals(9L, response.getChurch().getId());
    }

    @Test
    void conflictHintMatchesLegacyTelForms() {
        for (String detail : List.of("key `members(tel`", "key members (tel", "key `tel`",
                "key 'tel'")) {
            assertEquals("phone", MemberServiceImpl.createConflictHint(violation(detail)),
                    detail);
        }
    }

    // ---------------------------------------------------------------------------------
    // Round 3: remaining fail-closed sides — SecurityUtils
    // ---------------------------------------------------------------------------------

    @Test
    void bareSuperAdminAuthorityIsRecognized() {
        authenticate("root", "SUPER_ADMIN");

        assertTrue(realSecurityUtils().isSuperAdmin());
        assertFalse(realSecurityUtils().isManagementViewer());
    }

    @Test
    void bareChurchAdminAuthorityIsViewer() {
        authenticate("admin", "CHURCH_ADMIN");

        assertTrue(realSecurityUtils().isManagementViewer());
    }

    @Test
    void currentMemberUidFallbackMissReturnsNull() {
        authenticate("member@x.test");
        when(memberRepository.findByIdentifier("member@x.test")).thenReturn(Optional.empty());
        var auth = new UsernamePasswordAuthenticationToken("member@x.test", null, List.of());
        auth.setDetails(Map.of("uid", 42L));
        SecurityContextHolder.getContext().setAuthentication(auth);
        when(memberRepository.findByUserId(42L)).thenReturn(Optional.empty());

        assertNull(realSecurityUtils().getCurrentMemberOrNull());
    }

    @Test
    void nonNumericUidValueResolvesToNull() {
        var auth = new UsernamePasswordAuthenticationToken("u", null, List.of());
        auth.setDetails(Map.of("uid", "12x"));
        SecurityContextHolder.getContext().setAuthentication(auth);

        assertNull(realSecurityUtils().getCurrentUidOrNull());
    }

    @Test
    void memberWithoutUserIdHasNoScope() {
        authenticate("member@x.test");
        when(memberRepository.findByIdentifier("member@x.test"))
                .thenReturn(Optional.of(member(5L, null, 7L)));

        assertFalse(realSecurityUtils().hasChurchScope(7L));
        verifyNoInteractions(userChurchScopeRepository);
    }

    @Test
    void viewerWithoutMemberRowSeesNothing() {
        authenticate("viewer@x.test", "MEMBERS:VIEW");
        when(memberRepository.findByIdentifier("viewer@x.test")).thenReturn(Optional.empty());
        lenient().when(userChurchScopeRepository.findByUserId(any())).thenReturn(List.of());
        lenient().when(assignmentRepository.findByAssigneeUserIdAndStatus(any(), any()))
                .thenReturn(List.of());

        assertTrue(realSecurityUtils().getScopedChurchIds().isEmpty());
    }

    @Test
    void descendantDuplicatesAreWalkedOnce() {
        authenticate("viewer@x.test", "MEMBERS:VIEW");
        when(memberRepository.findByIdentifier("viewer@x.test"))
                .thenReturn(Optional.of(member(5L, 42L, 7L)));
        when(userChurchScopeRepository.findByUserId(42L)).thenReturn(List.of());
        when(assignmentRepository.findByAssigneeUserIdAndStatus(eq(42L), any()))
                .thenReturn(List.of());
        when(churchRepository.findIdsByParentChurchIdIn(Set.of(7L))).thenReturn(List.of(8L, 8L));
        when(churchRepository.findIdsByParentChurchIdIn(Set.of(8L))).thenReturn(List.of());

        assertEquals(Set.of(7L, 8L), realSecurityUtils().getScopedChurchIds());
    }

    @Test
    void multiLevelDescendantsAreWalked() {
        authenticate("viewer@x.test", "MEMBERS:VIEW");
        when(memberRepository.findByIdentifier("viewer@x.test"))
                .thenReturn(Optional.of(member(5L, 42L, 7L)));
        when(userChurchScopeRepository.findByUserId(42L)).thenReturn(List.of());
        when(assignmentRepository.findByAssigneeUserIdAndStatus(eq(42L), any()))
                .thenReturn(List.of());
        when(churchRepository.findIdsByParentChurchIdIn(Set.of(7L))).thenReturn(List.of(8L));
        when(churchRepository.findIdsByParentChurchIdIn(Set.of(8L))).thenReturn(List.of(10L));
        when(churchRepository.findIdsByParentChurchIdIn(Set.of(10L))).thenReturn(List.of());

        assertEquals(Set.of(7L, 8L, 10L), realSecurityUtils().getScopedChurchIds());
    }

    @Test
    void hierarchyCycleTerminatesDenied() {
        Church eight = church(8L, "ACTIVE");
        Church nine = church(9L, "ACTIVE");
        eight.setParentChurch(nine);
        nine.setParentChurch(eight);
        com.mikkytrionze.churchmanagement.church.domain.model.UserChurchScope scope =
                com.mikkytrionze.churchmanagement.church.domain.model.UserChurchScope
                        .builder().userId(42L).church(church(7L, "ACTIVE")).build();
        when(userChurchScopeRepository.findByUserId(42L)).thenReturn(List.of(scope));
        when(assignmentRepository.findByAssigneeUserIdAndStatus(eq(42L), any()))
                .thenReturn(List.of());
        when(churchRepository.findById(9L)).thenReturn(Optional.of(nine));
        when(churchRepository.findById(8L)).thenReturn(Optional.of(eight));

        assertFalse(realSecurityUtils().isWithinAdministeredHierarchy(42L, 9L));
    }

    @Test
    void hierarchyStopsAtTopLevelChurch() {
        com.mikkytrionze.churchmanagement.church.domain.model.UserChurchScope scope =
                com.mikkytrionze.churchmanagement.church.domain.model.UserChurchScope
                        .builder().userId(42L).church(church(7L, "ACTIVE")).build();
        when(userChurchScopeRepository.findByUserId(42L)).thenReturn(List.of(scope));
        when(assignmentRepository.findByAssigneeUserIdAndStatus(eq(42L), any()))
                .thenReturn(List.of());
        when(churchRepository.findById(9L)).thenReturn(Optional.of(church(9L, "ACTIVE")));

        assertFalse(realSecurityUtils().isWithinAdministeredHierarchy(42L, 9L));
    }

    @Test
    void subChurchTargetMissingRowDeniesAfterExplicitScope() {
        authenticate("member@x.test");
        when(memberRepository.findByIdentifier("member@x.test"))
                .thenReturn(Optional.of(member(5L, 42L, 7L)));
        when(userChurchScopeRepository.existsByUserIdAndChurchId(42L, 9L)).thenReturn(true);
        when(churchRepository.findById(9L)).thenReturn(Optional.empty());

        assertFalse(realSecurityUtils().canManageSubChurchTarget(9L));
    }

    @Test
    void hierarchyHitGrantsSubChurchTarget() {
        authenticate("member@x.test");
        when(memberRepository.findByIdentifier("member@x.test"))
                .thenReturn(Optional.of(member(5L, 42L, 5L)));
        when(userChurchScopeRepository.existsByUserIdAndChurchId(42L, 9L)).thenReturn(false);
        when(assignmentRepository.findByAssigneeUserIdAndStatus(eq(42L), any()))
                .thenReturn(List.of());
        com.mikkytrionze.churchmanagement.church.domain.model.UserChurchScope scope =
                com.mikkytrionze.churchmanagement.church.domain.model.UserChurchScope
                        .builder().userId(42L).church(church(5L, "ACTIVE")).build();
        when(userChurchScopeRepository.findByUserId(42L)).thenReturn(List.of(scope));
        Church seven = church(7L, "ACTIVE");
        seven.setParentChurch(church(5L, "ACTIVE"));
        Church nine = church(9L, "ACTIVE");
        nine.setParentChurch(seven);
        when(churchRepository.findById(9L)).thenReturn(Optional.of(nine));
        when(churchRepository.findById(7L)).thenReturn(Optional.of(seven));

        assertTrue(realSecurityUtils().canManageSubChurchTarget(9L));
    }

    @Test
    void nullAuthSeesEmptyScope() {
        SecurityContextHolder.clearContext();

        assertTrue(realSecurityUtils().getScopedChurchIds().isEmpty());
    }

    @Test
    void scopeWithNullChurchIdIsSkipped() {
        authenticate("viewer@x.test", "MEMBERS:VIEW");
        when(memberRepository.findByIdentifier("viewer@x.test"))
                .thenReturn(Optional.of(member(5L, 42L, 7L)));
        com.mikkytrionze.churchmanagement.church.domain.model.UserChurchScope nullId =
                com.mikkytrionze.churchmanagement.church.domain.model.UserChurchScope
                        .builder().userId(42L).church(new Church()).build();
        when(userChurchScopeRepository.findByUserId(42L)).thenReturn(List.of(nullId));
        when(assignmentRepository.findByAssigneeUserIdAndStatus(eq(42L), any()))
                .thenReturn(List.of());
        when(churchRepository.findIdsByParentChurchIdIn(Set.of(7L))).thenReturn(List.of());

        assertEquals(Set.of(7L), realSecurityUtils().getScopedChurchIds());
    }

    @Test
    void nullAssignmentsAreFiltered() {
        authenticate("viewer@x.test", "MEMBERS:VIEW");
        when(memberRepository.findByIdentifier("viewer@x.test"))
                .thenReturn(Optional.of(member(5L, 42L, 7L)));
        when(userChurchScopeRepository.findByUserId(42L)).thenReturn(List.of());
        com.mikkytrionze.churchmanagement.churchAdmin.domain.model.SubChurchAdminAssignment active =
                com.mikkytrionze.churchmanagement.churchAdmin.domain.model.SubChurchAdminAssignment
                        .builder().assigneeUserId(42L).church(church(9L, "ACTIVE"))
                        .status(com.mikkytrionze.churchmanagement.churchAdmin.domain.model
                                .SubChurchAdminAssignment.Status.ACTIVE)
                        .build();
        java.util.List<com.mikkytrionze.churchmanagement.churchAdmin.domain.model
                .SubChurchAdminAssignment> assignments = new java.util.ArrayList<>();
        assignments.add(null);
        assignments.add(active);
        when(assignmentRepository.findByAssigneeUserIdAndStatus(eq(42L), any()))
                .thenReturn(assignments);
        when(churchRepository.findIdsByParentChurchIdIn(Set.of(9L))).thenReturn(List.of());

        assertEquals(Set.of(9L), realSecurityUtils().getScopedChurchIds());
    }

    @Test
    void scopeAssertsThrowAndPass() {
        authenticate("outsider@x.test");
        when(memberRepository.findByIdentifier("outsider@x.test"))
                .thenReturn(Optional.of(member(5L, 42L, 7L)));
        when(userChurchScopeRepository.existsByUserIdAndChurchId(eq(42L), anyLong()))
                .thenReturn(false);
        when(assignmentRepository.findByAssigneeUserIdAndStatus(eq(42L), any()))
                .thenReturn(List.of());

        assertThrows(AccessDeniedException.class,
                () -> realSecurityUtils().assertCanManageParentForCreate(9L));
        assertThrows(AccessDeniedException.class,
                () -> realSecurityUtils().assertCanManageSubChurchTarget(9L));

        when(userChurchScopeRepository.existsByUserIdAndChurchId(42L, 7L)).thenReturn(true);
        assertDoesNotThrow(() -> realSecurityUtils().assertChurchScope(7L));
    }

    @Test
    void unknownCallerCannotCreateUnderParent() {
        authenticate("ghost@x.test");
        when(memberRepository.findByIdentifier("ghost@x.test")).thenReturn(Optional.empty());

        assertFalse(realSecurityUtils().canManageParentForCreate(9L));
    }

    @Test
    void loggedInUserWithUnknownUidDenies() {
        authenticate("member@x.test");
        when(memberRepository.findByIdentifier("member@x.test")).thenReturn(Optional.empty());
        var auth = new UsernamePasswordAuthenticationToken("member@x.test", null, List.of());
        auth.setDetails(Map.of("uid", 42L));
        SecurityContextHolder.getContext().setAuthentication(auth);
        when(memberRepository.findByUserId(42L)).thenReturn(Optional.empty());

        assertThrows(ResourceNotFoundException.class, () -> realSecurityUtils().getLoggedInUser());
    }

    @Test
    void activeAssignmentGrantsChurchScope() {
        authenticate("member@x.test");
        when(memberRepository.findByIdentifier("member@x.test"))
                .thenReturn(Optional.of(member(5L, 42L, 7L)));
        when(userChurchScopeRepository.existsByUserIdAndChurchId(42L, 7L)).thenReturn(false);
        com.mikkytrionze.churchmanagement.churchAdmin.domain.model.SubChurchAdminAssignment active =
                com.mikkytrionze.churchmanagement.churchAdmin.domain.model.SubChurchAdminAssignment
                        .builder().assigneeUserId(42L).church(church(7L, "ACTIVE"))
                        .status(com.mikkytrionze.churchmanagement.churchAdmin.domain.model
                                .SubChurchAdminAssignment.Status.ACTIVE)
                        .build();
        when(assignmentRepository.findByAssigneeUserIdAndStatus(eq(42L), any()))
                .thenReturn(List.of(active));

        assertTrue(realSecurityUtils().hasChurchScope(7L, false));
    }

    @Test
    void descendantScopeGrantsWithHierarchy() {
        authenticate("member@x.test");
        when(memberRepository.findByIdentifier("member@x.test"))
                .thenReturn(Optional.of(member(5L, 42L, 5L)));
        when(userChurchScopeRepository.existsByUserIdAndChurchId(42L, 9L)).thenReturn(false);
        when(assignmentRepository.findByAssigneeUserIdAndStatus(eq(42L), any()))
                .thenReturn(List.of());
        com.mikkytrionze.churchmanagement.church.domain.model.UserChurchScope scope =
                com.mikkytrionze.churchmanagement.church.domain.model.UserChurchScope
                        .builder().userId(42L).church(church(7L, "ACTIVE")).build();
        when(userChurchScopeRepository.findByUserId(42L)).thenReturn(List.of(scope));
        Church nine = church(9L, "ACTIVE");
        nine.setParentChurch(church(7L, "ACTIVE"));
        when(churchRepository.findById(9L)).thenReturn(Optional.of(nine));

        assertTrue(realSecurityUtils().hasChurchScope(9L, true));
    }

    // ---------------------------------------------------------------------------------
    // Round 3: remaining fail-closed sides — MemberServiceImpl
    // ---------------------------------------------------------------------------------

    @Test
    void deleteMemberAuditsChurchlessRow() {
        Member churchless = member(3L, 11L, null);
        when(memberRepository.findById(3L)).thenReturn(Optional.of(churchless));

        assertThrows(ResourceNotFoundException.class, () -> memberService().deleteMember(3L));
        verify(denialAuditService).recordDenied(eq("MEMBER_DELETE"), eq("MEMBER"), eq("3"),
                eq("MEMBER_OUTSIDE_SCOPE"));
        verify(memberRepository, never()).save(any());
    }

    @Test
    void retryCredentialFallsBackToEmail() {
        Member target = member(1L, 11L, 7L);
        target.setTel("   ");
        target.setEmailAddress("A@X.TEST");
        target.setBaptised(false);
        when(memberRepository.findWithChurchById(1L)).thenReturn(Optional.of(target));
        when(phoneNumberNormalizer.normalize("   ")).thenReturn("");
        var issued = new com.mikkytrionze.churchmanagement.member.infrastructure.credentials
                .CredentialProvisioningClient.ProvisionResult("ISSUED", "a@x.test", "tmp",
                        java.time.Instant.now(), false, null);
        when(credentialProvisioningClient.provision(eq(1L), eq("a@x.test"), anyList()))
                .thenReturn(issued);

        memberService().retryCredential(1L);

        verify(credentialProvisioningClient).relink(1L, "a@x.test");
    }

    @Test
    void retryCredentialUsesPhoneWhenPresent() {
        Member target = member(1L, 11L, 7L);
        target.setTel("08030000000");
        target.setEmailAddress("a@x.test");
        target.setBaptised(true);
        when(memberRepository.findWithChurchById(1L)).thenReturn(Optional.of(target));
        when(phoneNumberNormalizer.normalize("08030000000")).thenReturn("08030000000");
        var issued = new com.mikkytrionze.churchmanagement.member.infrastructure.credentials
                .CredentialProvisioningClient.ProvisionResult("ISSUED", "08030000000", "tmp",
                        java.time.Instant.now(), false, null);
        when(credentialProvisioningClient.provision(eq(1L), eq("08030000000"), anyList()))
                .thenReturn(issued);

        memberService().retryCredential(1L);

        verify(credentialProvisioningClient).relink(1L, "08030000000");
    }

    @Test
    void retryCredentialWithNoContactUsesEmptyUsername() {
        Member target = member(1L, 11L, 7L);
        target.setTel(null);
        target.setEmailAddress(null);
        target.setBaptised(false);
        when(memberRepository.findWithChurchById(1L)).thenReturn(Optional.of(target));
        var pending = com.mikkytrionze.churchmanagement.member.infrastructure.credentials
                .CredentialProvisioningClient.ProvisionResult.pending("WAIT");
        when(credentialProvisioningClient.provision(eq(1L), eq(""), anyList())).thenReturn(pending);

        var response = memberService().retryCredential(1L);

        assertEquals("PENDING", response.credentialStatus());
    }

    @Test
    void saveMemberAllowsNullEmail() {
        stubSaveMemberWrites(77L);
        var request = saveRequest(false);
        lenient().when(request.getEmailAddress()).thenReturn(null);
        var issued = new com.mikkytrionze.churchmanagement.member.infrastructure.credentials
                .CredentialProvisioningClient.ProvisionResult("ISSUED", "08030000000", "tmp",
                        java.time.Instant.now(), false, null);
        when(credentialProvisioningClient.provision(eq(77L), eq("08030000000"), anyList()))
                .thenReturn(issued);

        var response = memberService().saveMember(request);

        assertEquals("ISSUED", response.getCredentialStatus());
        var captor = ArgumentCaptor.forClass(Member.class);
        verify(memberRepository).saveAndFlush(captor.capture());
        assertNull(captor.getValue().getEmailAddress());
    }

    @Test
    void saveMemberDefersPublishOnBrokerFailure() {
        stubSaveMemberWrites(77L);
        var issued = new com.mikkytrionze.churchmanagement.member.infrastructure.credentials
                .CredentialProvisioningClient.ProvisionResult("ISSUED", "08030000000", "tmp",
                        java.time.Instant.now(), false, null);
        when(credentialProvisioningClient.provision(eq(77L), eq("08030000000"), anyList()))
                .thenReturn(issued);
        doThrow(new RuntimeException("broker down")).when(memberEventOutbox).dispatch(21L);

        var response = memberService().saveMember(saveRequest(false));

        assertEquals("ISSUED", response.getCredentialStatus());
    }

    @Test
    void saveMemberReportsPendingCredential() {
        stubSaveMemberWrites(77L);
        var pending = com.mikkytrionze.churchmanagement.member.infrastructure.credentials
                .CredentialProvisioningClient.ProvisionResult.pending("WAIT");
        when(credentialProvisioningClient.provision(eq(77L), eq("08030000000"), anyList()))
                .thenReturn(pending);

        var response = memberService().saveMember(saveRequest(false));

        assertEquals("PENDING", response.getCredentialStatus());
        assertNull(response.getCredential());
        assertNull(response.getCredentialError());
    }

    @Test
    void saveMemberTreatsNullCountAsFree() {
        stubSaveMemberWrites(77L);
        lenient().doAnswer(inv -> null).when(jdbcTemplate)
                .queryForObject(anyString(), eq(Integer.class), any());
        var issued = new com.mikkytrionze.churchmanagement.member.infrastructure.credentials
                .CredentialProvisioningClient.ProvisionResult("ISSUED", "08030000000", "tmp",
                        java.time.Instant.now(), false, null);
        when(credentialProvisioningClient.provision(eq(77L), eq("08030000000"), anyList()))
                .thenReturn(issued);

        assertDoesNotThrow(() -> memberService().saveMember(saveRequest(false)));
    }

    @Test
    void createGuestRejectsNullTel() {
        when(tierScopeResolver.currentActor(7L)).thenReturn(ACTOR);
        when(churchRepository.findById(7L)).thenReturn(Optional.of(church(7L, "ACTIVE")));

        MemberContactValidator.ValidationException thrown = assertThrows(
                MemberContactValidator.ValidationException.class,
                () -> memberService().createGuest(7L, null, "Ada", "Obi"));
        assertEquals(Map.of("tel", "MEMBER_PHONE_REQUIRED"), thrown.getFieldErrors());
        verify(tierAuditEmitter, never()).recordBlocked(any(), any(), any(), any());
    }

    @Test
    void createGuestAttributesFlushRace() {
        when(tierScopeResolver.currentActor(7L)).thenReturn(ACTOR);
        when(churchRepository.findById(7L)).thenReturn(Optional.of(church(7L, "ACTIVE")));
        when(phoneNumberNormalizer.normalize("08030000000")).thenReturn("08030000000");
        when(memberRepository.existsByTel("08030000000")).thenReturn(false);
        lenient().when(transactionManager.getTransaction(any()))
                .thenReturn(mock(org.springframework.transaction.TransactionStatus.class));
        when(memberRepository.saveAndFlush(any()))
                .thenThrow(new DataIntegrityViolationException("uk_members_tel"));

        ConflictException thrown = assertThrows(ConflictException.class,
                () -> memberService().createGuest(7L, "08030000000", "Ada", "Obi"));
        assertEquals("MEMBER_PHONE_CONFLICT", thrown.getCode());
        verify(tierAuditEmitter, never()).recordBlocked(any(), any(), any(), any());
    }

    @Test
    void createGuestProvisionsAndResponds() {
        when(tierScopeResolver.currentActor(7L)).thenReturn(ACTOR);
        when(churchRepository.findById(7L)).thenReturn(Optional.of(church(7L, "ACTIVE")));
        when(phoneNumberNormalizer.normalize("08030000000")).thenReturn("08030000000");
        when(memberRepository.existsByTel("08030000000")).thenReturn(false);
        lenient().when(transactionManager.getTransaction(any()))
                .thenReturn(mock(org.springframework.transaction.TransactionStatus.class));
        when(memberRepository.saveAndFlush(any())).thenAnswer(inv -> {
            Member persisted = inv.getArgument(0);
            persisted.setId(78L);
            return persisted;
        });
        when(tierAuditEmitter.recordSuccess(eq("GUEST_CREATED"), eq(ACTOR), eq(7L), eq(78L),
                eq("NONE"), eq("GUEST")))
                .thenReturn(mock(com.mikkytrionze.churchmanagement.shared.audit
                        .MemberTierAuditPayload.class));
        when(memberEventOutbox.enqueueMemberCreated(eq(78L), eq("08030000000"), anyList()))
                .thenReturn(new MemberEventOutbox.Enqueued(22L, "evt-22"));
        var issued = new com.mikkytrionze.churchmanagement.member.infrastructure.credentials
                .CredentialProvisioningClient.ProvisionResult("ISSUED", "08030000000", "tmp",
                        java.time.Instant.now(), false, null);
        when(credentialProvisioningClient.provision(eq(78L), eq("08030000000"), anyList()))
                .thenReturn(issued);

        var response = memberService().createGuest(7L, "08030000000", "Ada", "Obi");

        assertEquals(MemberTier.GUEST.name(), response.getTier());
        assertEquals(0L, response.getTierVersion());
        assertNotNull(response.getCredential());
        verify(memberEventOutbox).dispatch(22L);
    }

    @Test
    void createGuestReportsFailedCredential() {
        when(tierScopeResolver.currentActor(7L)).thenReturn(ACTOR);
        when(churchRepository.findById(7L)).thenReturn(Optional.of(church(7L, "ACTIVE")));
        when(phoneNumberNormalizer.normalize("08030000000")).thenReturn("08030000000");
        when(memberRepository.existsByTel("08030000000")).thenReturn(false);
        lenient().when(transactionManager.getTransaction(any()))
                .thenReturn(mock(org.springframework.transaction.TransactionStatus.class));
        when(memberRepository.saveAndFlush(any())).thenAnswer(inv -> {
            Member persisted = inv.getArgument(0);
            persisted.setId(78L);
            return persisted;
        });
        when(tierAuditEmitter.recordSuccess(any(), any(), any(), any(), any(), any()))
                .thenReturn(mock(com.mikkytrionze.churchmanagement.shared.audit
                        .MemberTierAuditPayload.class));
        when(memberEventOutbox.enqueueMemberCreated(eq(78L), eq("08030000000"), anyList()))
                .thenReturn(new MemberEventOutbox.Enqueued(22L, "evt-22"));
        var failed = com.mikkytrionze.churchmanagement.member.infrastructure.credentials
                .CredentialProvisioningClient.ProvisionResult.failed("PROVIDER_DOWN");
        when(credentialProvisioningClient.provision(eq(78L), eq("08030000000"), anyList()))
                .thenReturn(failed);

        var response = memberService().createGuest(7L, "08030000000", "Ada", "Obi");

        assertEquals("FAILED", response.getCredentialStatus());
        assertNull(response.getCredential());
        assertNotNull(response.getCredentialError());
    }

    @Test
    void createGuestDefersPublishOnBrokerFailure() {
        when(tierScopeResolver.currentActor(7L)).thenReturn(ACTOR);
        when(churchRepository.findById(7L)).thenReturn(Optional.of(church(7L, "ACTIVE")));
        when(phoneNumberNormalizer.normalize("08030000000")).thenReturn("08030000000");
        when(memberRepository.existsByTel("08030000000")).thenReturn(false);
        lenient().when(transactionManager.getTransaction(any()))
                .thenReturn(mock(org.springframework.transaction.TransactionStatus.class));
        when(memberRepository.saveAndFlush(any())).thenAnswer(inv -> {
            Member persisted = inv.getArgument(0);
            persisted.setId(78L);
            return persisted;
        });
        when(tierAuditEmitter.recordSuccess(any(), any(), any(), any(), any(), any()))
                .thenReturn(mock(com.mikkytrionze.churchmanagement.shared.audit
                        .MemberTierAuditPayload.class));
        when(memberEventOutbox.enqueueMemberCreated(eq(78L), eq("08030000000"), anyList()))
                .thenReturn(new MemberEventOutbox.Enqueued(22L, "evt-22"));
        var issued = new com.mikkytrionze.churchmanagement.member.infrastructure.credentials
                .CredentialProvisioningClient.ProvisionResult("ISSUED", "08030000000", "tmp",
                        java.time.Instant.now(), false, null);
        when(credentialProvisioningClient.provision(eq(78L), eq("08030000000"), anyList()))
                .thenReturn(issued);
        doThrow(new RuntimeException("broker down")).when(memberEventOutbox).dispatch(22L);

        var response = memberService().createGuest(7L, "08030000000", "Ada", "Obi");

        assertNotNull(response);
        verify(memberEventOutbox).dispatch(22L);
    }

    @Test
    void updateMemberCreatesBaptismRecord() {
        Member saved = member(3L, 11L, 7L);
        saved.setTel("08030000000");
        when(memberRepository.findById(3L)).thenReturn(Optional.of(saved));
        when(securityUtils.hasChurchScope(7L, true)).thenReturn(true);
        var request = updateRequest(null, true);
        lenient().when(request.getSerialNumber()).thenReturn(5);
        lenient().when(request.getDateOfBaptism()).thenReturn(java.time.LocalDate.now().minusDays(1));
        lenient().when(request.getWorshipCenter()).thenReturn("Chapel");
        lenient().when(request.getBibleVerse()).thenReturn("Ps 23");
        lenient().when(request.getBaptisedBy()).thenReturn("Pastor");
        when(baptismRecordService.save(any())).thenAnswer(inv -> inv.getArgument(0));
        when(memberRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        memberService().updateMember(3L, request);

        verify(baptismRecordService).save(any());
    }

    @Test
    void updateMemberUpdatesBaptismRecord() {
        Member saved = member(3L, 11L, 7L);
        saved.setTel("08030000000");
        com.mikkytrionze.churchmanagement.member.domain.model.BaptismRecord existing =
                new com.mikkytrionze.churchmanagement.member.domain.model.BaptismRecord();
        existing.setId(1L);
        saved.setBaptismRecord(existing);
        when(memberRepository.findById(3L)).thenReturn(Optional.of(saved));
        when(securityUtils.hasChurchScope(7L, true)).thenReturn(true);
        var request = updateRequest(null, true);
        lenient().when(request.getSerialNumber()).thenReturn(5);
        lenient().when(request.getDateOfBaptism()).thenReturn(java.time.LocalDate.now().minusDays(1));
        lenient().when(request.getWorshipCenter()).thenReturn("Chapel");
        lenient().when(request.getBibleVerse()).thenReturn("Ps 23");
        lenient().when(request.getBaptisedBy()).thenReturn("Pastor");
        when(baptismRecordService.update(eq(1L), any()))
                .thenAnswer(inv -> inv.getArgument(1));
        when(memberRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        memberService().updateMember(3L, request);

        verify(baptismRecordService).update(eq(1L), any());
    }

    @Test
    void getChurchMemberRejectsZeroIdAndChurchlessRow() {
        when(securityUtils.isSuperAdmin()).thenReturn(false);
        when(securityUtils.getScopedChurchIds()).thenReturn(Set.of(7L));

        assertThrows(IllegalArgumentException.class,
                () -> memberService().getChurchMember(7L, 0L));

        Member churchless = member(3L, 11L, null);
        when(memberRepository.findById(3L)).thenReturn(Optional.of(churchless));
        assertThrows(ResourceNotFoundException.class,
                () -> memberService().getChurchMember(7L, 3L));
    }

    @Test
    void searchMembersTrimsBlankQuery() {
        when(securityUtils.isSuperAdmin()).thenReturn(false);
        when(securityUtils.getScopedChurchIds()).thenReturn(Set.of(7L));
        var pageable = org.springframework.data.domain.Pageable.unpaged();
        when(memberRepository.searchByChurchIdInExcluding(eq(Set.of(7L)), eq(""), isNull(),
                eq(pageable))).thenReturn(new org.springframework.data.domain.PageImpl<>(List.of()));

        assertTrue(memberService().searchMembers("   ", pageable, null).isEmpty());
    }

    @Test
    void getDirectoryByUserRejectsZeroId() {
        assertThrows(IllegalArgumentException.class, () -> memberService().getDirectoryByUser(0L));
    }

    @Test
    void getDirectoryByUserChurchMissing() {
        authenticate("viewer", "MEMBERS:VIEW");
        when(securityUtils.isSuperAdmin()).thenReturn(false);
        when(securityUtils.getScopedChurchIds()).thenReturn(Set.of(9L));
        com.mikkytrionze.churchmanagement.churchAdmin.domain.model.SubChurchAdminAssignment active =
                com.mikkytrionze.churchmanagement.churchAdmin.domain.model.SubChurchAdminAssignment
                        .builder().assigneeUserId(5L).church(church(9L, "ACTIVE"))
                        .status(com.mikkytrionze.churchmanagement.churchAdmin.domain.model
                                .SubChurchAdminAssignment.Status.ACTIVE)
                        .build();
        when(assignmentRepository.findByAssigneeUserIdAndStatus(eq(5L), any()))
                .thenReturn(List.of(active));
        when(churchRepository.findById(9L)).thenReturn(Optional.empty());

        assertThrows(ResourceNotFoundException.class, () -> memberService().getDirectoryByUser(5L));
    }

    @Test
    void affiliationDedupesRepeatedChurch() {
        when(securityUtils.isSuperAdmin()).thenReturn(false);
        when(securityUtils.getScopedChurchIds()).thenReturn(Set.of(9L));
        com.mikkytrionze.churchmanagement.churchAdmin.domain.model.SubChurchAdminAssignment active =
                com.mikkytrionze.churchmanagement.churchAdmin.domain.model.SubChurchAdminAssignment
                        .builder().assigneeUserId(5L).church(church(9L, "ACTIVE"))
                        .status(com.mikkytrionze.churchmanagement.churchAdmin.domain.model
                                .SubChurchAdminAssignment.Status.ACTIVE)
                        .build();
        when(assignmentRepository.findByAssigneeUserIdAndStatus(eq(5L), any()))
                .thenReturn(List.of(active));
        com.mikkytrionze.churchmanagement.church.domain.model.UserChurchScope dup =
                com.mikkytrionze.churchmanagement.church.domain.model.UserChurchScope
                        .builder().userId(5L).church(church(9L, "ACTIVE")).build();
        when(userChurchScopeRepository.findByUserId(5L)).thenReturn(List.of(dup));
        when(churchRepository.findById(9L)).thenReturn(Optional.of(church(9L, "ACTIVE")));
        var identity = new com.mikkytrionze.churchmanagement.member.infrastructure.directory
                .IdentityDirectoryClient.DirectoryIdentity(5L, "op", "Op Full", "op@x.test", "080");
        when(identityDirectoryClient.find(5L)).thenReturn(Optional.of(identity));

        var response = memberService().getDirectoryByUser(5L);

        assertEquals(9L, response.getChurch().getId());
    }

    @Test
    void deleteMemberRemovesRoleRows() {
        Member target = member(3L, 11L, 7L);
        target.setTel("08030000000");
        when(memberRepository.findById(3L)).thenReturn(Optional.of(target));
        when(securityUtils.hasChurchScope(7L, true)).thenReturn(true);
        when(memberRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        var deacon = mock(com.mikkytrionze.churchmanagement.deacon.domain.model.Deacon.class);
        var elder = mock(com.mikkytrionze.churchmanagement.elder.domain.model.Elder.class);
        when(deaconRepository.findByMemberId(3L)).thenReturn(Optional.of(deacon));
        when(elderRepository.findByMemberId(3L)).thenReturn(Optional.of(elder));
        when(memberEventOutbox.enqueueMemberDeleted(eq(3L), eq(11L), any()))
                .thenReturn(new MemberEventOutbox.Enqueued(9L, "evt-9"));

        memberService().deleteMember(3L);

        verify(deaconRepository).delete(deacon);
        verify(elderRepository).delete(elder);
    }

    @Test
    void searchOutboxVersionsResolveFromTimestamps() throws Exception {
        var search = mock(com.mikkytrionze.churchmanagement.search.application.service
                .SearchOutboxService.class);
        var service = memberService();
        var field = MemberServiceImpl.class.getDeclaredField("searchOutboxService");
        field.setAccessible(true);
        field.set(service, search);
        when(securityUtils.hasChurchScope(7L, true)).thenReturn(true);
        when(memberRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        java.time.LocalDateTime updated = java.time.LocalDateTime.of(2024, 5, 1, 10, 0, 0);
        java.time.LocalDateTime created = java.time.LocalDateTime.of(2023, 1, 1, 0, 0, 0);
        Member withUpdated = member(3L, 11L, 7L);
        withUpdated.setTel("08030000000");
        withUpdated.setUpdatedAt(updated);
        withUpdated.setCreatedAt(created);
        Member createdOnly = member(3L, 11L, 7L);
        createdOnly.setTel("08030000000");
        createdOnly.setCreatedAt(created);
        Member timeless = member(3L, 11L, 7L);
        timeless.setTel("08030000000");
        when(memberRepository.findById(3L)).thenReturn(Optional.of(withUpdated),
                Optional.of(createdOnly), Optional.of(timeless));

        service.updateMember(3L, updateRequest(null, false));
        service.updateMember(3L, updateRequest(null, false));
        service.updateMember(3L, updateRequest(null, false));

        var versions = ArgumentCaptor.forClass(Long.class);
        verify(search, times(3)).enqueueUpsert(
                eq(com.mikkytrionze.churchmanagement.search.domain.model.SearchEntityType.MEMBER),
                eq(3L), versions.capture(), any());
        assertEquals(updated.toInstant(java.time.ZoneOffset.UTC).toEpochMilli(),
                versions.getAllValues().get(0));
        assertEquals(created.toInstant(java.time.ZoneOffset.UTC).toEpochMilli(),
                versions.getAllValues().get(1));
        assertTrue(versions.getAllValues().get(2) > 0);
    }

    @Test
    void fetchProspectiveAdminsMapsScopedRows() {
        var pageable = org.springframework.data.domain.Pageable.unpaged();
        Member admin = member(3L, 11L, 7L);
        admin.setTel("08030000000");
        admin.setGender(com.mikkytrionze.churchmanagement.member.domain.enums.Gender.MALE);
        admin.setFirstName("Ada");
        admin.setLastName("Obi");
        when(memberRepository.findAllByChurchIdAndUserTypeChurchAdmin(eq(7L), eq(pageable)))
                .thenReturn(new org.springframework.data.domain.PageImpl<>(List.of(admin)));

        var page = memberService().fetchProspectiveAdmins(7L, pageable);

        assertEquals(1, page.getTotalElements());
        verify(securityUtils).assertChurchScope(7L);
    }

    @Test
    void processUserUpdatedEventLinksAccount() {
        var event = com.mikkytrionze.role.application.dto.UserUpdatedEvent.builder()
                .memberId(3L).userId(9L).build();
        Member target = member(3L, null, 7L);
        when(memberRepository.findById(3L)).thenReturn(Optional.of(target));

        memberService().processUserUpdatedEvent(event);

        assertEquals(9L, target.getUserId());
        verify(memberRepository).saveAndFlush(target);
    }

    @Test
    void processUserUpdatedEventRequiresMemberRow() {
        var event = com.mikkytrionze.role.application.dto.UserUpdatedEvent.builder()
                .memberId(99L).userId(9L).build();
        when(memberRepository.findById(99L)).thenReturn(Optional.empty());

        assertThrows(ResourceNotFoundException.class,
                () -> memberService().processUserUpdatedEvent(event));
    }

    @Test
    void getAllChurchMembersBaptisedVariants() {
        when(securityUtils.isSuperAdmin()).thenReturn(false);
        when(securityUtils.getScopedChurchIds()).thenReturn(Set.of(7L));
        var pageable = org.springframework.data.domain.Pageable.unpaged();
        when(memberRepository.findAllByChurchIdExcluding(eq(7L), isNull(), eq(pageable)))
                .thenReturn(new org.springframework.data.domain.PageImpl<>(List.of()));
        when(memberRepository.findAllByChurchIdAndIsBaptisedExcluding(eq(7L), eq(true), isNull(),
                eq(pageable))).thenReturn(new org.springframework.data.domain.PageImpl<>(List.of()));

        assertTrue(memberService().getAllChurchMembers(7L, pageable, null).isEmpty());
        assertTrue(memberService().getAllChurchMembers(7L, pageable, true).isEmpty());
    }

    @Test
    void searchMembersScopedVariants() {
        when(securityUtils.isSuperAdmin()).thenReturn(false);
        when(securityUtils.getScopedChurchIds()).thenReturn(Set.of(7L));
        var pageable = org.springframework.data.domain.Pageable.unpaged();
        when(memberRepository.searchByChurchIdInExcluding(eq(Set.of(7L)), eq("ada"), isNull(),
                eq(pageable))).thenReturn(new org.springframework.data.domain.PageImpl<>(List.of()));
        when(memberRepository.searchByChurchIdInAndIsBaptisedExcluding(eq(Set.of(7L)), eq("ada"),
                eq(true), isNull(), eq(pageable)))
                .thenReturn(new org.springframework.data.domain.PageImpl<>(List.of()));

        assertTrue(memberService().searchMembers("ada", pageable, null).isEmpty());
        assertTrue(memberService().searchMembers("ada", pageable, true).isEmpty());
    }

    @Test
    void getDirectoryMemberMissing() {
        when(memberRepository.findWithChurchById(3L)).thenReturn(Optional.empty());

        assertThrows(ResourceNotFoundException.class, () -> memberService().getDirectory(3L));
    }

    @Test
    void getDirectoryByUserIdentityMissing() {
        when(securityUtils.isSuperAdmin()).thenReturn(true);
        when(assignmentRepository.findByAssigneeUserIdAndStatus(eq(5L), any()))
                .thenReturn(List.of());
        when(userChurchScopeRepository.findByUserId(5L)).thenReturn(List.of());
        when(identityDirectoryClient.find(5L)).thenReturn(Optional.empty());

        assertThrows(ResourceNotFoundException.class, () -> memberService().getDirectoryByUser(5L));
    }

    // ---------------------------------------------------------------------------------
    // Round 3: remaining fail-closed sides — MemberVerificationService
    // ---------------------------------------------------------------------------------

    @Test
    void memberWithNullChurchDenied() {
        adminAuth();
        Member churchless = churchMember(301L, 1L);
        churchless.setChurch(null);
        when(memberRepository.findById(301L)).thenReturn(Optional.of(churchless));

        assertThrows(MemberVerificationService.VerificationCrossChurchException.class,
                () -> verificationService().approve(301L, 1L, null, "k"));
    }

    @Test
    void auditStatementBindsNullActorAsNull() throws Exception {
        ArgumentCaptor<org.springframework.jdbc.core.PreparedStatementCreator> creator =
                ArgumentCaptor.forClass(org.springframework.jdbc.core.PreparedStatementCreator.class);
        approveWithCapturedStatement(null, creator);
        MemberVerificationService.VerificationAuditWriteFailedException thrown = assertThrows(
                MemberVerificationService.VerificationAuditWriteFailedException.class,
                () -> verificationService().approve(301L, 1L, null, "k-null-actor"));
        assertInstanceOf(IllegalStateException.class, thrown.getCause());

        java.sql.Connection connection = mock(java.sql.Connection.class);
        java.sql.PreparedStatement statement = mock(java.sql.PreparedStatement.class);
        when(connection.prepareStatement(anyString(), anyInt())).thenReturn(statement);
        creator.getValue().createPreparedStatement(connection);

        verify(statement).setNull(eq(2), eq(java.sql.Types.BIGINT));
        verify(statement).setLong(eq(3), eq(301L));
        verify(statement).setString(eq(1), eq("STATUS_CHANGE"));
    }

    @Test
    void auditStatementBindsActorAsLong() throws Exception {
        ArgumentCaptor<org.springframework.jdbc.core.PreparedStatementCreator> creator =
                ArgumentCaptor.forClass(org.springframework.jdbc.core.PreparedStatementCreator.class);
        approveWithCapturedStatement(901L, creator);
        MemberVerificationService.VerificationAuditWriteFailedException thrown = assertThrows(
                MemberVerificationService.VerificationAuditWriteFailedException.class,
                () -> verificationService().approve(301L, 1L, null, "k-actor"));
        assertInstanceOf(IllegalStateException.class, thrown.getCause());

        java.sql.Connection connection = mock(java.sql.Connection.class);
        java.sql.PreparedStatement statement = mock(java.sql.PreparedStatement.class);
        when(connection.prepareStatement(anyString(), anyInt())).thenReturn(statement);
        creator.getValue().createPreparedStatement(connection);

        verify(statement).setLong(eq(2), eq(901L));
        verify(statement).setString(eq(5), eq(MemberVerificationStatus.PENDING_VERIFICATION));
        verify(statement).setTimestamp(eq(10), any(java.sql.Timestamp.class));
    }

    private void approveWithCapturedStatement(Long actorId,
            ArgumentCaptor<org.springframework.jdbc.core.PreparedStatementCreator> creator) {
        adminAuth();
        when(memberRepository.findById(301L)).thenReturn(Optional.of(churchMember(301L, 1L)));
        lenient().when(securityUtils.getCurrentMemberOrNull()).thenReturn(null);
        lenient().when(securityUtils.getCurrentUserIdOrNull()).thenReturn(actorId);
        when(verificationStatusRepository.findById(301L))
                .thenAnswer(inv -> Optional.of(row(301L, MemberVerificationStatus.PENDING_VERIFICATION)));
        stubReplayLookup(List.of(), List.of());
        when(jdbcTemplate.update(creator.capture(), any(KeyHolder.class))).thenReturn(1);
        lenient().when(verificationStatusRepository.saveAndFlush(any()))
                .thenAnswer(inv -> inv.getArgument(0));
    }

    @Test
    void resubmitReplayNonNumericProfileId() {
        when(verificationStatusRepository.findById(301L))
                .thenReturn(Optional.of(row(301L, MemberVerificationStatus.PENDING_VERIFICATION)));
        Map<String, Object> stored = winnerRow(MemberVerificationStatus.PENDING_VERIFICATION,
                MemberVerificationStatus.REJECTED);
        stored.put("reason_text",
                "{\"reasons\":[],\"correctionSteps\":[],\"profileId\":\"ext-1\"}");
        stubReplayLookup(List.of(stored), List.of());

        Map<String, Object> replay = verificationService().resubmit(301L, Map.of(), null, "k");

        assertEquals("ext-1", replay.get("profileId"));
    }

    @Test
    void replayTimestampStringPassthrough() {
        adminAuth();
        when(memberRepository.findById(301L)).thenReturn(Optional.of(churchMember(301L, 1L)));
        lenient().when(securityUtils.getCurrentMemberOrNull()).thenReturn(null);
        when(verificationStatusRepository.findById(301L))
                .thenReturn(Optional.of(row(301L, MemberVerificationStatus.VERIFIED)));
        Map<String, Object> stored = winnerRow(MemberVerificationStatus.VERIFIED,
                MemberVerificationStatus.PENDING_VERIFICATION);
        stored.put("reason_text", "{}");
        stored.put("event_at", "2024-05-01T10:00:00");
        stubReplayLookup(List.of(stored), List.of());

        Map<String, Object> replay = verificationService().approve(301L, 1L, null, "k");

        assertEquals("2024-05-01T10:00:00", replay.get("effectiveTime"));
    }

    @Test
    void approveReplayWithGarbageEnvelopeKeepsNote() {
        adminAuth();
        when(memberRepository.findById(301L)).thenReturn(Optional.of(churchMember(301L, 1L)));
        lenient().when(securityUtils.getCurrentMemberOrNull()).thenReturn(null);
        when(verificationStatusRepository.findById(301L))
                .thenReturn(Optional.of(row(301L, MemberVerificationStatus.VERIFIED)));
        Map<String, Object> stored = winnerRow(MemberVerificationStatus.VERIFIED,
                MemberVerificationStatus.PENDING_VERIFICATION);
        stored.put("reason_text", "not json at all");
        stubReplayLookup(List.of(stored), List.of());

        Map<String, Object> replay = verificationService().approve(301L, 1L, null, "k");

        assertEquals("not json at all", replay.get("note"));
    }

    @Test
    void rejectReplayWithNullReasonText() {
        adminAuth();
        when(memberRepository.findById(301L)).thenReturn(Optional.of(churchMember(301L, 1L)));
        lenient().when(securityUtils.getCurrentMemberOrNull()).thenReturn(null);
        when(verificationStatusRepository.findById(301L))
                .thenReturn(Optional.of(row(301L, MemberVerificationStatus.REJECTED)));
        Map<String, Object> stored = winnerRow(MemberVerificationStatus.REJECTED,
                MemberVerificationStatus.PENDING_VERIFICATION);
        stored.put("reason_text", null);
        stubReplayLookup(List.of(stored), List.of());

        Map<String, Object> replay = verificationService()
                .reject(301L, 1L, List.of("x"), List.of(), "k");

        assertEquals(List.of(), replay.get("reasons"));
    }

    @Test
    void rejectReplayWithNullJsonEnvelope() {
        adminAuth();
        when(memberRepository.findById(301L)).thenReturn(Optional.of(churchMember(301L, 1L)));
        lenient().when(securityUtils.getCurrentMemberOrNull()).thenReturn(null);
        when(verificationStatusRepository.findById(301L))
                .thenReturn(Optional.of(row(301L, MemberVerificationStatus.REJECTED)));
        Map<String, Object> stored = winnerRow(MemberVerificationStatus.REJECTED,
                MemberVerificationStatus.PENDING_VERIFICATION);
        stored.put("reason_text", "null");
        stubReplayLookup(List.of(stored), List.of());

        Map<String, Object> replay = verificationService()
                .reject(301L, 1L, List.of("x"), List.of(), "k");

        assertEquals(List.of(), replay.get("reasons"));
    }

    @Test
    void rejectReplayWithBlankReasonsEntry() {
        adminAuth();
        when(memberRepository.findById(301L)).thenReturn(Optional.of(churchMember(301L, 1L)));
        lenient().when(securityUtils.getCurrentMemberOrNull()).thenReturn(null);
        when(verificationStatusRepository.findById(301L))
                .thenReturn(Optional.of(row(301L, MemberVerificationStatus.REJECTED)));
        Map<String, Object> stored = winnerRow(MemberVerificationStatus.REJECTED,
                MemberVerificationStatus.PENDING_VERIFICATION);
        stored.put("reason_text", "{\"reasons\":\"  \",\"correctionSteps\":[]}");
        stubReplayLookup(List.of(stored), List.of());

        Map<String, Object> replay = verificationService()
                .reject(301L, 1L, List.of("x"), List.of(), "k");

        assertEquals(List.of(), replay.get("reasons"));
    }

    @Test
    void rejectReplayWithJsonNullReasonsEntry() {
        adminAuth();
        when(memberRepository.findById(301L)).thenReturn(Optional.of(churchMember(301L, 1L)));
        lenient().when(securityUtils.getCurrentMemberOrNull()).thenReturn(null);
        when(verificationStatusRepository.findById(301L))
                .thenReturn(Optional.of(row(301L, MemberVerificationStatus.REJECTED)));
        Map<String, Object> stored = winnerRow(MemberVerificationStatus.REJECTED,
                MemberVerificationStatus.PENDING_VERIFICATION);
        stored.put("reason_text", "{\"reasons\":\"null\",\"correctionSteps\":[]}");
        stubReplayLookup(List.of(stored), List.of());

        Map<String, Object> replay = verificationService()
                .reject(301L, 1L, List.of("x"), List.of(), "k");

        assertEquals(List.of(), replay.get("reasons"));
    }

    @Test
    void rejectReplayFiltersHoleyReasonArrays() {
        adminAuth();
        when(memberRepository.findById(301L)).thenReturn(Optional.of(churchMember(301L, 1L)));
        lenient().when(securityUtils.getCurrentMemberOrNull()).thenReturn(null);
        when(verificationStatusRepository.findById(301L))
                .thenReturn(Optional.of(row(301L, MemberVerificationStatus.REJECTED)));
        Map<String, Object> stored = winnerRow(MemberVerificationStatus.REJECTED,
                MemberVerificationStatus.PENDING_VERIFICATION);
        stored.put("reason_text", "{\"reasons\":\"[\\\"a\\\",null,\\\" \\\"]\",\"correctionSteps\":[]}");
        stubReplayLookup(List.of(stored), List.of());

        Map<String, Object> replay = verificationService()
                .reject(301L, 1L, List.of("x"), List.of(), "k");

        assertEquals(List.of("a"), replay.get("reasons"));
    }
}
