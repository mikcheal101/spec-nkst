package com.mikkytrionze.churchmanagement.member.application.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.mikkytrionze.churchmanagement.church.domain.model.Church;
import com.mikkytrionze.churchmanagement.church.domain.repository.ChurchRepository;
import com.mikkytrionze.churchmanagement.member.api.request.MemberRequest;
import com.mikkytrionze.churchmanagement.member.api.request.UpdateMemberRequest;
import com.mikkytrionze.churchmanagement.member.api.response.MemberResponse;
import com.mikkytrionze.churchmanagement.member.domain.enums.Gender;
import com.mikkytrionze.churchmanagement.member.domain.model.BaptismRecord;
import com.mikkytrionze.churchmanagement.member.domain.model.Member;
import com.mikkytrionze.churchmanagement.member.domain.repository.MemberRepository;
import com.mikkytrionze.churchmanagement.member.domain.service.BaptismRecordService;
import com.mikkytrionze.churchmanagement.shared.exception.BadRequestException;
import com.mikkytrionze.churchmanagement.shared.exception.ResourceNotFoundException;
import com.mikkytrionze.churchmanagement.shared.audit.SecurityDenialAuditService;
import com.mikkytrionze.churchmanagement.shared.security.SecurityUtils;
import com.mikkytrionze.churchmanagement.shared.security.SelfTargetGuard;
import com.mikkytrionze.role.application.dto.UserUpdatedEvent;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.security.access.AccessDeniedException;

@ExtendWith(MockitoExtension.class)
class MemberServiceImplTest {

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
    private com.mikkytrionze.churchmanagement.member.domain.gateway.MemberEventPublisher memberEventPublisher;

    @Mock
    private SecurityUtils securityUtils;

    @Mock
    private com.mikkytrionze.churchmanagement.member.infrastructure.messaging.outbox.MemberEventOutbox memberEventOutbox;

    @Mock
    private com.mikkytrionze.churchmanagement.member.infrastructure.credentials.CredentialProvisioningClient credentialProvisioningClient;

    @Mock
    private com.mikkytrionze.churchmanagement.shared.util.PhoneNumberNormalizer phoneNumberNormalizer;

    @Mock
    private org.springframework.transaction.PlatformTransactionManager transactionManager;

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
    private org.springframework.jdbc.core.JdbcTemplate jdbcTemplate;

    @InjectMocks
    private MemberServiceImpl memberService;

    @org.junit.jupiter.api.BeforeEach
    void setUp() {
        lenient().when(phoneNumberNormalizer.normalize(anyString())).thenAnswer(inv -> inv.getArgument(0));
        lenient().when(securityUtils.isSuperAdmin()).thenReturn(false);
        lenient().when(securityUtils.isManagementViewer()).thenReturn(false);
        lenient().when(securityUtils.getScopedChurchIds()).thenReturn(Set.of(1L));
        lenient().when(securityUtils.hasChurchScope(anyLong(), eq(true))).thenReturn(true);
        lenient().when(memberEventOutbox.enqueueMemberCreated(anyLong(), anyString(), anyList()))
                .thenReturn(new com.mikkytrionze.churchmanagement.member.infrastructure.messaging.outbox.MemberEventOutbox.Enqueued(1L, "event-1"));
        lenient().when(memberEventOutbox.enqueueMemberDeleted(anyLong(), any(), any()))
                .thenReturn(new com.mikkytrionze.churchmanagement.member.infrastructure.messaging.outbox.MemberEventOutbox.Enqueued(2L, "event-2"));
        lenient().when(credentialProvisioningClient.provision(anyLong(), anyString(), anyList()))
                .thenReturn(new com.mikkytrionze.churchmanagement.member.infrastructure.credentials.CredentialProvisioningClient.ProvisionResult(
                        "ISSUED", "1234567890", "Temp!Passw0rd1", java.time.Instant.now().plusSeconds(3600), false, null));
        lenient().when(memberRepository.saveAndFlush(any(Member.class))).thenAnswer(inv -> {
            Member member = inv.getArgument(0);
            if (member.getId() == null) member.setId(1L);
            return member;
        });
    }

    @Test
    void shouldGetMemberById() {
        com.mikkytrionze.churchmanagement.church.domain.model.Church church = com.mikkytrionze.churchmanagement.church.domain.model.Church.builder()
                .id(1L)
                .name("Test Church")
                .address("123 Main St")
                .build();
        Member member = Member.builder()
                .id(1L)
                .firstName("John")
                .lastName("Doe")
                .tel("1234567890")
                .gender(com.mikkytrionze.churchmanagement.member.domain.enums.Gender.MALE)
                .church(church)
                .build();

        when(memberRepository.findById(1L)).thenReturn(Optional.of(member));

        com.mikkytrionze.churchmanagement.member.api.response.MemberResponse result = memberService.getById(1L);

        assertNotNull(result);
        assertEquals(1L, result.getId());
        assertEquals("John", result.getFirstName());
    }

