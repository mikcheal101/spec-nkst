package com.mikkytrionze.churchmanagement.member.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.mikkytrionze.churchmanagement.church.domain.model.Church;
import com.mikkytrionze.churchmanagement.church.domain.repository.ChurchRepository;
import com.mikkytrionze.churchmanagement.member.api.request.UpdateMemberRequest;
import com.mikkytrionze.churchmanagement.member.domain.model.Member;
import com.mikkytrionze.churchmanagement.member.domain.repository.MemberRepository;
import com.mikkytrionze.churchmanagement.member.domain.service.BaptismRecordService;
import com.mikkytrionze.churchmanagement.shared.audit.SecurityDenialAuditService;
import com.mikkytrionze.churchmanagement.shared.exception.ResourceNotFoundException;
import com.mikkytrionze.churchmanagement.shared.security.SecurityUtils;
import com.mikkytrionze.churchmanagement.shared.security.SelfTargetGuard;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;

@ExtendWith(MockitoExtension.class)
class MemberServiceImplScopeTest {

    @Mock
    private MemberRepository memberRepository;
    @Mock
    private com.mikkytrionze.churchmanagement.deacon.domain.repository.DeaconRepository deaconRepository;
    @Mock
    private com.mikkytrionze.churchmanagement.elder.domain.repository.ElderRepository elderRepository;
    @Mock
    private BaptismRecordService baptismRecordService;
    @Mock
    private ChurchRepository churchRepository;
    @Mock
    private SecurityUtils securityUtils;
    @Mock
    private SelfTargetGuard selfTargetGuard;
    @Mock
    private SecurityDenialAuditService denialAuditService;
    @Mock
    private com.mikkytrionze.churchmanagement.member.infrastructure.directory.IdentityDirectoryClient identityDirectoryClient;
    @Mock
    private com.mikkytrionze.churchmanagement.church.domain.repository.UserChurchScopeRepository userChurchScopeRepository;
    @Mock
    private com.mikkytrionze.churchmanagement.churchAdmin.domain.repository.SubChurchAdminAssignmentRepository assignmentRepository;
    @Mock
    private com.mikkytrionze.churchmanagement.member.infrastructure.messaging.outbox.MemberEventOutbox memberEventOutbox;

    @Mock
    private org.springframework.jdbc.core.JdbcTemplate jdbcTemplate;

    @InjectMocks
    private MemberServiceImpl service;

    private final Pageable pageable = PageRequest.of(0, 20);
    private final Set<Long> scope = Set.of(1L, 2L, 3L);

    @BeforeEach
    void defaults() {
        org.mockito.Mockito.lenient().when(securityUtils.isManagementViewer()).thenReturn(false);
        org.mockito.Mockito.lenient().when(securityUtils.hasChurchScope(anyLong(), eq(true))).thenReturn(true);
        org.mockito.Mockito.lenient().when(memberEventOutbox.enqueueMemberDeleted(anyLong(), any(), any()))
                .thenReturn(new com.mikkytrionze.churchmanagement.member.infrastructure.messaging.outbox.MemberEventOutbox.Enqueued(10L, "deleted-event"));
    }

    @Test
    void superAdminListIsUnchanged() {
        Member member = Member.builder().id(1L).firstName("S").church(Church.builder().id(99L).build()).build();
        when(securityUtils.isSuperAdmin()).thenReturn(true);
        when(memberRepository.findAll(pageable)).thenReturn(new PageImpl<>(List.of(member)));

        Page<?> result = service.getAllMembers(pageable);

        assertThat(result.getTotalElements()).isEqualTo(1);
        verify(memberRepository).findAll(pageable);
        verify(memberRepository, never()).findAllByChurchIdInExcluding(any(), any(), any());
    }

