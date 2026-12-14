package com.mikkytrionze.announcement.contract;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;

import com.mikkytrionze.announcement.TestInfraConfig;
import com.mikkytrionze.announcement.api.response.AnnouncementResponse;
import com.mikkytrionze.announcement.domain.service.AnnouncementService;
import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

/**
 * T020: create-path validation contract (spec 024, FR-014..FR-017).
 * Valid reference payload returns 201/200 and never 500; each invalid
 * variant returns 400/422 with zero state change and zero audit row.
 * Invalid paths assert the service layer is never reached, so no
 * announcement row and no audit row can be written.
 */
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
class AnnouncementCreateValidationTest {

    private static final String VALID_BODY = "{"
            + "\"title\":\"Chirstmass carol\","
            + "\"content\":\"We are having our carol this week\","
            + "\"priority\":\"HIGH\","
            + "\"rolesAllowed\":[\"SUPER_ADMIN\",\"PASTOR\"],"
            + "\"expiresAt\":\"2026-12-23T01:31\"}";

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private AnnouncementService announcementService;

    private AnnouncementResponse stored() {
        return AnnouncementResponse.builder()
                .id(21L)
                .title("Chirstmass carol")
                .content("We are having our carol this week")
                .priority("HIGH")
                .rolesAllowed(List.of("SUPER_ADMIN", "PASTOR"))
                .expiresAt(LocalDateTime.of(2026, 12, 23, 1, 31))
                .build();
    }

    private void assertInvalid(String body) throws Exception {
        mockMvc.perform(post("/api/v1/announcements")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(result -> {
                    int actual = result.getResponse().getStatus();
                    Assertions.assertNotEquals(500, actual, "invalid payload must never yield 500");
                    Assertions.assertTrue(actual == 400 || actual == 422,
                            "expected 400 or 422 but was " + actual);
                })
                .andExpect(jsonPath("$.code").exists());
        verify(announcementService, never()).createAnnouncement(any(), any());
    }

    @Test
    void validReferencePayloadReturnsCreatedNeverServerError() throws Exception {
        when(announcementService.createAnnouncement(any(), any())).thenReturn(stored());

        mockMvc.perform(post("/api/v1/announcements")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(VALID_BODY))
                .andExpect(result -> {
                    int actual = result.getResponse().getStatus();
                    Assertions.assertNotEquals(500, actual, "valid payload must never yield 500");
                    Assertions.assertTrue(actual == 200 || actual == 201,
                            "expected 200 or 201 but was " + actual);
                })
                .andExpect(jsonPath("$.title").value("Chirstmass carol"))
                .andExpect(jsonPath("$.rolesAllowed[0]").value("SUPER_ADMIN"))
                .andExpect(jsonPath("$.rolesAllowed[1]").value("PASTOR"));

        verify(announcementService).createAnnouncement(any(), any());
    }

    @Test
    void missingTitleReturnsClientErrorWithoutSideEffects() throws Exception {
        assertInvalid("{"
                + "\"content\":\"We are having our carol this week\","
                + "\"priority\":\"HIGH\","
                + "\"rolesAllowed\":[\"SUPER_ADMIN\",\"PASTOR\"],"
                + "\"expiresAt\":\"2026-12-23T01:31\"}");
    }

    @Test
    void missingContentReturnsClientErrorWithoutSideEffects() throws Exception {
        assertInvalid("{"
                + "\"title\":\"Chirstmass carol\","
                + "\"priority\":\"HIGH\","
                + "\"rolesAllowed\":[\"SUPER_ADMIN\",\"PASTOR\"],"
                + "\"expiresAt\":\"2026-12-23T01:31\"}");
    }

    @Test
    void unknownPriorityReturnsClientErrorWithoutSideEffects() throws Exception {
        assertInvalid("{"
                + "\"title\":\"Chirstmass carol\","
                + "\"content\":\"We are having our carol this week\","
                + "\"priority\":\"BOGUS\","
                + "\"rolesAllowed\":[\"SUPER_ADMIN\",\"PASTOR\"],"
                + "\"expiresAt\":\"2026-12-23T01:31\"}");
    }

    @Test
    void unparsableExpiresAtReturnsClientErrorWithoutSideEffects() throws Exception {
        assertInvalid("{"
                + "\"title\":\"Chirstmass carol\","
                + "\"content\":\"We are having our carol this week\","
                + "\"priority\":\"HIGH\","
                + "\"rolesAllowed\":[\"SUPER_ADMIN\",\"PASTOR\"],"
                + "\"expiresAt\":\"not-a-date\"}");
    }

    @Test
    void unknownRoleReturnsClientErrorWithoutSideEffects() throws Exception {
        when(announcementService.createAnnouncement(any(), any())).thenReturn(stored());
        assertInvalid("{"
                + "\"title\":\"Chirstmass carol\","
                + "\"content\":\"We are having our carol this week\","
                + "\"priority\":\"HIGH\","
                + "\"rolesAllowed\":[\"SUPER_ADMIN\",\"NO_SUCH_ROLE\"],"
                + "\"expiresAt\":\"2026-12-23T01:31\"}");
    }
}