    @Test
    void shouldAllowSuperAdminToReadAMemberWithoutAnExplicitScope() {
        when(securityUtils.isSuperAdmin()).thenReturn(true);
        Church church = Church.builder().id(99L).name("Global Church").build();
        Member member = Member.builder()
                .id(7L)
                .firstName("Global")
                .lastName("Admin")
                .tel("08012345678")
                .gender(Gender.MALE)
                .church(church)
                .build();

        when(memberRepository.findById(7L)).thenReturn(Optional.of(member));

        MemberResponse result = memberService.getById(7L);

        assertNotNull(result);
        assertEquals(7L, result.getId());
    }

    @Test
    void shouldThrowNotFoundExceptionWhenMemberNotFound() {
        when(memberRepository.findById(99L)).thenReturn(Optional.empty());

        assertThrows(ResourceNotFoundException.class, () -> memberService.getById(99L));
    }

    @Test
    void shouldThrowIllegalArgumentExceptionWhenIdIsNull() {
        assertThrows(IllegalArgumentException.class, () -> memberService.getById(null));
    }

    @Test
    void shouldSaveMemberWithoutBaptismRecord() {
        com.mikkytrionze.churchmanagement.church.domain.model.Church church = com.mikkytrionze.churchmanagement.church.domain.model.Church.builder()
                .id(1L)
                .name("Test Church")
                .address("123 Main St")
                .build();
        MemberRequest memberRequest = MemberRequest.builder()
                .firstName("John")
                .lastName("Doe")
                .tel("1234567890")
                .gender("MALE")
                .isBaptised(false)
                .emailAddress("john@example.com")
                .churchId(1L)
                .build();

        Member savedMember = Member.builder()
                .id(1L)
                .firstName("John")
                .lastName("Doe")
                .tel("1234567890")
                .gender(com.mikkytrionze.churchmanagement.member.domain.enums.Gender.MALE)
                .isBaptised(false)
                .church(church)
                .emailAddress("john@example.com")
                .build();

        when(churchRepository.findById(1L)).thenReturn(Optional.of(church));

        com.mikkytrionze.churchmanagement.member.api.response.MemberCreateResponse result = memberService.saveMember(memberRequest);

        assertNotNull(result);
        assertEquals(1L, result.getId());
        assertEquals("ISSUED", result.getCredentialStatus());
        verify(baptismRecordService, never()).save(any());
    }

    @Test
    void rejectsNullChurchWithoutSavingPublishingOrProvisioning() {
        MemberRequest memberRequest = MemberRequest.builder()
                .firstName("John")
                .lastName("Doe")
                .tel("1234567890")
                .gender("MALE")
                .isBaptised(false)
                .emailAddress("john@example.com")
                .churchId(null)
                .build();

        BadRequestException error = assertThrows(BadRequestException.class,
                () -> memberService.saveMember(memberRequest));

        assertEquals("MEMBER_CHURCH_REQUIRED", error.getMessage());
        verifyNoInteractions(churchRepository);
        verify(memberRepository, never()).save(any(Member.class));
        verifyNoInteractions(memberEventPublisher);
    }

    @Test
    void rejectsInactiveChurchWithoutSavingPublishingOrProvisioning() {
        Church church = Church.builder()
                .id(1L)
                .name("Test Church")
                .address("123 Main St")
                .status("INACTIVE")
                .build();
        MemberRequest memberRequest = MemberRequest.builder()
                .firstName("John")
                .lastName("Doe")
                .tel("1234567890")
                .gender("MALE")
                .isBaptised(false)
                .emailAddress("john@example.com")
                .churchId(1L)
                .build();
        when(churchRepository.findById(1L)).thenReturn(Optional.of(church));

        BadRequestException error = assertThrows(BadRequestException.class,
                () -> memberService.saveMember(memberRequest));

        assertEquals("MEMBER_CHURCH_INACTIVE", error.getMessage());
        verify(memberRepository, never()).save(any(Member.class));
        verifyNoInteractions(memberEventPublisher);
    }

    @Test
    void shouldSoftDeleteMember() {
        com.mikkytrionze.churchmanagement.church.domain.model.Church church = com.mikkytrionze.churchmanagement.church.domain.model.Church.builder()
                .id(1L)
                .name("Test Church")
                .address("123 Main St")
                .build();
        Long memberId = 1L;
        Member member = Member.builder()
                .id(memberId)
                .firstName("John")
                .lastName("Doe")
                .church(church)
                .build();

        when(memberRepository.findById(memberId)).thenReturn(Optional.of(member));
        when(memberRepository.save(any(Member.class))).thenAnswer(invocation -> invocation.getArgument(0));
        var deacon = com.mikkytrionze.churchmanagement.deacon.domain.model.Deacon.builder()
                .id(11L).member(member).church(church).build();
        var elder = com.mikkytrionze.churchmanagement.elder.domain.model.Elder.builder()
                .id(12L).member(member).church(church).build();
        when(deaconRepository.findByMemberId(memberId)).thenReturn(Optional.of(deacon));
        when(elderRepository.findByMemberId(memberId)).thenReturn(Optional.of(elder));

        memberService.deleteMember(memberId);

        assertTrue(member.isDeleted());
        assertFalse(member.isAdmin());
        verify(memberRepository).save(member);
        verify(deaconRepository).delete(deacon);
        verify(elderRepository).delete(elder);
        verify(memberEventOutbox).enqueueMemberDeleted(memberId, null, null);
        verify(memberEventOutbox).dispatch(2L);
    }

