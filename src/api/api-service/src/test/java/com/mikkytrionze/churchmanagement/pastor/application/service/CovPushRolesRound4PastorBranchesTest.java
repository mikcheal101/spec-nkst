package com.mikkytrionze.churchmanagement.pastor.application.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.mikkytrionze.churchmanagement.church.domain.model.Church;
import com.mikkytrionze.churchmanagement.church.domain.service.ChurchService;
import com.mikkytrionze.churchmanagement.member.domain.enums.Gender;
import com.mikkytrionze.churchmanagement.member.domain.model.Member;
import com.mikkytrionze.churchmanagement.member.domain.service.MemberService;
import com.mikkytrionze.churchmanagement.pastor.api.request.PastorRequest;
import com.mikkytrionze.churchmanagement.pastor.api.response.PastorResponse;
import com.mikkytrionze.churchmanagement.pastor.domain.model.Pastor;
import com.mikkytrionze.churchmanagement.pastor.domain.model.PastorRole;
import com.mikkytrionze.churchmanagement.pastor.domain.repository.PastorRepository;
import com.mikkytrionze.churchmanagement.pastor.domain.repository.PastorRoleRepository;
import com.mikkytrionze.churchmanagement.pastor.domain.service.PastorRoleService;
import com.mikkytrionze.churchmanagement.pastor.infrastructure.database.PastorRoleSeeder;
import com.mikkytrionze.churchmanagement.search.application.service.SearchOutboxService;
import com.mikkytrionze.churchmanagement.search.domain.model.SearchEntityType;
import com.mikkytrionze.churchmanagement.shared.security.SecurityUtils;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

/**
 * Round-4 coverage push for {@link PastorServiceImpl} search-outbox enqueue branches
 * and {@link PastorRoleSeeder} seed/skip branches.
 */
@ExtendWith(MockitoExtension.class)
class CovPushRolesRound4PastorBranchesTest {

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

    @Mock
    private SearchOutboxService searchOutboxService;

    @Mock
    private PastorRoleRepository pastorRoleRepository;

    @InjectMocks
    private PastorServiceImpl pastorService;

    private Member member(Long id) {
        return Member.builder().id(id).firstName("John").lastName("Doe").middleName("M")
                .emailAddress("john@test.com").gender(Gender.MALE).tel("1234567890").build();
    }

    private PastorRequest request() {
        return PastorRequest.builder().churchId(1L).pastorRoleId(1L).memberId(10L).build();
    }

    @Test
    void createPastorEnqueuesSearchOutbox() {
        Church church = Church.builder().id(1L).name("MAIN CHURCH").build();
        PastorRole role = PastorRole.builder().id(1L).name("Lead Pastor").build();
        when(churchService.findChurchById(1L)).thenReturn(church);
        when(pastorRoleService.findPastorRole(1L)).thenReturn(role);
        when(memberService.findMemberById(10L)).thenReturn(member(10L));
        when(pastorRepository.save(any(Pastor.class))).thenAnswer(i -> i.getArgument(0));
        ReflectionTestUtils.setField(pastorService, "searchOutboxService", searchOutboxService);

        PastorResponse result = pastorService.createPastor(request());

        assertNotNull(result);
        assertEquals("John", result.getFirstName());
        verify(searchOutboxService).enqueueUpsert(
                eq(SearchEntityType.MEMBER), eq(10L), anyLong(), isNull());
    }

    @Test
    void updatePastorEnqueuesSearchOutbox() {
        Church church = Church.builder().id(1L).name("CHURCH").build();
        PastorRole role = PastorRole.builder().id(1L).name("Role").build();
        Member existing = member(10L);
        Pastor pastor = Pastor.builder().id(1L).member(existing).church(church).pastorRole(role).build();
        when(pastorRepository.findById(1L)).thenReturn(Optional.of(pastor));
        when(churchService.findChurchById(1L)).thenReturn(church);
        when(pastorRoleService.findPastorRole(1L)).thenReturn(role);
        when(pastorRepository.save(any(Pastor.class))).thenAnswer(i -> i.getArgument(0));
        ReflectionTestUtils.setField(pastorService, "searchOutboxService", searchOutboxService);

        PastorResponse result = pastorService.updatePastor(1L, request());

        assertNotNull(result);
        verify(searchOutboxService).enqueueUpsert(
                eq(SearchEntityType.MEMBER), eq(10L), anyLong(), isNull());
    }

    @Test
    void deletePastorSkipsOutboxWhenMemberMissing() {
        Pastor pastor = Pastor.builder().id(1L).member(null).build();
        when(pastorRepository.findById(1L)).thenReturn(Optional.of(pastor));
        when(pastorRepository.save(any(Pastor.class))).thenAnswer(i -> i.getArgument(0));
        ReflectionTestUtils.setField(pastorService, "searchOutboxService", searchOutboxService);

        pastorService.deletePastorById(1L);

        assertTrue(pastor.isDeleted());
        verify(searchOutboxService, never()).enqueueUpsert(any(), any(), anyLong(), any());
    }

    @Test
    void seederSeedsDefaultRolesWhenEmpty() throws Exception {
        when(pastorRoleRepository.count()).thenReturn(0L);
        when(pastorRoleRepository.save(any(PastorRole.class))).thenAnswer(i -> i.getArgument(0));

        ((org.springframework.boot.CommandLineRunner) org.springframework.test.util.ReflectionTestUtils.invokeMethod(new PastorRoleSeeder(), "seedPastorRole", pastorRoleRepository)).run();

        ArgumentCaptor<PastorRole> captor = ArgumentCaptor.forClass(PastorRole.class);
        verify(pastorRoleRepository, org.mockito.Mockito.times(4)).save(captor.capture());
        assertEquals("Senior Pastor", captor.getAllValues().get(0).getName());
        verify(pastorRoleRepository, org.mockito.Mockito.times(4)).save(any(PastorRole.class));
    }

    @Test
    void seederSkipsWhenRolesExist() throws Exception {
        when(pastorRoleRepository.count()).thenReturn(4L);

        ((org.springframework.boot.CommandLineRunner) org.springframework.test.util.ReflectionTestUtils.invokeMethod(new PastorRoleSeeder(), "seedPastorRole", pastorRoleRepository)).run();

        verify(pastorRoleRepository, never()).save(any(PastorRole.class));
    }

    @Test
    void seededRoleNamesCoverAllDefaults() throws Exception {
        when(pastorRoleRepository.count()).thenReturn(0L);
        when(pastorRoleRepository.save(any(PastorRole.class))).thenAnswer(i -> i.getArgument(0));

        ((org.springframework.boot.CommandLineRunner) org.springframework.test.util.ReflectionTestUtils.invokeMethod(new PastorRoleSeeder(), "seedPastorRole", pastorRoleRepository)).run();

        ArgumentCaptor<PastorRole> captor = ArgumentCaptor.forClass(PastorRole.class);
        verify(pastorRoleRepository, org.mockito.Mockito.times(4)).save(captor.capture());
        List<String> names = captor.getAllValues().stream().map(PastorRole::getName).toList();
        assertTrue(names.containsAll(
                List.of("Senior Pastor", "Associate Pastor", "Youth Pastor", "Children Pastor")));
    }
}
