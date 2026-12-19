package com.mikkytrionze.churchmanagement.member.application.service;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.mikkytrionze.churchmanagement.church.domain.model.Church;
import com.mikkytrionze.churchmanagement.church.domain.repository.ChurchRepository;
import com.mikkytrionze.churchmanagement.church.domain.repository.UserChurchScopeRepository;
import com.mikkytrionze.churchmanagement.churchAdmin.domain.repository.SubChurchAdminAssignmentRepository;
import com.mikkytrionze.churchmanagement.deacon.domain.repository.DeaconRepository;
import com.mikkytrionze.churchmanagement.elder.domain.repository.ElderRepository;
import com.mikkytrionze.churchmanagement.member.domain.model.Member;
import com.mikkytrionze.churchmanagement.member.domain.repository.MemberRepository;
import com.mikkytrionze.churchmanagement.member.domain.service.BaptismRecordService;
import com.mikkytrionze.churchmanagement.member.infrastructure.credentials.CredentialProvisioningClient;
import com.mikkytrionze.churchmanagement.member.infrastructure.directory.IdentityDirectoryClient;
import com.mikkytrionze.churchmanagement.member.infrastructure.messaging.outbox.MemberEventOutbox;
import com.mikkytrionze.churchmanagement.member.tier.TierAuditEmitter;
import com.mikkytrionze.churchmanagement.shared.audit.SecurityDenialAuditService;
import com.mikkytrionze.churchmanagement.shared.exception.ResourceNotFoundException;
import com.mikkytrionze.churchmanagement.shared.security.SelfTargetGuard;
import com.mikkytrionze.churchmanagement.shared.security.SecurityUtils;
import com.mikkytrionze.churchmanagement.shared.security.TierScopeResolver;
import com.mikkytrionze.churchmanagement.shared.util.PhoneNumberNormalizer;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.transaction.PlatformTransactionManager;

/**
 * T081 Round 4: read/search/directory sides of {@link MemberServiceImpl}.
 */
@ExtendWith(MockitoExtension.class)
class CovPushMemberServiceRound4ReadTest {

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

    private static Member member(Long id, Long userId, Long churchId) {
        Member member = new Member();
        member.setId(id);
        member.setUserId(userId);
        member.setChurch(churchId == null ? null : church(churchId, "ACTIVE"));
        return member;
    }

    @Test
    void getByIdDeniesOutOfScopeChurch() {
        Member target = member(3L, 11L, 9L);
        when(memberRepository.findById(3L)).thenReturn(Optional.of(target));
        when(securityUtils.isSuperAdmin()).thenReturn(false);
        when(securityUtils.getScopedChurchIds()).thenReturn(Set.of(7L));

        ResourceNotFoundException thrown = assertThrows(ResourceNotFoundException.class,
                () -> memberService().getById(3L));

        assertFalse(thrown.getMessage().contains("9"));
        verify(denialAuditService).recordDenied(eq("MEMBER_READ"), eq("MEMBER"), eq("3"),
                eq("MEMBER_OUTSIDE_SCOPE"));
    }

    @Test
    void getDirectoryDeniesChurchlessRow() {
        Member churchless = member(3L, 11L, null);
        when(memberRepository.findWithChurchById(3L)).thenReturn(Optional.of(churchless));

        assertThrows(ResourceNotFoundException.class, () -> memberService().getDirectory(3L));

        verify(denialAuditService).recordDenied(eq("MEMBER_READ"), eq("MEMBER"), eq("3"),
                eq("MEMBER_OUTSIDE_SCOPE"));
        verifyNoInteractions(identityDirectoryClient);
    }

    @Test
    void getChurchMemberMissingRowThrowsNotFound() {
        when(securityUtils.isSuperAdmin()).thenReturn(false);
        when(securityUtils.getScopedChurchIds()).thenReturn(Set.of(7L));
        when(memberRepository.findById(3L)).thenReturn(Optional.empty());

        assertThrows(ResourceNotFoundException.class,
                () -> memberService().getChurchMember(7L, 3L));

        verify(denialAuditService, never()).recordDenied(any(), any(), any(), any());
    }

    @Test
    void searchWithNullQuerySearchesAllAsSuperAdmin() {
        when(securityUtils.isSuperAdmin()).thenReturn(true);
        var pageable = Pageable.unpaged();
        when(memberRepository.searchAll(eq(""), eq(pageable)))
                .thenReturn(new PageImpl<>(List.of()));

        var page = memberService().searchMembers(null, pageable);

        assertTrue(page.isEmpty());
        verify(memberRepository).searchAll(eq(""), eq(pageable));
    }

    @Test
    void getAllChurchMembersRejectsNullChurch() {
        assertThrows(AccessDeniedException.class,
                () -> memberService().getAllChurchMembers(null, Pageable.unpaged()));
        verifyNoInteractions(memberRepository);
    }

    @Test
    void managementViewerExcludesOwnRow() {
        when(securityUtils.isSuperAdmin()).thenReturn(false);
        when(securityUtils.isManagementViewer()).thenReturn(true);
        when(securityUtils.getCurrentMemberOrNull()).thenReturn(member(3L, 11L, 7L));
        when(securityUtils.getScopedChurchIds()).thenReturn(Set.of(7L));
        var pageable = Pageable.unpaged();
        when(memberRepository.findAllByChurchIdInExcluding(eq(Set.of(7L)), eq(3L), eq(pageable)))
                .thenReturn(new PageImpl<>(List.of()));

        var page = memberService().getAllMembers(pageable, null);

        assertTrue(page.isEmpty());
        verify(memberRepository).findAllByChurchIdInExcluding(eq(Set.of(7L)), eq(3L),
                eq(pageable));
    }
}
