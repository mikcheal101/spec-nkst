package com.mikkytrionze.churchmanagement.pastor.api;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import com.mikkytrionze.churchmanagement.church.domain.model.Church;
import com.mikkytrionze.churchmanagement.church.domain.service.ChurchService;
import com.mikkytrionze.churchmanagement.member.domain.enums.Gender;
import com.mikkytrionze.churchmanagement.member.domain.model.Member;
import com.mikkytrionze.churchmanagement.member.domain.service.MemberService;
import com.mikkytrionze.churchmanagement.pastor.api.request.PastorRequest;
import com.mikkytrionze.churchmanagement.pastor.application.service.PastorServiceImpl;
import com.mikkytrionze.churchmanagement.pastor.domain.model.Pastor;
import com.mikkytrionze.churchmanagement.pastor.domain.model.PastorRole;
import com.mikkytrionze.churchmanagement.pastor.domain.repository.PastorRepository;
import com.mikkytrionze.churchmanagement.pastor.domain.service.PastorRoleService;
import com.mikkytrionze.churchmanagement.shared.exception.ResourceNotFoundException;
import com.mikkytrionze.churchmanagement.shared.security.SecurityUtils;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class PastorAssignmentContractTest {

    @Mock
    private PastorRepository pastorRepository;

    @Mock
    private ChurchService churchService;

    @Mock
    private PastorRoleService pastorRoleService;

    @Mock
    private MemberService memberService;

    @Mock
    private SecurityUtils securityUtils;

    @InjectMocks
    private PastorServiceImpl pastorService;

    @Test
    void assignRejectsMissingMemberId() {
        PastorRequest request = PastorRequest.builder()
                .churchId(1L).pastorRoleId(1L).memberId(null)
                .build();

        assertThrows(IllegalArgumentException.class,
                () -> pastorService.createPastor(request));
    }

    @Test
    void assignRejectsMissingChurchId() {
        PastorRequest request = PastorRequest.builder()
                .churchId(null).pastorRoleId(1L).memberId(10L)
                .build();

        assertThrows(IllegalArgumentException.class,
                () -> pastorService.createPastor(request));
    }

    @Test
    void assignRejectsMissingRole() {
        PastorRequest request = PastorRequest.builder()
                .churchId(1L).pastorRoleId(null).memberId(10L)
                .build();

        assertThrows(IllegalArgumentException.class,
                () -> pastorService.createPastor(request));
    }

    @Test
    void removalKeepsMemberAndMarksTitleInactive() {
        Member member = Member.builder()
                .id(10L).firstName("John").lastName("Doe")
                .gender(Gender.MALE).tel("1234567890")
                .build();
        Pastor pastor = Pastor.builder().id(1L).member(member).build();

        when(pastorRepository.findById(1L)).thenReturn(Optional.of(pastor));
        when(pastorRepository.save(any(Pastor.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        pastorService.deletePastorById(1L);

        assertTrue(pastor.isDeleted());
        assertSame(member, pastor.getMember());
        verify(memberService, never()).deleteMember(anyLong());
    }

    @Test
    void removalOfUnknownAssignmentFailsClosed() {
        when(pastorRepository.findById(99L)).thenReturn(Optional.empty());

        assertThrows(ResourceNotFoundException.class,
                () -> pastorService.deletePastorById(99L));
    }

    @Test
    void assignToUnknownMemberFailsClosed() {
        Church church = Church.builder().id(1L).name("MAIN CHURCH").build();
        PastorRole role = PastorRole.builder().id(1L).name("Lead Pastor").build();
        when(churchService.findChurchById(1L)).thenReturn(church);
        when(pastorRoleService.findPastorRole(1L)).thenReturn(role);
        when(memberService.findMemberById(10L))
                .thenThrow(new ResourceNotFoundException("Member", 10L));

        PastorRequest request = PastorRequest.builder()
                .churchId(1L).pastorRoleId(1L).memberId(10L)
                .build();

        assertThrows(ResourceNotFoundException.class,
                () -> pastorService.createPastor(request));
    }

    @Test
    void createRejectsUnknownChurchBeforeSave() {
        when(churchService.findChurchById(99L)).thenReturn(null);

        PastorRequest request = PastorRequest.builder()
                .churchId(99L).pastorRoleId(1L).memberId(10L)
                .build();

        assertThrows(ResourceNotFoundException.class,
                () -> pastorService.createPastor(request));
        verify(pastorRepository, never()).save(any(Pastor.class));
    }

    @Test
    void createRejectsNullMemberResultBeforeSave() {
        Church church = Church.builder().id(1L).name("MAIN CHURCH").build();
        PastorRole role = PastorRole.builder().id(1L).name("Lead Pastor").build();
        when(churchService.findChurchById(1L)).thenReturn(church);
        when(pastorRoleService.findPastorRole(1L)).thenReturn(role);
        when(memberService.findMemberById(10L)).thenReturn(null);

        PastorRequest request = PastorRequest.builder()
                .churchId(1L).pastorRoleId(1L).memberId(10L)
                .build();

        assertThrows(ResourceNotFoundException.class,
                () -> pastorService.createPastor(request));
        verify(pastorRepository, never()).save(any(Pastor.class));
    }

    @Test
    void createRejectsNullRoleResultBeforeSave() {
        Church church = Church.builder().id(1L).name("MAIN CHURCH").build();
        when(churchService.findChurchById(1L)).thenReturn(church);
        when(pastorRoleService.findPastorRole(1L)).thenReturn(null);

        PastorRequest request = PastorRequest.builder()
                .churchId(1L).pastorRoleId(1L).memberId(10L)
                .build();

        assertThrows(ResourceNotFoundException.class,
                () -> pastorService.createPastor(request));
        verify(pastorRepository, never()).save(any(Pastor.class));
    }

    @Test
    void updateRejectsUnknownChurchAndKeepsStoredLink() {
        Member member = Member.builder()
                .id(10L).firstName("John").lastName("Doe")
                .gender(Gender.MALE).tel("1234567890")
                .build();
        Church storedChurch = Church.builder().id(1L).name("MAIN CHURCH").build();
        PastorRole role = PastorRole.builder().id(1L).name("Lead Pastor").build();
        Pastor pastor = Pastor.builder()
                .id(1L).member(member).church(storedChurch).pastorRole(role)
                .build();

        when(pastorRepository.findById(1L)).thenReturn(Optional.of(pastor));
        when(pastorRoleService.findPastorRole(1L)).thenReturn(role);
        when(churchService.findChurchById(99L)).thenReturn(null);

        PastorRequest request = PastorRequest.builder()
                .churchId(99L).pastorRoleId(1L).memberId(10L)
                .build();

        assertThrows(ResourceNotFoundException.class,
                () -> pastorService.updatePastor(1L, request));
        verify(pastorRepository, never()).save(any(Pastor.class));
        assertSame(storedChurch, pastor.getChurch());
    }

    @Test
    void updateRejectsMemberMoveBeforeSave() {
        Member member = Member.builder()
                .id(10L).firstName("John").lastName("Doe")
                .gender(Gender.MALE).tel("1234567890")
                .build();
        Church storedChurch = Church.builder().id(1L).name("MAIN CHURCH").build();
        Pastor pastor = Pastor.builder()
                .id(1L).member(member).church(storedChurch)
                .build();

        when(pastorRepository.findById(1L)).thenReturn(Optional.of(pastor));

        PastorRequest request = PastorRequest.builder()
                .churchId(1L).pastorRoleId(1L).memberId(11L)
                .build();

        assertThrows(IllegalArgumentException.class,
                () -> pastorService.updatePastor(1L, request));
        verify(pastorRepository, never()).save(any(Pastor.class));
        assertEquals(10L, pastor.getMember().getId());
    }
}