    @Test
    void shouldThrowNotFoundExceptionWhenDeletingNonExistingMember() {
        when(memberRepository.findById(99L)).thenReturn(Optional.empty());

        assertThrows(ResourceNotFoundException.class, () -> memberService.deleteMember(99L));
    }

    @Test
    void shouldThrowExceptionWhenDeletingWithNullId() {
        assertThrows(IllegalArgumentException.class, () -> memberService.deleteMember(null));
    }

    @Test
    void shouldThrowExceptionWhenIdIsZero() {
        assertThrows(IllegalArgumentException.class, () -> memberService.getById(0L));
    }

    @Test
    void shouldSaveMemberWithBaptismRecord() {
        Church church = Church.builder().id(1L).name("Test Church").address("123 Main St").build();
        BaptismRecord baptismRecord = BaptismRecord.builder()
                .id(10L)
                .dateOfBaptism(LocalDate.parse("2024-01-15"))
                .bibleVerse("Mark 16:16")
                .serialNumber(100)
                .baptizedBy("Pastor John")
                .worshipCenter("Main Church")
                .build();

        MemberRequest memberRequest = MemberRequest.builder()
                .firstName("Jane")
                .lastName("Doe")
                .tel("0987654321")
                .gender("FEMALE")
                .isBaptised(true)
                .emailAddress("jane@example.com")
                .churchId(1L)
                .dateOfBaptism(LocalDate.parse("2024-01-15"))
                .bibleVerse("Mark 16:16")
                .serialNumber(100)
                .baptisedBy("Pastor John")
                .worshipCenter("Main Church")
                .build();

        Member savedMember = Member.builder()
                .id(2L)
                .firstName("Jane")
                .lastName("Doe")
                .tel("0987654321")
                .gender(Gender.FEMALE)
                .isBaptised(true)
                .church(church)
                .baptismRecord(baptismRecord)
                .emailAddress("jane@example.com")
                .build();

        when(churchRepository.findById(1L)).thenReturn(Optional.of(church));
        when(baptismRecordService.save(any(BaptismRecord.class))).thenReturn(baptismRecord);
        when(memberRepository.saveAndFlush(any(Member.class))).thenReturn(savedMember);

        com.mikkytrionze.churchmanagement.member.api.response.MemberCreateResponse result = memberService.saveMember(memberRequest);

        assertNotNull(result);
        assertEquals(2L, result.getId());
        assertTrue(result.isBaptised());
        verify(baptismRecordService).save(any(BaptismRecord.class));
    }

    @Test
    void shouldGetAllMembers() {
        Church church = Church.builder().id(1L).name("Test Church").build();
        Member member = Member.builder()
                .id(1L).firstName("John").lastName("Doe")
                .tel("1234567890").gender(Gender.MALE).church(church)
                .build();
        PageRequest pageable = PageRequest.of(0, 20);
        Page<Member> memberPage = new PageImpl<>(List.of(member));

        when(securityUtils.isSuperAdmin()).thenReturn(true);
        when(memberRepository.findAll(pageable)).thenReturn(memberPage);

        Page<MemberResponse> result = memberService.getAllMembers(pageable);

        assertNotNull(result);
        assertEquals(1, result.getTotalElements());
    }

    @Test
    void shouldGetAllChurchMembers() {
        Church church = Church.builder().id(1L).name("Test Church").build();
        Member member = Member.builder()
                .id(1L).firstName("John").lastName("Doe")
                .tel("1234567890").gender(Gender.MALE).church(church)
                .build();
        PageRequest pageable = PageRequest.of(0, 20);
        Page<Member> memberPage = new PageImpl<>(List.of(member));

        when(memberRepository.findAllByChurchIdExcluding(1L, null, pageable)).thenReturn(memberPage);

        Page<MemberResponse> result = memberService.getAllChurchMembers(1L, pageable);

        assertNotNull(result);
        assertEquals(1, result.getTotalElements());
    }

    @Test
    void shouldGetChurchMember() {
        Church church = Church.builder().id(1L).name("Test Church").build();
        Member member = Member.builder()
                .id(2L).firstName("Jane").lastName("Smith")
                .tel("0987654321").gender(Gender.FEMALE).church(church)
                .build();

        when(memberRepository.findById(2L)).thenReturn(Optional.of(member));

        MemberResponse result = memberService.getChurchMember(1L, 2L);

        assertNotNull(result);
        assertEquals(2L, result.getId());
        assertEquals("Jane", result.getFirstName());
    }

