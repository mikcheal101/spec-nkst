package com.mikkytrionze.churchmanagement.member.application.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.mikkytrionze.churchmanagement.church.domain.model.Church;
import com.mikkytrionze.churchmanagement.church.domain.repository.ChurchRepository;
import com.mikkytrionze.churchmanagement.deacon.domain.model.Deacon;
import com.mikkytrionze.churchmanagement.elder.domain.model.Elder;
import com.mikkytrionze.churchmanagement.member.api.request.UpdateMemberRequest;
import com.mikkytrionze.churchmanagement.member.domain.enums.Gender;
import com.mikkytrionze.churchmanagement.member.domain.model.BaptismRecord;
import com.mikkytrionze.churchmanagement.member.domain.model.Member;
import com.mikkytrionze.churchmanagement.member.domain.repository.MemberRepository;
import com.mikkytrionze.churchmanagement.member.domain.service.BaptismRecordService;
import com.mikkytrionze.churchmanagement.member.infrastructure.messaging.outbox.MemberEventOutbox;
import com.mikkytrionze.churchmanagement.shared.exception.ResourceNotFoundException;
import com.mikkytrionze.churchmanagement.shared.security.SecurityUtils;
import java.time.LocalDate;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/**
 * ASD-STE100: direct branch cover for {@link MemberUpdateSupport} update flows —
 * scope gating, church moves, baptism persist/backfill edges.
 */
@ExtendWith(MockitoExtension.class)
class MemberUpdateSupportUpdateBranchTest {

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
        lenient().when(memberRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        lenient().when(deaconRepository.findByMemberId(any())).thenReturn(Optional.empty());
        lenient().when(elderRepository.findByMemberId(any())).thenReturn(Optional.empty());
    }

    private static Church church(long id) {
        return Church.builder().id(id).name("Home").status("ACTIVE").build();
    }

    private static Member member(Long id, Church church, BaptismRecord record, boolean baptised) {
        return Member.builder().id(id).firstName("Old").lastName("Doe")
                .tel("08030000000").gender(Gender.MALE).isBaptised(baptised)
                .church(church).baptismRecord(record).build();
    }

    private static BaptismRecord storedRecord(Long id) {
        return BaptismRecord.builder().id(id).serialNumber(5)
                .dateOfBaptism(LocalDate.of(2024, 3, 9)).worshipCenter("Chapel")
                .bibleVerse("Ps 23").baptizedBy("Pastor").remark("Kept").build();
    }

    private static UpdateMemberRequest baptisedRequest(Long churchId) {
        return UpdateMemberRequest.builder().firstName("Ada").lastName("Obi")
                .gender("MALE").churchId(churchId).isBaptised(true).serialNumber(5)
                .dateOfBaptism(LocalDate.of(2024, 3, 9)).worshipCenter("Chapel")
                .bibleVerse("Ps 23").baptisedBy("Pastor").build();
    }

    @Test
    void updateSkipsScopeAndChurchMoveWhenChurchIdNull() {
        Church home = church(7L);
        Member saved = member(3L, home, storedRecord(1L), true);
        UpdateMemberRequest req = UpdateMemberRequest.builder().firstName("New")
                .lastName("Doe").gender("MALE").isBaptised(null).build();

        var response = support.updateMember(saved, req);

        assertEquals("New", saved.getFirstName());
        assertNull(saved.getBaptismRecord());
        assertEquals(3L, response.getId());
        verify(securityUtils, never()).assertChurchScope(any());
        verify(churchRepository, never()).findById(any());
        verify(scopeGuard).assertMemberWritable(saved, "MEMBER_UPDATE");
        verify(outboxSupport).enqueueUpsert(saved);
    }