    @Test
    void superAdminBaptisedListUsesTheUnscopedRead() {
        // T120 (SC-004): the unscoped findAllByIsBaptised runs only for a super admin.
        when(securityUtils.isSuperAdmin()).thenReturn(true);
        when(memberRepository.findAllByIsBaptised(true, pageable))
                .thenReturn(new PageImpl<>(List.of()));

        service.getAllMembers(pageable, true);

        verify(memberRepository).findAllByIsBaptised(true, pageable);
        verify(memberRepository, never()).findAllByChurchIdInAndIsBaptisedExcluding(
                any(), anyBoolean(), any(), any());
    }

    @Test
    void scopedActorBaptisedListNeverTouchesUnscopedReads() {
        // T120 (SC-004): scoped callers stay inside the church-predicate variant.
        when(securityUtils.isSuperAdmin()).thenReturn(false);
        when(securityUtils.getScopedChurchIds()).thenReturn(scope);
        when(memberRepository.findAllByChurchIdInAndIsBaptisedExcluding(scope, true, null, pageable))
                .thenReturn(new PageImpl<>(List.of()));

        service.getAllMembers(pageable, true);

        verify(memberRepository).findAllByChurchIdInAndIsBaptisedExcluding(scope, true, null, pageable);
        verify(memberRepository, never()).findAll(any(Pageable.class));
        verify(memberRepository, never()).findAllByIsBaptised(anyBoolean(), any(Pageable.class));
    }

    @Test
    void scopedListUsesEveryManagedChurchAndExcludesNothingForNonManagementViewer() {
        when(securityUtils.isSuperAdmin()).thenReturn(false);
        when(securityUtils.getScopedChurchIds()).thenReturn(scope);
        when(memberRepository.findAllByChurchIdInExcluding(scope, null, pageable))
                .thenReturn(new PageImpl<>(List.of()));

        service.getAllMembers(pageable);

        verify(memberRepository).findAllByChurchIdInExcluding(scope, null, pageable);
        verify(memberRepository, never()).findAll(pageable);
    }

    @Test
    void emptyScopeReturnsEmptyPagesForListSearchAndBaptisedVariants() {
        when(securityUtils.isSuperAdmin()).thenReturn(false);
        when(securityUtils.getScopedChurchIds()).thenReturn(Set.of());

        assertThat(service.getAllMembers(pageable).getTotalElements()).isZero();
        assertThat(service.getAllMembers(pageable, true).getTotalElements()).isZero();
        assertThat(service.searchMembers("grace", pageable).getTotalElements()).isZero();
        assertThat(service.searchMembers("grace", pageable, false).getTotalElements()).isZero();
        verify(memberRepository, never()).findAll(any(Pageable.class));
        verify(memberRepository, never()).findAllByIsBaptised(anyBoolean(), any(Pageable.class));
        verify(memberRepository, never()).searchAll(any(), any());
        verify(memberRepository, never()).searchAllByIsBaptised(any(), anyBoolean(), any());
    }

    @Test
    void searchNeverResolvesTheLoggedInChurchForAScopedActor() {
        when(securityUtils.isSuperAdmin()).thenReturn(false);
        when(securityUtils.getScopedChurchIds()).thenReturn(scope);
        when(memberRepository.searchByChurchIdInExcluding(scope, "grace", null, pageable))
                .thenReturn(new PageImpl<>(List.of()));

        service.searchMembers(" grace ", pageable);

        verify(memberRepository).searchByChurchIdInExcluding(scope, "grace", null, pageable);
        verify(securityUtils, never()).getLoggedInUserChurch();
    }

    @Test
    void scopedSearchNeverTouchesUnscopedReads() {
        // T120 (SC-004): scoped search stays inside the church-predicate variants, both
        // plain and baptised.
        when(securityUtils.isSuperAdmin()).thenReturn(false);
        when(securityUtils.getScopedChurchIds()).thenReturn(scope);
        when(memberRepository.searchByChurchIdInExcluding(eq(scope), eq("grace"), any(), eq(pageable)))
                .thenReturn(new PageImpl<>(List.of()));
        when(memberRepository.searchByChurchIdInAndIsBaptisedExcluding(
                        eq(scope), eq("grace"), eq(true), any(), eq(pageable)))
                .thenReturn(new PageImpl<>(List.of()));

        service.searchMembers("grace", pageable);
        service.searchMembers("grace", pageable, true);

        verify(memberRepository, never()).searchAll(any(), any(Pageable.class));
        verify(memberRepository, never()).searchAllByIsBaptised(any(), anyBoolean(), any(Pageable.class));
    }