    @Test
    void shouldNotFoundWhenDeprecatedChurchMemberChurchIdIsZero() {
        Church church = Church.builder().id(2L).name("Test Church").build();
        Member member = Member.builder()
                .id(2L).firstName("Jane").church(church)
                .tel("0987654321").gender(Gender.FEMALE)
                .build();

        assertThrows(ResourceNotFoundException.class, () -> memberService.getChurchMember(0L, 2L));
    }

    @Test
    void shouldThrowNotFoundExceptionWhenChurchMemberNotFoundInDifferentChurch() {
        Church church2 = Church.builder().id(2L).name("Church 2").build();
        Member member = Member.builder()
                .id(2L).firstName("Jane").church(church2)
                .tel("0987654321").gender(Gender.FEMALE)
                .build();

        when(memberRepository.findById(2L)).thenReturn(Optional.of(member));

        assertThrows(ResourceNotFoundException.class, () -> memberService.getChurchMember(1L, 2L));
    }

    @Test
    void shouldUpdateMemberWithoutBaptismRecord() {
        Church church = Church.builder().id(1L).name("Test Church").build();
        Member existingMember = Member.builder()
                .id(1L).firstName("Old").lastName("Name")
                .tel("1234567890").gender(Gender.MALE).isBaptised(false)
                .church(church).emailAddress("old@example.com")
                .build();
        UpdateMemberRequest updateRequest = UpdateMemberRequest.builder()
                .firstName("New").lastName("Name")
                .gender("MALE")
                .isBaptised(false)
                .build();

        Member updatedMember = Member.builder()
                .id(1L).firstName("New").lastName("Name")
                .tel("1234567890").gender(Gender.MALE).isBaptised(false)
                .church(church).emailAddress("new@example.com")
                .build();

        when(memberRepository.findById(1L)).thenReturn(Optional.of(existingMember));
        when(memberRepository.save(any(Member.class))).thenReturn(updatedMember);

        MemberResponse result = memberService.updateMember(1L, updateRequest);

        assertNotNull(result);
        assertEquals("New", result.getFirstName());
        verify(baptismRecordService, never()).update(any(), any());
    }

    @Test
    void shouldUpdateMemberWithBaptismRecord() {
        Church church = Church.builder().id(1L).name("Test Church").build();
        BaptismRecord existingRecord = BaptismRecord.builder()
                .id(10L).dateOfBaptism(LocalDate.parse("2023-01-01"))
                .bibleVerse("Mark 16:16").serialNumber(1).baptizedBy("Pastor A")
                .worshipCenter("Main Church").build();
        Member existingMember = Member.builder()
                .id(1L).firstName("Old").lastName("Name")
                .tel("1234567890").gender(Gender.MALE).isBaptised(true)
                .church(church).baptismRecord(existingRecord)
                .build();
        UpdateMemberRequest updateRequest = UpdateMemberRequest.builder()
                .firstName("New").lastName("Name")
                .gender("MALE")
                .isBaptised(true)
                .dateOfBaptism(LocalDate.parse("2024-06-01"))
                .bibleVerse("Acts 2:38").serialNumber(2)
                .baptisedBy("Pastor B").worshipCenter("New Church")
                .build();
        BaptismRecord updatedRecord = BaptismRecord.builder()
                .id(10L).dateOfBaptism(LocalDate.parse("2024-06-01"))
                .bibleVerse("Acts 2:38").serialNumber(2).baptizedBy("Pastor B")
                .worshipCenter("New Church").build();

        when(memberRepository.findById(1L)).thenReturn(Optional.of(existingMember));
        when(baptismRecordService.update(eq(10L), any(BaptismRecord.class))).thenReturn(updatedRecord);
        when(memberRepository.save(any(Member.class))).thenAnswer(invocation -> invocation.getArgument(0));

        MemberResponse result = memberService.updateMember(1L, updateRequest);

        assertNotNull(result);
        verify(baptismRecordService).update(eq(10L), any(BaptismRecord.class));
    }

