package com.mikkytrionze.churchmanagement.elder.api;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.mikkytrionze.churchmanagement.elder.domain.service.ElderService;
import com.mikkytrionze.churchmanagement.member.api.response.MemberResponse;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

/**
 * Round-4 coverage push for {@link ElderController}: null-query search logging branch
 * and query delegation to {@link ElderService}.
 */
@ExtendWith(MockitoExtension.class)
class CovPushRolesRound4ElderControllerTest {

    @Mock
    private ElderService elderService;

    @InjectMocks
    private ElderController elderController;

    @Test
    void searchWithNullQueryDelegatesToService() {
        Pageable pageable = PageRequest.of(0, 20);
        Page<MemberResponse> empty = new PageImpl<>(List.of(), pageable, 0);
        when(elderService.searchEligibleMembersForElder(null, pageable)).thenReturn(empty);

        ResponseEntity<Page<MemberResponse>> response = elderController.search(null, pageable);

        assertNotNull(response);
        assertEquals(HttpStatus.OK, response.getStatusCode());
        assertNotNull(response.getBody());
        assertEquals(0, response.getBody().getTotalElements());
        verify(elderService).searchEligibleMembersForElder(null, pageable);
    }

    @Test
    void searchWithQueryReturnsMatches() {
        Pageable pageable = PageRequest.of(0, 20);
        MemberResponse match = MemberResponse.builder().id(1L).firstName("John").lastName("Doe").build();
        Page<MemberResponse> page = new PageImpl<>(List.of(match), pageable, 1);
        when(elderService.searchEligibleMembersForElder("John", pageable)).thenReturn(page);

        ResponseEntity<Page<MemberResponse>> response = elderController.search("John", pageable);

        assertNotNull(response);
        assertEquals(HttpStatus.OK, response.getStatusCode());
        assertNotNull(response.getBody());
        assertEquals(1, response.getBody().getTotalElements());
        assertEquals("John", response.getBody().getContent().getFirst().getFirstName());
        verify(elderService).searchEligibleMembersForElder("John", pageable);
    }
}