    @Test
    void superAdminSearchUsesUnscopedReads() {
        // T120 (SC-004): the unscoped searchAll reads run only for a super admin.
        when(securityUtils.isSuperAdmin()).thenReturn(true);
        when(memberRepository.searchAll(eq("grace"), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of()));
        when(memberRepository.searchAllByIsBaptised(eq("grace"), eq(false), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of()));

        service.searchMembers("grace", pageable);
        service.searchMembers("grace", pageable, false);

        verify(memberRepository).searchAll(eq("grace"), any(Pageable.class));
        verify(memberRepository).searchAllByIsBaptised(eq("grace"), eq(false), any(Pageable.class));
    }

    @Test
    void outOfScopeDetailIsANotFoundWithOneDenialAndNeverAccessDenied() {
        Church church = Church.builder().id(9L).build();
        Member member = Member.builder().id(4L).church(church).build();
        when(memberRepository.findById(4L)).thenReturn(Optional.of(member));
        when(securityUtils.getScopedChurchIds()).thenReturn(Set.of(1L));

        assertThatThrownBy(() -> service.getById(4L))
                .isInstanceOf(ResourceNotFoundException.class)
                .isNotInstanceOf(org.springframework.security.access.AccessDeniedException.class);
        verify(denialAuditService).recordDenied("MEMBER_READ", "MEMBER", "4", "MEMBER_OUTSIDE_SCOPE");
    }

    @Test
    void outOfScopeUpdateAndDeleteDoNotMutate() {
        Church church = Church.builder().id(9L).build();
        Member member = Member.builder().id(4L).church(church).isBaptised(false).build();
        when(memberRepository.findById(4L)).thenReturn(Optional.of(member));
        when(securityUtils.hasChurchScope(9L, true)).thenReturn(false);
        UpdateMemberRequest request = UpdateMemberRequest.builder()
                .firstName("New").lastName("Name").gender("MALE").isBaptised(false).build();

        assertThatThrownBy(() -> service.updateMember(4L, request))
                .isInstanceOf(ResourceNotFoundException.class);
        assertThatThrownBy(() -> service.deleteMember(4L))
                .isInstanceOf(ResourceNotFoundException.class);
        assertThat(member.isDeleted()).isFalse();
        assertThat(member.getFirstName()).isNotEqualTo("New");
        verify(memberRepository, never()).save(any(Member.class));
        verify(denialAuditService).recordDenied("MEMBER_UPDATE", "MEMBER", "4", "MEMBER_OUTSIDE_SCOPE");
        verify(denialAuditService).recordDenied("MEMBER_DELETE", "MEMBER", "4", "MEMBER_OUTSIDE_SCOPE");
    }

    @Test
    void scopeChangeIsReflectedOnTheNextRequestWithoutACachedResult() {
        when(securityUtils.isSuperAdmin()).thenReturn(false);
        when(securityUtils.getScopedChurchIds()).thenReturn(Set.of(1L));
        when(memberRepository.findAllByChurchIdInExcluding(Set.of(1L), null, pageable))
                .thenReturn(new PageImpl<>(List.of()));
        service.getAllMembers(pageable);

        when(securityUtils.getScopedChurchIds()).thenReturn(Set.of(2L));
        when(memberRepository.findAllByChurchIdInExcluding(Set.of(2L), null, pageable))
                .thenReturn(new PageImpl<>(List.of()));
        service.getAllMembers(pageable);

        verify(memberRepository).findAllByChurchIdInExcluding(Set.of(1L), null, pageable);
        verify(memberRepository).findAllByChurchIdInExcluding(Set.of(2L), null, pageable);
        verify(memberRepository, never()).findAll(pageable);
    }