    @Test
    void shouldUpdateMemberWithNewChurch() {
        Church newChurch = Church.builder().id(2L).name("New Church").build();
        Church oldChurch = Church.builder().id(1L).name("Old Church").build();
        Member existingMember = Member.builder()
                .id(1L).firstName("John").lastName("Doe")
                .tel("1234567890").gender(Gender.MALE).isBaptised(false)
                .church(oldChurch).emailAddress("john@example.com")
                .build();
        UpdateMemberRequest updateRequest = UpdateMemberRequest.builder()
                .firstName("John").lastName("Doe")
                .gender("MALE")
                .isBaptised(false)
                .churchId(2L)
                .build();

        var deacon = com.mikkytrionze.churchmanagement.deacon.domain.model.Deacon.builder()
                .id(11L).member(existingMember).church(oldChurch).build();
        var elder = com.mikkytrionze.churchmanagement.elder.domain.model.Elder.builder()
                .id(12L).member(existingMember).church(oldChurch).build();
        when(deaconRepository.findByMemberId(1L)).thenReturn(Optional.of(deacon));
        when(elderRepository.findByMemberId(1L)).thenReturn(Optional.of(elder));
        when(memberRepository.findById(1L)).thenReturn(Optional.of(existingMember));
        when(churchRepository.findById(2L)).thenReturn(Optional.of(newChurch));
        when(memberRepository.save(any(Member.class))).thenAnswer(invocation -> invocation.getArgument(0));

        MemberResponse result = memberService.updateMember(1L, updateRequest);

        assertNotNull(result);
        assertEquals(2L, deacon.getChurch().getId());
        assertEquals(2L, elder.getChurch().getId());
        verify(deaconRepository).save(deacon);
        verify(elderRepository).save(elder);
    }

    @Test
    void shouldFindMemberById() {
        Church church = Church.builder().id(1L).name("Test Church").build();
        Member member = Member.builder()
                .id(1L).firstName("John").lastName("Doe")
                .tel("1234567890").gender(Gender.MALE).church(church)
                .build();

        when(memberRepository.findById(1L)).thenReturn(Optional.of(member));

        Member result = memberService.findMemberById(1L);

        assertNotNull(result);
        assertEquals(1L, result.getId());
        assertEquals("John", result.getFirstName());
    }

    @Test
    void shouldThrowChurchNotFoundExceptionWhenSavingMember() {
        MemberRequest memberRequest = MemberRequest.builder()
                .firstName("John").lastName("Doe")
                .tel("1234567890").gender("MALE")
                .isBaptised(false).emailAddress("john@example.com")
                .churchId(99L).build();

        when(churchRepository.findById(99L)).thenReturn(Optional.empty());

        assertThrows(ResourceNotFoundException.class, () -> memberService.saveMember(memberRequest));
    }

    @Test
    void shouldRejectBlankPhoneAtServiceBoundaryEvenWithValidEmail() {
        MemberRequest memberRequest = MemberRequest.builder()
                .firstName("John")
                .lastName("Doe")
                .tel("   ")
                .gender("MALE")
                .isBaptised(false)
                .emailAddress("John@Example.com")
                .churchId(1L)
                .build();

        com.mikkytrionze.churchmanagement.member.application.validation.MemberContactValidator.ValidationException error =
                assertThrows(
                        com.mikkytrionze.churchmanagement.member.application.validation.MemberContactValidator.ValidationException.class,
                        () -> memberService.saveMember(memberRequest));

        assertEquals("MEMBER_PHONE_REQUIRED", error.getFieldErrors().get("tel"));
        verify(churchRepository, never()).findById(any());
        verify(memberRepository, never()).save(any(Member.class));
        verify(memberRepository, never()).saveAndFlush(any(Member.class));
    }

    @Test
    void shouldRejectNullPhoneAtServiceBoundaryBeforeAnyWrite() {
        MemberRequest memberRequest = MemberRequest.builder()
                .firstName("John")
                .lastName("Doe")
                .tel(null)
                .gender("MALE")
                .isBaptised(false)
                .emailAddress("john@example.com")
                .churchId(1L)
                .build();

        assertThrows(
                com.mikkytrionze.churchmanagement.member.application.validation.MemberContactValidator.ValidationException.class,
                () -> memberService.saveMember(memberRequest));

        verify(churchRepository, never()).findById(any());
        verify(memberRepository, never()).save(any(Member.class));
        verify(memberRepository, never()).saveAndFlush(any(Member.class));
    }

    @Test
    void shouldRejectInvalidPhoneAtServiceBoundaryBeforeAnyWrite() {
        MemberRequest memberRequest = MemberRequest.builder()
                .firstName("John")
                .lastName("Doe")
                .tel("0803ABC0000")
                .gender("MALE")
                .isBaptised(false)
                .emailAddress("john@example.com")
                .churchId(1L)
                .build();

        com.mikkytrionze.churchmanagement.member.application.validation.MemberContactValidator.ValidationException error =
                assertThrows(
                        com.mikkytrionze.churchmanagement.member.application.validation.MemberContactValidator.ValidationException.class,
                        () -> memberService.saveMember(memberRequest));

        assertEquals("MEMBER_PHONE_INVALID", error.getFieldErrors().get("tel"));
        verify(churchRepository, never()).findById(any());
        verify(memberRepository, never()).save(any(Member.class));
        verify(memberRepository, never()).saveAndFlush(any(Member.class));
    }

