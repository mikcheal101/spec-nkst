package com.mikkytrionze.announcement.api;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.mikkytrionze.announcement.TestInfraConfig;
import com.mikkytrionze.announcement.api.response.AnnouncementResponse;
import com.mikkytrionze.announcement.domain.model.Priority;
import com.mikkytrionze.announcement.domain.service.AnnouncementService;
import java.time.LocalDateTime;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

/** Create path contract: valid payloads persist, invalid payloads fail with 4xx. */
@SpringBootTest(properties = {
        "spring.autoconfigure.exclude=net.ttddyy.observation.boot.autoconfigure.DataSourceObservationAutoConfiguration,"
                + "org.springframework.boot.autoconfigure.data.redis.RedisAutoConfiguration,"
                + "org.springframework.boot.autoconfigure.data.redis.RedisRepositoriesAutoConfiguration,"
                + "org.springframework.boot.autoconfigure.kafka.KafkaAutoConfiguration,"
                + "org.springframework.boot.actuate.autoconfigure.observation.ObservationAutoConfiguration,"
                + "org.springframework.boot.actuate.autoconfigure.observation.web.servlet.WebMvcObservationAutoConfiguration"
})
@AutoConfigureMockMvc(addFilters = false)
@Import(TestInfraConfig.class)
@WithMockUser(authorities = {"ANNOUNCEMENTS:CREATE"})
class AnnouncementCreateHttpContractTest {

    private static final String VALID_BODY = "{"
            + "\"title\":\"Portal launch\",\"content\":\"Doors open at nine\","
            + "\"priority\":\"HIGH\",\"rolesAllowed\":[\"MEMBER\",\"ADMIN\"],"
            + "\"expiresAt\":\"2027-01-31T10:00:00\"}";

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private AnnouncementService announcementService;

    private AnnouncementResponse stored() {
        return AnnouncementResponse.builder()
                .id(11L)
                .title("Portal launch")
                .content("Doors open at nine")
                .priority(Priority.HIGH.name())
                .rolesAllowed(java.util.List.of("MEMBER", "ADMIN"))
                .expiresAt(LocalDateTime.of(2027, 1, 31, 10, 0))
                .build();
    }

    private String bodyWith(String fragment) {
        return "{\"title\":\"Portal launch\",\"content\":\"Doors open at nine\","
                + "\"priority\":\"HIGH\",\"rolesAllowed\":[\"MEMBER\"]," + fragment + "}";
    }

    @Test
    void validPayloadWithExpiresAtAndRolesReturnsCreated() throws Exception {
        when(announcementService.createAnnouncement(any(), any())).thenReturn(stored());

        mockMvc.perform(post("/api/v1/announcements")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(VALID_BODY))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(11))
                .andExpect(jsonPath("$.rolesAllowed[0]").value("MEMBER"))
                .andExpect(jsonPath("$.rolesAllowed[1]").value("ADMIN"));

        verify(announcementService).createAnnouncement(any(), any());
    }

    @Test
    void blankTitleReturnsValidationError() throws Exception {
        String body = "{\"title\":\"\",\"content\":\"Doors open at nine\","
                + "\"priority\":\"HIGH\",\"rolesAllowed\":[\"MEMBER\"],"
                + "\"expiresAt\":\"2027-01-31T10:00:00\"}";

        mockMvc.perform(post("/api/v1/announcements")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));

        verify(announcementService, never()).createAnnouncement(any(), any());
    }

    @Test
    void emptyRolesReturnsValidationError() throws Exception {
        mockMvc.perform(post("/api/v1/announcements")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(VALID_BODY.replace("[\"MEMBER\",\"ADMIN\"]", "[]")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));

        verify(announcementService, never()).createAnnouncement(any(), any());
    }

    @Test
    void pastExpiresAtReturnsValidationError() throws Exception {
        mockMvc.perform(post("/api/v1/announcements")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(bodyWith("\"expiresAt\":\"2020-01-01T10:00:00\"")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));

        verify(announcementService, never()).createAnnouncement(any(), any());
    }

    @Test
    void malformedExpiresAtReturnsValidationError() throws Exception {
        mockMvc.perform(post("/api/v1/announcements")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(bodyWith("\"expiresAt\":\"not-a-date\"")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));

        verify(announcementService, never()).createAnnouncement(any(), any());
    }

    @Test
    void spaceSeparatedExpiresAtReachesService() throws Exception {
        when(announcementService.createAnnouncement(any(), any())).thenReturn(stored());

        mockMvc.perform(post("/api/v1/announcements")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(bodyWith("\"expiresAt\":\"2027-01-31 10:00:00\"")))
                .andExpect(status().isCreated());

        verify(announcementService).createAnnouncement(any(), any());
    }

    @Test
    void blankOnlyRolesReachServiceForBadRequest() throws Exception {
        when(announcementService.createAnnouncement(any(), any()))
                .thenThrow(new IllegalArgumentException("At least one role must be allowed"));

        mockMvc.perform(post("/api/v1/announcements")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(VALID_BODY.replace("[\"MEMBER\",\"ADMIN\"]", "[\"  \"]")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("BAD_REQUEST"));
    }
}
