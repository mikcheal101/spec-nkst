package com.mikkytrionze.churchmanagement.member.application.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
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
import com.mikkytrionze.churchmanagement.member.api.request.UpdateMemberRequest;
import com.mikkytrionze.churchmanagement.member.domain.model.BaptismRecord;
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
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;

/**
 * T081 Round 4: update/directory/conflict-hint sides of {@link MemberServiceImpl}.
 */
@ExtendWith(MockitoExtension.class)
class CovPushMemberServiceRound4UpdateTest {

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

    private static UpdateMemberRequest updateRequest(Long churchId, boolean baptised) {
        var request = mock(UpdateMemberRequest.class);
        lenient().when(request.getIsBaptised()).thenReturn(baptised);
        lenient().when(request.getGender()).thenReturn("MALE");
        lenient().when(request.getFirstName()).thenReturn("Ada");
        lenient().when(request.getLastName()).thenReturn("Obi");
        lenient().when(request.getMiddleName()).thenReturn("N");
        lenient().when(request.getAddress()).thenReturn("1 Way");
        lenient().when(request.getChurchId()).thenReturn(churchId);
        lenient().when(request.getSerialNumber()).thenReturn(5);
        lenient().when(request.getDateOfBaptism()).thenReturn(LocalDate.now().minusDays(1));
        lenient().when(request.getWorshipCenter()).thenReturn("Chapel");
        lenient().when(request.getBibleVerse()).thenReturn("Ps 23");
        lenient().when(request.getBaptisedBy()).thenReturn("Pastor");
        return request;
    }

    @Test
    void updateMemberSavesBaptismRecordWithoutId() {
        Member saved = member(3L, 11L, 7L);
        saved.setTel("08030000000");
        saved.setBaptismRecord(new BaptismRecord());
        when(memberRepository.findById(3L)).thenReturn(Optional.of(saved));
        when(securityUtils.hasChurchScope(7L, true)).thenReturn(true);
        when(baptismRecordService.save(any())).thenAnswer(inv -> inv.getArgument(0));
        when(memberRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        memberService().updateMember(3L, updateRequest(null, true));

        verify(baptismRecordService).save(any());
        verify(baptismRecordService, never()).update(anyLong(), any());
    }

    @Test
    void updateMemberDeniesOutOfScopeChurch() {
        Member target = member(3L, 11L, 9L);
        when(memberRepository.findById(3L)).thenReturn(Optional.of(target));
        when(securityUtils.hasChurchScope(9L, true)).thenReturn(false);

        assertThrows(ResourceNotFoundException.class,
                () -> memberService().updateMember(3L, updateRequest(null, false)));

        verify(denialAuditService).recordDenied(eq("MEMBER_UPDATE"), eq("MEMBER"), eq("3"),
                eq("MEMBER_OUTSIDE_SCOPE"));
        verify(memberRepository, never()).save(any());
    }

    @Test
    void conflictHintHandlesNullSpecificCause() {
        var skeletal = mock(DataIntegrityViolationException.class);
        when(skeletal.getMostSpecificCause()).thenReturn(null);
        when(skeletal.getMessage()).thenReturn("constraint failed");

        assertNull(MemberServiceImpl.createConflictHint(skeletal));
        assertEquals("MEMBER_PHONE_CONFLICT",
                MemberServiceImpl.attributeCreateConflict(skeletal, "080", "a@x.test").getCode());
    }

    @Test
    void getDirectoryByUserRejectsNullId() {
        assertThrows(IllegalArgumentException.class, () -> memberService().getDirectoryByUser(null));
        verifyNoInteractions(memberRepository);
    }

    @Test
    void getDirectoryByUserDeniesInvisibleAffiliation() {
        when(securityUtils.isSuperAdmin()).thenReturn(false);
        when(securityUtils.getScopedChurchIds()).thenReturn(Set.of(7L));
        var active = com.mikkytrionze.churchmanagement.churchAdmin.domain.model
                .SubChurchAdminAssignment.builder().assigneeUserId(5L).church(church(9L, "ACTIVE"))
                .status(com.mikkytrionze.churchmanagement.churchAdmin.domain.model
                        .SubChurchAdminAssignment.Status.ACTIVE)
                .build();
        when(assignmentRepository.findByAssigneeUserIdAndStatus(eq(5L), any()))
                .thenReturn(List.of(active));

        assertThrows(ResourceNotFoundException.class, () -> memberService().getDirectoryByUser(5L));
        verify(denialAuditService).recordDenied(eq("MEMBER_READ"), eq("MEMBER"), eq("5"),
                eq("MEMBER_OUTSIDE_SCOPE"));
    }

    @Test
    void affiliationSkipsChurchesWithNullIds() {
        Church nameless = Church.builder().name("C").address("A").status("ACTIVE").build();
        var dangling = com.mikkytrionze.churchmanagement.churchAdmin.domain.model
                .SubChurchAdminAssignment.builder().assigneeUserId(5L).church(nameless)
                .status(com.mikkytrionze.churchmanagement.churchAdmin.domain.model
                        .SubChurchAdminAssignment.Status.ACTIVE)
                .build();
        when(assignmentRepository.findByAssigneeUserIdAndStatus(eq(5L), any()))
                .thenReturn(List.of(dangling));
        var scopeless = com.mikkytrionze.churchmanagement.church.domain.model.UserChurchScope
                .builder().userId(5L).church(nameless).build();
        when(userChurchScopeRepository.findByUserId(5L)).thenReturn(List.of(scopeless));

        assertThrows(ResourceNotFoundException.class, () -> memberService().getDirectoryByUser(5L));
        verify(denialAuditService).recordDenied(eq("MEMBER_READ"), eq("MEMBER"), eq("5"),
                eq("MEMBER_OUTSIDE_SCOPE"));
    }
}