    @Test
    void shouldThrowChurchNotFoundExceptionWhenUpdatingMember() {
        Church oldChurch = Church.builder().id(1L).name("Old Church").build();
        Member existingMember = Member.builder()
                .id(1L).firstName("John").lastName("Doe")
                .tel("1234567890").gender(Gender.MALE).isBaptised(false)
                .church(oldChurch).emailAddress("john@example.com").build();
        UpdateMemberRequest updateRequest = UpdateMemberRequest.builder()
                .firstName("John").lastName("Doe")
                .gender("MALE").isBaptised(false)
                .churchId(99L).build();

        when(memberRepository.findById(1L)).thenReturn(Optional.of(existingMember));
        when(churchRepository.findById(99L)).thenReturn(Optional.empty());

        assertThrows(ResourceNotFoundException.class, () -> memberService.updateMember(1L, updateRequest));
    }

    @Test
    void shouldFetchProspectiveAdmins() {
        Church church = Church.builder().id(1L).name("Test Church").build();
        Member member = Member.builder()
                .id(1L).firstName("John").lastName("Doe")
                .tel("1234567890").gender(Gender.MALE).church(church)
                .build();
        PageRequest pageable = PageRequest.of(0, 20);
        Page<Member> memberPage = new PageImpl<>(List.of(member));

        when(memberRepository.findAllByChurchIdAndUserTypeChurchAdmin(1L, pageable)).thenReturn(memberPage);

        Page<MemberResponse> result = memberService.fetchProspectiveAdmins(1L, pageable);

        assertNotNull(result);
        assertEquals(1, result.getTotalElements());
        verify(securityUtils).assertChurchScope(1L);
    }

    @Test
    void shouldRejectFetchProspectiveAdminsOutsideChurchScope() {
        PageRequest pageable = PageRequest.of(0, 20);
        doThrow(new AccessDeniedException("Church scope denied")).when(securityUtils).assertChurchScope(9L);

        assertThrows(AccessDeniedException.class, () -> memberService.fetchProspectiveAdmins(9L, pageable));
        verify(memberRepository, never()).findAllByChurchIdAndUserTypeChurchAdmin(anyLong(), any());
    }

    @Test
    void shouldProcessUserUpdatedEvent() {
        Church church = Church.builder().id(1L).name("Test Church").build();
        Member member = Member.builder()
                .id(1L).firstName("John").lastName("Doe")
                .tel("1234567890").gender(Gender.MALE).church(church)
                .build();
        UserUpdatedEvent event = UserUpdatedEvent.builder().memberId(1L).userId(2L).build();

        when(memberRepository.findById(1L)).thenReturn(Optional.of(member));
        when(memberRepository.saveAndFlush(member)).thenReturn(member);

        memberService.processUserUpdatedEvent(event);

        assertEquals(2L, member.getUserId());
        verify(memberRepository).saveAndFlush(member);
    }

    @Test
    void shouldThrowResourceNotFoundWhenProcessingUserUpdatedEventForUnknownMember() {
        UserUpdatedEvent event = UserUpdatedEvent.builder().memberId(99L).userId(2L).build();

        when(memberRepository.findById(99L)).thenReturn(Optional.empty());

        assertThrows(ResourceNotFoundException.class, () -> memberService.processUserUpdatedEvent(event));
    }

    @Test
    void shouldSearchMembers() {
        Church church = Church.builder().id(1L).name("Test Church").build();
        Member member = Member.builder()
                .id(1L).firstName("John").lastName("Doe")
                .tel("1234567890").gender(Gender.MALE).church(church)
                .build();
        PageRequest pageable = PageRequest.of(0, 20);
        Page<Member> memberPage = new PageImpl<>(List.of(member));

        when(memberRepository.searchByChurchIdInExcluding(Set.of(1L), "John", null, pageable))
                .thenReturn(memberPage);

        Page<MemberResponse> result = memberService.searchMembers("John", pageable);

        assertNotNull(result);
        assertEquals(1, result.getTotalElements());
    }

    @Test
    void shouldFilterMembersByBaptismWithinScopedChurches() {
        Church church = Church.builder().id(1L).name("Scoped Church").build();
        Member member = Member.builder()
                .id(1L).firstName("Baptised").lastName("Member")
                .tel("1234567890").gender(Gender.MALE).isBaptised(true).church(church)
                .build();
        PageRequest pageable = PageRequest.of(0, 20);
        Page<Member> memberPage = new PageImpl<>(List.of(member));
        Set<Long> scopedIds = Set.of(1L, 2L);

        when(securityUtils.isSuperAdmin()).thenReturn(false);
        when(securityUtils.getScopedChurchIds()).thenReturn(scopedIds);
        when(memberRepository.findAllByChurchIdInAndIsBaptisedExcluding(scopedIds, true, null, pageable))
                .thenReturn(memberPage);

        Page<MemberResponse> result = memberService.getAllMembers(pageable, true);

        assertEquals(1, result.getTotalElements());
        assertEquals("Baptised", result.getContent().get(0).getFirstName());
        verify(memberRepository).findAllByChurchIdInAndIsBaptisedExcluding(scopedIds, true, null, pageable);
        verify(memberRepository, never()).findAll(pageable);
    }