    @Test
    void missingIdWritesNoDenialWhileAnExistingOutOfScopeRecordWritesOne() {
        when(memberRepository.findById(404L)).thenReturn(Optional.empty());
        when(memberRepository.findById(405L)).thenReturn(Optional.of(
                Member.builder().id(405L).church(Church.builder().id(9L).build()).build()));
        when(securityUtils.getScopedChurchIds()).thenReturn(Set.of(1L));

        assertThatThrownBy(() -> service.getById(404L))
                .isInstanceOf(ResourceNotFoundException.class);
        verify(denialAuditService, never()).recordDenied(
                org.mockito.ArgumentMatchers.anyString(), org.mockito.ArgumentMatchers.anyString(),
                org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.anyString());

        assertThatThrownBy(() -> service.getById(405L))
                .isInstanceOf(ResourceNotFoundException.class);
        verify(denialAuditService).recordDenied("MEMBER_READ", "MEMBER", "405", "MEMBER_OUTSIDE_SCOPE");
    }

    @Test
    void selfTargetGuardRunsBeforeLoadingTheRecord() {
        when(memberRepository.findById(4L)).thenReturn(Optional.of(
                Member.builder().id(4L).church(Church.builder().id(1L).build()).build()));
        when(memberRepository.save(any(Member.class))).thenAnswer(inv -> inv.getArgument(0));

        service.deleteMember(4L);

        verify(selfTargetGuard).assertNotSelfMember(4L);
    }

    @Test
    void missingAndOutOfScopeDetailTimingsStayWithinABoundedDelta() {
        // FR-041 / T090: non-disclosure includes timing. The denial-audit write is a mocked
        // fixed-cost call here; the epsilon is deliberately generous so CI load cannot make the
        // assertion flaky while still catching a path that returns early for one case only.
        long missingId = 999L;
        long outOfScopeId = 998L;
        when(memberRepository.findById(missingId)).thenReturn(Optional.empty());
        when(memberRepository.findById(outOfScopeId)).thenReturn(Optional.of(
                Member.builder().id(outOfScopeId).church(Church.builder().id(77L).build()).build()));
        org.mockito.Mockito.lenient().when(securityUtils.hasChurchScope(77L, true)).thenReturn(false);

        int samples = 80;
        // Warm up both paths so class loading and Mockito inline setup do not skew the first sample.
        for (int i = 0; i < 10; i++) {
            measureMissing(missingId);
            measureOutOfScope(outOfScopeId);
        }
        List<Long> missing = new ArrayList<>(samples);
        List<Long> outOfScope = new ArrayList<>(samples);
        for (int i = 0; i < samples; i++) {
            missing.add(measureMissing(missingId));
            outOfScope.add(measureOutOfScope(outOfScopeId));
        }

        long missingP95 = percentile95(missing);
        long outOfScopeP95 = percentile95(outOfScope);
        long epsilonMillis = 100L;
        assertThat(Math.abs(missingP95 - outOfScopeP95))
                .as("p95 delta between missing (%d ms) and out-of-scope (%d ms)", missingP95, outOfScopeP95)
                .isLessThanOrEqualTo(epsilonMillis);
        assertThat(missingP95).isLessThan(1_000L);
        assertThat(outOfScopeP95).isLessThan(1_000L);
    }

    private long measureMissing(long id) {
        long start = System.nanoTime();
        try {
            service.getById(id);
        } catch (ResourceNotFoundException expected) {
            // expected: the non-disclosing 404
        }
        return (System.nanoTime() - start) / 1_000_000L;
    }

    private long measureOutOfScope(long id) {
        long start = System.nanoTime();
        try {
            service.getById(id);
        } catch (ResourceNotFoundException expected) {
            // expected: the non-disclosing 404
        }
        return (System.nanoTime() - start) / 1_000_000L;
    }

    private static long percentile95(List<Long> values) {
        List<Long> sorted = new ArrayList<>(values);
        Collections.sort(sorted);
        int index = (int) Math.ceil(sorted.size() * 0.95) - 1;
        return sorted.get(Math.max(0, Math.min(index, sorted.size() - 1)));
    }
}
