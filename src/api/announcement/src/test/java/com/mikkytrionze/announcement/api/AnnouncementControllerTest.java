package com.mikkytrionze.announcement.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.mikkytrionze.announcement.api.request.CreateAnnouncementRequest;
import com.mikkytrionze.announcement.api.request.UpdateAnnouncementRequest;
import com.mikkytrionze.announcement.api.response.AnnouncementResponse;
import com.mikkytrionze.announcement.domain.model.Priority;
import com.mikkytrionze.announcement.domain.service.AnnouncementService;
import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;

/** T103 - every announcement endpoint maps to the service and preserves the HTTP contract. */
class AnnouncementControllerTest {

    private AnnouncementService service;
    private AnnouncementController controller;
    private Authentication authentication;

    @BeforeEach
    void setUp() {
        service = mock(AnnouncementService.class);
        controller = new AnnouncementController(service);
        authentication = mock(Authentication.class);
    }

    private AnnouncementResponse response() {
        return AnnouncementResponse.builder()
                .id(7L)
                .title("t")
                .content("c")
                .priority("HIGH")
                .expiresAt(LocalDateTime.of(2026, 12, 31, 10, 0))
                .build();
    }

    @Test
    void listReturnsOkWithTheServicePage() {
        Page<AnnouncementResponse> page = new PageImpl<>(List.of(response()));
        when(service.fetchAnnouncements(any(), eq(authentication))).thenReturn(page);

        var result = controller.announcements(PageRequest.of(0, 20), authentication);

        assertThat(result.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(result.getBody()).isSameAs(page);
    }

    @Test
    void singleAnnouncementReturnsOk() {
        when(service.findById(7L, authentication)).thenReturn(response());

        var result = controller.announcement(7L, authentication);

        assertThat(result.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(result.getBody().getId()).isEqualTo(7L);
    }

    @Test
    void countReturnsVisibleCount() {
        when(service.countVisible(authentication)).thenReturn(3L);

        var result = controller.count(authentication);

        assertThat(result.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(result.getBody()).containsEntry("count", 3L);
    }

    @Test
    void createReturnsCreatedStatus() {
        CreateAnnouncementRequest request = CreateAnnouncementRequest.builder()
                .title("t").content("c").priority(Priority.HIGH)
                .rolesAllowed(List.of("MEMBER"))
                .expiresAt(LocalDateTime.of(2026, 12, 31, 10, 0))
                .build();
        when(service.createAnnouncement(request, authentication)).thenReturn(response());

        var result = controller.createAnnouncement(request, authentication);

        assertThat(result.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(result.getBody().getTitle()).isEqualTo("t");
    }

    @Test
    void updateReturnsOk() {
        UpdateAnnouncementRequest request = UpdateAnnouncementRequest.builder()
                .title("t2").content("c2").priority(Priority.LOW)
                .rolesAllowed(List.of("MEMBER"))
                .expiresAt(LocalDateTime.of(2027, 1, 31, 10, 0))
                .build();
        when(service.updateAnnouncement(eq(7L), eq(request), eq(authentication))).thenReturn(response());

        var result = controller.updateAnnouncement(7L, request, authentication);

        assertThat(result.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(result.getBody().getId()).isEqualTo(7L);
    }

    @Test
    void deleteReturnsAcceptedAndCallsTheService() {
        doNothing().when(service).deleteAnnouncement(7L, authentication);

        var result = controller.deleteAnnouncement(7L, authentication);

        assertThat(result.getStatusCode()).isEqualTo(HttpStatus.ACCEPTED);
        assertThat(result.getBody()).isTrue();
        verify(service).deleteAnnouncement(7L, authentication);
    }
}