    @Test
    void shouldReturnEmptyMemberPageWhenPrincipalHasNoChurchScope() {
        PageRequest pageable = PageRequest.of(0, 20);

        when(securityUtils.isSuperAdmin()).thenReturn(false);
        when(securityUtils.getScopedChurchIds()).thenReturn(Set.of());

        Page<MemberResponse> result = memberService.getAllMembers(pageable, false);

        assertEquals(0, result.getTotalElements());
        verify(memberRepository, never()).findAll(any(Pageable.class));
    }

    @Test
    void shouldFilterChurchMembersByBaptism() {
        Church church = Church.builder().id(1L).name("Test Church").build();
        Member member = Member.builder()
                .id(1L).firstName("Non Baptised").lastName("Member")
                .tel("1234567890").gender(Gender.MALE).isBaptised(false).church(church)
                .build();
        PageRequest pageable = PageRequest.of(0, 20);
        Page<Member> memberPage = new PageImpl<>(List.of(member));

        when(memberRepository.findAllByChurchIdAndIsBaptisedExcluding(1L, false, null, pageable))
                .thenReturn(memberPage);

        Page<MemberResponse> result = memberService.getAllChurchMembers(1L, pageable, false);

        assertEquals(1, result.getTotalElements());
        verify(securityUtils).getScopedChurchIds();
        verify(memberRepository).findAllByChurchIdAndIsBaptisedExcluding(1L, false, null, pageable);
    }

    @Test
    void shouldFilterSearchResultsByBaptism() {
        Church church = Church.builder().id(1L).name("Test Church").build();
        Member member = Member.builder()
                .id(1L).firstName("John").lastName("Doe")
                .tel("1234567890").gender(Gender.MALE).isBaptised(true).church(church)
                .build();
        PageRequest pageable = PageRequest.of(0, 20);
        Page<Member> memberPage = new PageImpl<>(List.of(member));

        when(memberRepository.searchByChurchIdInAndIsBaptisedExcluding(Set.of(1L), "John", true, null, pageable))
                .thenReturn(memberPage);

        Page<MemberResponse> result = memberService.searchMembers("John", pageable, true);

        assertEquals(1, result.getTotalElements());
        verify(memberRepository).searchByChurchIdInAndIsBaptisedExcluding(
                Set.of(1L), "John", true, null, pageable);
    }

    @Test
    void shouldRejectBaptismTransitionBeforeAnyMutation() {
        Church church = Church.builder().id(1L).name("Test Church").build();
        Member existingMember = Member.builder()
                .id(1L).firstName("Old").lastName("Name")
                .tel("1234567890").gender(Gender.MALE).isBaptised(false)
                .church(church).build();
        UpdateMemberRequest request = UpdateMemberRequest.builder()
                .firstName("Old").lastName("Name").gender("MALE").churchId(1L)
                .isBaptised(true).build();

        when(memberRepository.findById(1L)).thenReturn(Optional.of(existingMember));

        assertThrows(IllegalArgumentException.class, () -> memberService.updateMember(1L, request));
        assertFalse(existingMember.isBaptised());
        assertNull(existingMember.getBaptismRecord());
        verify(memberRepository, never()).save(any(Member.class));
        verify(baptismRecordService, never()).save(any(BaptismRecord.class));
    }

    @Test
    void shouldCreateBaptismRecordOnNonBaptisedToBaptisedTransition() {
        Church church = Church.builder().id(1L).name("Test Church").build();
        Member existingMember = Member.builder()
                .id(1L).firstName("Old").lastName("Name")
                .tel("1234567890").gender(Gender.MALE).isBaptised(false)
                .church(church).build();
        BaptismRecord savedRecord = BaptismRecord.builder()
                .id(10L).serialNumber(7).dateOfBaptism(LocalDate.of(2024, 1, 1))
                .worshipCenter("Main").bibleVerse("John 3:16").baptizedBy("Pastor").build();
        UpdateMemberRequest request = UpdateMemberRequest.builder()
                .firstName("Old").lastName("Name").gender("MALE").churchId(1L)
                .isBaptised(true).serialNumber(7).dateOfBaptism(LocalDate.of(2024, 1, 1))
                .worshipCenter("Main").bibleVerse("John 3:16").baptisedBy("Pastor").address("Addr")
                .build();

        when(memberRepository.findById(1L)).thenReturn(Optional.of(existingMember));
        when(churchRepository.findById(1L)).thenReturn(Optional.of(church));
        when(baptismRecordService.save(any(BaptismRecord.class))).thenReturn(savedRecord);
        when(memberRepository.save(any(Member.class))).thenAnswer(invocation -> invocation.getArgument(0));

        MemberResponse result = memberService.updateMember(1L, request);

        assertTrue(result.isBaptised());
        assertNotNull(result.getBaptismRecord());
        verify(baptismRecordService).save(any(BaptismRecord.class));
    }

