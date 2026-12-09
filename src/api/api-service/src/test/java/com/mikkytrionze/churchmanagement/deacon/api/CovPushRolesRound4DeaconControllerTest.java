package com.mikkytrionze.churchmanagement.deacon.api;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.mikkytrionze.churchmanagement.deacon.domain.service.DeaconService;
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
 * Round-4 coverage push for {@link DeaconController}: null-query search logging branch
 * and query delegation to {@link DeaconService}.
 */
@ExtendWith(MockitoExtension.class)
class CovPushRolesRound4DeaconControllerTest {

    @Mock
    private DeaconService deaconService;

    @InjectMocks
    private DeaconController deaconController;

    @Test
    void searchWithNullQueryDelegatesToService() {
        Pageable pageable = PageRequest.of(0, 20);
        Page<MemberResponse> empty = new PageImpl<>(List.of(), pageable, 0);
        when(deaconService.searchProspectiveDeacons(null, pageable)).thenReturn(empty);

        ResponseEntity<Page<MemberResponse>> response = deaconController.search(null, pageable);

        assertNotNull(response);
        assertEquals(HttpStatus.OK, response.getStatusCode());
        assertNotNull(response.getBody());
        assertEquals(0, response.getBody().getTotalElements());
        verify(deaconService).searchProspectiveDeacons(null, pageable);
    }

    @Test
    void searchWithQueryReturnsMatches() {
        Pageable pageable = PageRequest.of(0, 20);
        MemberResponse match = MemberResponse.builder().id(1L).firstName("John").lastName("Doe").build();
        Page<MemberResponse> page = new PageImpl<>(List.of(match), pageable, 1);
        when(deaconService.searchProspectiveDeacons("John", pageable)).thenReturn(page);

        ResponseEntity<Page<MemberResponse>> response = deaconController.search("John", pageable);

        assertNotNull(response);
        assertEquals(HttpStatus.OK, response.getStatusCode());
        assertNotNull(response.getBody());
        assertEquals(1, response.getBody().getTotalElements());
        assertEquals("John", response.getBody().getContent().getFirst().getFirstName());
        verify(deaconService).searchProspectiveDeacons("John", pageable);
    }
}
