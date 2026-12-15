package com.mikkytrionze.churchmanagement.member.application.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.mikkytrionze.churchmanagement.church.domain.model.Church;
import com.mikkytrionze.churchmanagement.church.domain.repository.ChurchRepository;
import com.mikkytrionze.churchmanagement.deacon.domain.model.Deacon;
import com.mikkytrionze.churchmanagement.elder.domain.model.Elder;
import com.mikkytrionze.churchmanagement.member.api.request.UpdateMemberRequest;
import com.mikkytrionze.churchmanagement.member.domain.enums.Gender;
import com.mikkytrionze.churchmanagement.member.domain.model.Member;
import com.mikkytrionze.churchmanagement.member.domain.repository.MemberRepository;
import com.mikkytrionze.churchmanagement.member.domain.service.BaptismRecordService;
import com.mikkytrionze.churchmanagement.member.infrastructure.messaging.outbox.MemberEventOutbox;
import com.mikkytrionze.churchmanagement.shared.exception.ResourceNotFoundException;
import com.mikkytrionze.churchmanagement.shared.security.SecurityUtils;
import com.mikkytrionze.role.application.dto.UserUpdatedEvent;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/**
 * ASD-STE100: direct branch cover for {@link MemberUpdateSupport} lifecycle flows —
 * soft-delete role cleanup, role-sync guards, user-event reconciliation.
 */
@ExtendWith(MockitoExtension.class)
class MemberUpdateSupportLifecycleBranchTest {

    @Mock private MemberRepository memberRepository;
    @Mock private BaptismRecordService baptismRecordService;
    @Mock private ChurchRepository churchRepository;
    @Mock private SecurityUtils securityUtils;
    @Mock private MemberEventOutbox memberEventOutbox;
    @Mock private com.mikkytrionze.churchmanagement.deacon.domain.repository.DeaconRepository deaconRepository;
    @Mock private com.mikkytrionze.churchmanagement.elder.domain.repository.ElderRepository elderRepository;
    @Mock private MemberScopeGuardSupport scopeGuard;
    @Mock private MemberSearchOutboxSupport outboxSupport;

    private MemberUpdateSupport support;

    @BeforeEach
    void setUp() {
        support = new MemberUpdateSupport(memberRepository, baptismRecordService,
                churchRepository, securityUtils, memberEventOutbox, deaconRepository,
                elderRepository, scopeGuard, outboxSupport);
    }

    private static Member member(Long id) {
        Church home = Church.builder().id(7L).name("Home").status("ACTIVE").build();
        return Member.builder().id(id).firstName("Ada").lastName("Obi")
                .tel("08030000000").gender(Gender.MALE).isBaptised(false)
                .isAdmin(true).userId(11L).church(home).build();
    }

    @Test
    void softDeleteFlagsMemberAndCleansRoleRows() {
        Member saved = member(3L);
        Deacon deacon = Deacon.builder().member(saved).church(saved.getChurch()).build();
        Elder elder = Elder.builder().member(saved).church(saved.getChurch()).build();
        when(memberRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        when(deaconRepository.findByMemberId(3L)).thenReturn(Optional.of(deacon));
        when(elderRepository.findByMemberId(3L)).thenReturn(Optional.of(elder));
        MemberEventOutbox.Enqueued enqueued = new MemberEventOutbox.Enqueued(9L, "evt-9");
        when(memberEventOutbox.enqueueMemberDeleted(3L, 11L, "08030000000"))
                .thenReturn(enqueued);

        assertEquals(enqueued, support.softDelete(saved));

        assertTrue(saved.isDeleted());
        assertFalse(saved.isAdmin());
        verify(scopeGuard).assertMemberWritable(saved, "MEMBER_DELETE");
        verify(deaconRepository).delete(deacon);
        verify(elderRepository).delete(elder);
        verify(outboxSupport).enqueueDelete(saved);
        verify(memberEventOutbox).enqueueMemberDeleted(3L, 11L, "08030000000");
    }

    @Test
    void softDeleteSkipsRoleCleanupWhenNoRoleRows() {
        Member saved = member(3L);
        when(memberRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        when(deaconRepository.findByMemberId(3L)).thenReturn(Optional.empty());
        when(elderRepository.findByMemberId(3L)).thenReturn(Optional.empty());
        MemberEventOutbox.Enqueued enqueued = new MemberEventOutbox.Enqueued(null, "evt-x");
        when(memberEventOutbox.enqueueMemberDeleted(3L, 11L, "08030000000"))
                .thenReturn(enqueued);

        assertEquals(enqueued, support.softDelete(saved));

        assertTrue(saved.isDeleted());
        verify(deaconRepository, never()).delete(any());
        verify(elderRepository, never()).delete(any());
        verify(outboxSupport).enqueueDelete(saved);
    }

    @Test
    void updateSkipsRoleSyncWhenMemberIdIsNull() {
        Church home = Church.builder().id(7L).name("Home").status("ACTIVE").build();
        Church away = Church.builder().id(9L).name("Away").status("ACTIVE").build();
        Member saved = member(null);
        saved.setChurch(home);
        when(churchRepository.findById(9L)).thenReturn(Optional.of(away));
        when(memberRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        UpdateMemberRequest req = UpdateMemberRequest.builder().firstName("Ada")
                .lastName("Obi").gender("MALE").churchId(9L).isBaptised(false).build();

        support.updateMember(saved, req);

        assertEquals(away, saved.getChurch());
        verify(deaconRepository, never()).findByMemberId(any());
        verify(elderRepository, never()).findByMemberId(any());
    }

    @Test
    void processUserUpdatedEventLinksUser() {
        Member saved = member(8L);
        when(memberRepository.findById(8L)).thenReturn(Optional.of(saved));

        support.processUserUpdatedEvent(
                UserUpdatedEvent.builder().memberId(8L).userId(42L).build());

        assertEquals(42L, saved.getUserId());
        verify(memberRepository).saveAndFlush(saved);
    }

    @Test
    void processUserUpdatedEventThrowsWhenMissing() {
        when(memberRepository.findById(8L)).thenReturn(Optional.empty());

        assertThrows(ResourceNotFoundException.class, () -> support.processUserUpdatedEvent(
                UserUpdatedEvent.builder().memberId(8L).userId(42L).build()));
        verify(memberRepository, never()).saveAndFlush(any());
    }
}
