package com.mikkytrionze.churchmanagement.member.application.service;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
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
import com.mikkytrionze.churchmanagement.church.domain.repository.UserChurchScopeRepository;
import com.mikkytrionze.churchmanagement.churchAdmin.domain.repository.SubChurchAdminAssignmentRepository;
import com.mikkytrionze.churchmanagement.deacon.domain.repository.DeaconRepository;
import com.mikkytrionze.churchmanagement.elder.domain.repository.ElderRepository;
import com.mikkytrionze.churchmanagement.member.api.request.UpdateMemberRequest;
import com.mikkytrionze.churchmanagement.member.domain.model.Member;
import com.mikkytrionze.churchmanagement.member.domain.repository.MemberRepository;
import com.mikkytrionze.churchmanagement.member.domain.service.BaptismRecordService;
import com.mikkytrionze.churchmanagement.member.infrastructure.credentials.CredentialProvisioningClient;
import com.mikkytrionze.churchmanagement.member.infrastructure.directory.IdentityDirectoryClient;
import com.mikkytrionze.churchmanagement.member.infrastructure.messaging.outbox.MemberEventOutbox;
import com.mikkytrionze.churchmanagement.member.tier.TierAuditEmitter;
import com.mikkytrionze.churchmanagement.search.application.service.SearchOutboxService;
import com.mikkytrionze.churchmanagement.search.domain.model.SearchEntityType;
import com.mikkytrionze.churchmanagement.shared.audit.SecurityDenialAuditService;
import com.mikkytrionze.churchmanagement.shared.security.SelfTargetGuard;
import com.mikkytrionze.churchmanagement.shared.security.SecurityUtils;
import com.mikkytrionze.churchmanagement.shared.security.TierScopeResolver;
import com.mikkytrionze.churchmanagement.shared.util.PhoneNumberNormalizer;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * T081 Round 4: delete/dispatch and search-outbox sides of {@link MemberServiceImpl}.
 */
@ExtendWith(MockitoExtension.class)
class CovPushMemberServiceRound4DeleteTest {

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

    private static UpdateMemberRequest updateRequest() {
        var request = mock(UpdateMemberRequest.class);
        lenient().when(request.getIsBaptised()).thenReturn(false);
        lenient().when(request.getGender()).thenReturn("MALE");
        lenient().when(request.getFirstName()).thenReturn("Ada");
        lenient().when(request.getLastName()).thenReturn("Obi");
        lenient().when(request.getMiddleName()).thenReturn("N");
        lenient().when(request.getAddress()).thenReturn("1 Way");
        lenient().when(request.getChurchId()).thenReturn(null);
        return request;
    }

    private static void withSearch(MemberServiceImpl service, SearchOutboxService search)
            throws Exception {
        var field = MemberServiceImpl.class.getDeclaredField("searchOutboxService");
        field.setAccessible(true);
        field.set(service, search);
    }

    @Test
    void deleteSkipsDispatchWhenOutboxIdIsNull() {
        Member target = member(3L, 11L, 7L);
        target.setTel("08030000000");
        when(memberRepository.findById(3L)).thenReturn(Optional.of(target));
        when(securityUtils.hasChurchScope(7L, true)).thenReturn(true);
        when(memberRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        when(memberEventOutbox.enqueueMemberDeleted(eq(3L), eq(11L), any()))
                .thenReturn(new MemberEventOutbox.Enqueued(null, "evt-x"));

        assertDoesNotThrow(() -> memberService().deleteMember(3L));

        assertTrue(target.isDeleted());
        verify(memberEventOutbox, never()).dispatch(anyLong());
    }

    @Test
    void afterCommitBrokerFailureIsDeferred() {
        Member target = member(3L, 11L, 7L);
        target.setTel("08030000000");
        when(memberRepository.findById(3L)).thenReturn(Optional.of(target));
        when(securityUtils.hasChurchScope(7L, true)).thenReturn(true);
        when(memberRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        when(memberEventOutbox.enqueueMemberDeleted(eq(3L), eq(11L), any()))
                .thenReturn(new MemberEventOutbox.Enqueued(9L, "evt-9"));
        doThrow(new RuntimeException("broker down")).when(memberEventOutbox).dispatch(9L);
        TransactionSynchronizationManager.initSynchronization();
        try {
            assertDoesNotThrow(() -> memberService().deleteMember(3L));
            verify(memberEventOutbox, never()).dispatch(anyLong());
            assertDoesNotThrow(() -> {
                for (var sync : TransactionSynchronizationManager.getSynchronizations()) {
                    sync.afterCommit();
                }
            });
            verify(memberEventOutbox).dispatch(9L);
        } finally {
            TransactionSynchronizationManager.clearSynchronization();
        }
    }

    @Test
    void deleteEnqueuesSearchDelete() throws Exception {
        var search = mock(SearchOutboxService.class);
        var service = memberService();
        withSearch(service, search);
        Member target = member(3L, 11L, 7L);
        target.setTel("08030000000");
        when(memberRepository.findById(3L)).thenReturn(Optional.of(target));
        when(securityUtils.hasChurchScope(7L, true)).thenReturn(true);
        when(memberRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        when(memberEventOutbox.enqueueMemberDeleted(eq(3L), eq(11L), any()))
                .thenReturn(new MemberEventOutbox.Enqueued(9L, "evt-9"));

        service.deleteMember(3L);

        var versions = ArgumentCaptor.forClass(Long.class);
        verify(search).enqueueDelete(eq(SearchEntityType.MEMBER), eq(3L),
                versions.capture(), isNull());
        assertTrue(versions.getValue() > 0);
    }

    @Test
    void updateEnqueuesSearchUpsert() throws Exception {
        var search = mock(SearchOutboxService.class);
        var service = memberService();
        withSearch(service, search);
        Member saved = member(3L, 11L, 7L);
        saved.setTel("08030000000");
        when(memberRepository.findById(3L)).thenReturn(Optional.of(saved));
        when(securityUtils.hasChurchScope(7L, true)).thenReturn(true);
        when(memberRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        var response = service.updateMember(3L, updateRequest());

        assertEquals(3L, response.getId());
        verify(search).enqueueUpsert(eq(SearchEntityType.MEMBER), eq(3L), anyLong(), isNull());
    }
}