    @Test
    void shouldClearBaptismRecordOnBaptisedToNonBaptisedTransition() {
        Church church = Church.builder().id(1L).name("Test Church").build();
        BaptismRecord existingRecord = BaptismRecord.builder()
                .id(10L).serialNumber(7).dateOfBaptism(LocalDate.of(2024, 1, 1))
                .worshipCenter("Main").bibleVerse("John 3:16").baptizedBy("Pastor").build();
        Member existingMember = Member.builder()
                .id(1L).firstName("Old").lastName("Name")
                .tel("1234567890").gender(Gender.MALE).isBaptised(true)
                .church(church).baptismRecord(existingRecord).build();
        UpdateMemberRequest request = UpdateMemberRequest.builder()
                .firstName("Old").lastName("Name").gender("MALE").churchId(1L)
                .isBaptised(false).build();

        when(memberRepository.findById(1L)).thenReturn(Optional.of(existingMember));
        when(churchRepository.findById(1L)).thenReturn(Optional.of(church));
        when(memberRepository.save(any(Member.class))).thenAnswer(invocation -> invocation.getArgument(0));

        MemberResponse result = memberService.updateMember(1L, request);

        assertFalse(result.isBaptised());
        assertNull(existingMember.getBaptismRecord());
        verify(baptismRecordService, never()).save(any(BaptismRecord.class));
        verify(baptismRecordService, never()).update(anyLong(), any(BaptismRecord.class));
    }

    @Test
    void shouldRejectChurchTransferOutsideScopeBeforeMutation() {
        Church oldChurch = Church.builder().id(1L).name("Old Church").build();
        Church newChurch = Church.builder().id(2L).name("Outside Church").build();
        Member existingMember = Member.builder()
                .id(1L).firstName("John").lastName("Doe")
                .tel("1234567890").gender(Gender.MALE).isBaptised(false)
                .church(oldChurch).build();
        UpdateMemberRequest request = UpdateMemberRequest.builder()
                .firstName("John").lastName("Doe").gender("MALE").churchId(2L)
                .isBaptised(false).build();

        when(memberRepository.findById(1L)).thenReturn(Optional.of(existingMember));
        doThrow(new AccessDeniedException("Church scope denied")).when(securityUtils).assertChurchScope(2L);

        assertThrows(AccessDeniedException.class, () -> memberService.updateMember(1L, request));
        assertEquals(1L, existingMember.getChurch().getId());
        verify(memberRepository, never()).save(any(Member.class));
    }

    @Test
    void searchMembers_usesResolvedScopeInsteadOfASingleLoggedInChurch() {
        when(securityUtils.getScopedChurchIds()).thenReturn(Set.of(7L));
        when(memberRepository.searchByChurchIdInExcluding(eq(Set.of(7L)), eq("grace"), isNull(),
                any(Pageable.class))).thenReturn(new PageImpl<Member>(List.of()));

        memberService.searchMembers("  grace  ", PageRequest.of(0, 10), null);

        verify(memberRepository).searchByChurchIdInExcluding(eq(Set.of(7L)), eq("grace"), isNull(),
                any(Pageable.class));
        verify(memberRepository, never()).searchAll(anyString(), any(Pageable.class));
        verify(securityUtils, never()).getLoggedInUserChurch();
    }

    @Test
    void searchMembers_allowsSuperAdminWithoutAMemberRow() {
        when(securityUtils.isSuperAdmin()).thenReturn(true);
        when(memberRepository.searchAll(eq("08012345678"), any(Pageable.class)))
                .thenReturn(new PageImpl<Member>(List.of()));

        memberService.searchMembers("08012345678", PageRequest.of(0, 10), null);

        verify(memberRepository).searchAll(eq("08012345678"), any(Pageable.class));
        verify(securityUtils, never()).getLoggedInUserChurch();
    }

    @Test
    void shouldRejectDeleteOutsideChurchScopeBeforeSoftDelete() {
        Church church = Church.builder().id(1L).name("Test Church").build();
        Member existingMember = Member.builder()
                .id(1L).firstName("John").lastName("Doe")
                .tel("1234567890").gender(Gender.MALE).church(church)
                .build();

        when(memberRepository.findById(1L)).thenReturn(Optional.of(existingMember));
        when(securityUtils.hasChurchScope(1L, true)).thenReturn(false);

        assertThrows(ResourceNotFoundException.class, () -> memberService.deleteMember(1L));
        assertFalse(existingMember.isDeleted());
        verify(denialAuditService).recordDenied("MEMBER_DELETE", "MEMBER", "1", "MEMBER_OUTSIDE_SCOPE");
        verify(memberRepository, never()).save(any(Member.class));
    }
}