    @Test
    void updateMovesChurchAndSyncsRoleRows() {
        Church home = church(7L);
        Church away = church(9L);
        Member saved = member(3L, home, null, false);
        Deacon deacon = Deacon.builder().member(saved).church(home).build();
        Elder elder = Elder.builder().member(saved).church(home).build();
        when(deaconRepository.findByMemberId(3L)).thenReturn(Optional.of(deacon));
        when(elderRepository.findByMemberId(3L)).thenReturn(Optional.of(elder));
        when(churchRepository.findById(9L)).thenReturn(Optional.of(away));
        UpdateMemberRequest req = UpdateMemberRequest.builder().firstName("Ada")
                .lastName("Obi").gender("MALE").churchId(9L).isBaptised(false).build();

        support.updateMember(saved, req);

        assertEquals(away, saved.getChurch());
        assertEquals(away, deacon.getChurch());
        assertEquals(away, elder.getChurch());
        verify(securityUtils).assertChurchScope(9L);
        verify(deaconRepository).save(deacon);
        verify(elderRepository).save(elder);
    }

    @Test
    void updateThrowsWhenChurchMissing() {
        Member saved = member(3L, church(7L), null, false);
        when(churchRepository.findById(99L)).thenReturn(Optional.empty());
        UpdateMemberRequest req = UpdateMemberRequest.builder().firstName("Ada")
                .lastName("Obi").gender("MALE").churchId(99L).isBaptised(false).build();

        assertThrows(ResourceNotFoundException.class, () -> support.updateMember(saved, req));
    }

    @Test
    void updateSavesBaptismWhenExistingIsNull() {
        Member saved = member(3L, church(7L), null, false);
        when(baptismRecordService.save(any())).thenAnswer(inv -> inv.getArgument(0));

        support.updateMember(saved, baptisedRequest(null));

        assertEquals("Chapel", saved.getBaptismRecord().getWorshipCenter());
        assertNull(saved.getBaptismRecord().getRemark());
        verify(baptismRecordService).save(any());
        verify(baptismRecordService, never()).update(any(), any());
    }

    @Test
    void updateSavesBaptismWhenExistingIdIsNull() {
        Member saved = member(3L, church(7L), new BaptismRecord(), false);
        when(baptismRecordService.save(any())).thenAnswer(inv -> inv.getArgument(0));
        UpdateMemberRequest req = baptisedRequest(null).toBuilder().remark("Note").build();

        support.updateMember(saved, req);

        assertEquals("Note", saved.getBaptismRecord().getRemark());
        verify(baptismRecordService).save(any());
        verify(baptismRecordService, never()).update(any(), any());
    }

    @Test
    void updateUpdatesBaptismWhenExistingHasId() {
        Member saved = member(3L, church(7L), storedRecord(1L), true);
        when(baptismRecordService.update(eq(1L), any()))
                .thenAnswer(inv -> inv.getArgument(1));

        support.updateMember(saved, baptisedRequest(null).toBuilder().remark("New").build());

        assertEquals("New", saved.getBaptismRecord().getRemark());
        assertEquals("Chapel", saved.getBaptismRecord().getWorshipCenter());
        verify(baptismRecordService, never()).save(any());
        verify(baptismRecordService).update(eq(1L), any());
    }

    @Test
    void updateBackfillsNullKeysButKeepsExplicitValues() {
        Member saved = member(3L, church(7L), storedRecord(1L), true);
        when(baptismRecordService.update(eq(1L), any()))
                .thenAnswer(inv -> inv.getArgument(1));
        UpdateMemberRequest req = UpdateMemberRequest.builder().firstName("Ada")
                .lastName("Obi").gender("MALE").isBaptised(true).serialNumber(9)
                .baptisedBy("Reverend").build();

        support.updateMember(saved, req);

        assertEquals(9, saved.getBaptismRecord().getSerialNumber());
        assertEquals("Reverend", saved.getBaptismRecord().getBaptizedBy());
        assertEquals("Chapel", saved.getBaptismRecord().getWorshipCenter());
        assertEquals(LocalDate.of(2024, 3, 9), saved.getBaptismRecord().getDateOfBaptism());
        assertEquals("Ps 23", saved.getBaptismRecord().getBibleVerse());
        assertEquals("Kept", saved.getBaptismRecord().getRemark());
    }

    @Test
    void updateRejectsBaptisedStateWithoutRecord() {
        Member saved = member(3L, church(7L), null, false);
        UpdateMemberRequest req = UpdateMemberRequest.builder().firstName("Ada")
                .lastName("Obi").gender("MALE").isBaptised(true).build();

        assertThrows(IllegalArgumentException.class, () -> support.updateMember(saved, req));
        verify(memberRepository, never()).save(any());
    }
}
