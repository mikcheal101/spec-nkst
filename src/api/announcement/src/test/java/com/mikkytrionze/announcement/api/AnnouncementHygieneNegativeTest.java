package com.mikkytrionze.announcement.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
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
import org.springframework.test.web.servlet.MvcResult;

/** T031/T032 — convention and leak proofs for the announcement write paths. */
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
@WithMockUser(authorities = {"ANNOUNCEMENTS:CREATE", "ANNOUNCEMENTS:UPDATE"})
class AnnouncementHygieneNegativeTest {

    private static final String VALID_CREATE_BODY = "{"
            + "\"title\":\"t\",\"content\":\"c\",\"priority\":\"HIGH\","
            + "\"rolesAllowed\":[\"MEMBER\"],\"expiresAt\":\"2027-01-31T10:00:00\"}";

    private static final String INVALID_UPDATE_BODY = "{"
            + "\"title\":\"\",\"content\":\"c\",\"priority\":\"HIGH\","
            + "\"rolesAllowed\":[\"MEMBER\"],\"expiresAt\":\"2020-01-01T10:00:00\"}";

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private AnnouncementService announcementService;

    @Test
    void updateRejectsInvalidPayloadWithValidationError() throws Exception {
        mockMvc.perform(put("/api/v1/announcements/{id}", 7L)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(INVALID_UPDATE_BODY))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.message").value("Request validation failed"))
                .andExpect(jsonPath("$.details.fieldErrors[*].field").value(org.hamcrest.Matchers.hasItem("title")));

        verify(announcementService, never()).updateAnnouncement(any(), any(), any());
    }

    @Test
    void updatePassesValidPayloadToService() throws Exception {
        AnnouncementResponse response = AnnouncementResponse.builder()
                .id(7L).title("t2").content("c2").priority(Priority.LOW.name())
                .expiresAt(LocalDateTime.of(2027, 1, 31, 10, 0))
                .build();
        when(announcementService.updateAnnouncement(any(), any(), any())).thenReturn(response);

        mockMvc.perform(put("/api/v1/announcements/{id}", 7L)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(VALID_CREATE_BODY))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(7));

        verify(announcementService).updateAnnouncement(any(), any(), any());
    }

    @Test
    void badRequestUsesFixedMessage() throws Exception {
        String marker = "INTERNAL-MARKER-7f3a9c-detail";
        when(announcementService.createAnnouncement(any(), any()))
                .thenThrow(new IllegalArgumentException("internal constraint detail " + marker));

        MvcResult result = mockMvc.perform(post("/api/v1/announcements")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(VALID_CREATE_BODY))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("BAD_REQUEST"))
                .andExpect(jsonPath("$.message").value("Bad request"))
                .andReturn();

        assertThat(result.getResponse().getContentAsString()).doesNotContain(marker);
    }

    @Test
    void createValidationFailureUsesContractShape() throws Exception {
        mockMvc.perform(post("/api/v1/announcements")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.message").value("Request validation failed"));

        verify(announcementService, never()).createAnnouncement(any(), any());
    }
}
