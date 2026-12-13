package com.mikkytrionze.churchmanagement.member.application.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.mikkytrionze.churchmanagement.church.domain.model.Church;
import com.mikkytrionze.churchmanagement.church.domain.repository.ChurchRepository;
import com.mikkytrionze.churchmanagement.member.api.request.UpdateMemberRequest;
import com.mikkytrionze.churchmanagement.member.domain.enums.Gender;
import com.mikkytrionze.churchmanagement.member.domain.model.BaptismRecord;
import com.mikkytrionze.churchmanagement.member.domain.model.Member;
import com.mikkytrionze.churchmanagement.member.domain.repository.MemberRepository;
import com.mikkytrionze.churchmanagement.member.domain.service.BaptismRecordService;
import com.mikkytrionze.churchmanagement.member.infrastructure.messaging.outbox.MemberEventOutbox;
import com.mikkytrionze.churchmanagement.shared.security.SecurityUtils;
import java.time.LocalDate;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/**
 * T076 - null means no change for baptism columns: a first-name-only patch
 * on a baptised member keeps every stored baptism column.
 */
@ExtendWith(MockitoExtension.class)
class MemberBaptismNullGuardTest {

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

    @Test
    void firstNameOnlyPatchKeepsBaptismColumns() {
        Church church = Church.builder().id(7L).name("Home").status("ACTIVE").build();
        LocalDate date = LocalDate.of(2024, 3, 9);
        BaptismRecord stored = BaptismRecord.builder().id(1L).serialNumber(5)
                .dateOfBaptism(date).worshipCenter("Chapel").bibleVerse("Ps 23")
                .baptizedBy("Pastor").remark("Kept").build();
        Member saved = Member.builder().id(3L).firstName("Old").lastName("Doe")
                .tel("08030000000").gender(Gender.MALE).isBaptised(true)
                .church(church).baptismRecord(stored).build();
        UpdateMemberRequest req = UpdateMemberRequest.builder().firstName("New")
                .lastName("Doe").gender("MALE").churchId(7L).isBaptised(true).build();
        when(churchRepository.findById(7L)).thenReturn(Optional.of(church));
        when(baptismRecordService.update(eq(1L), any()))
                .thenAnswer(inv -> inv.getArgument(1));
        when(memberRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        support.updateMember(saved, req);

        assertEquals("New", saved.getFirstName());
        assertEquals("Chapel", saved.getBaptismRecord().getWorshipCenter());
        assertEquals(date, saved.getBaptismRecord().getDateOfBaptism());
        assertEquals(5, saved.getBaptismRecord().getSerialNumber());
        assertEquals("Ps 23", saved.getBaptismRecord().getBibleVerse());
        assertEquals("Pastor", saved.getBaptismRecord().getBaptizedBy());
        assertEquals("Kept", saved.getBaptismRecord().getRemark());
        verify(baptismRecordService).update(eq(1L), argThat(merged ->
                "Chapel".equals(merged.getWorshipCenter())
                        && "Pastor".equals(merged.getBaptizedBy())));
    }
}
