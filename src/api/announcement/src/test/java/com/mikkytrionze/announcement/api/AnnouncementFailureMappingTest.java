package com.mikkytrionze.announcement.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.mikkytrionze.announcement.TestInfraConfig;
import com.mikkytrionze.announcement.domain.service.AnnouncementService;
import io.grpc.Status;
import io.grpc.StatusRuntimeException;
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

/**
 * gRPC failure and bad-enum payloads map to typed errors, never 500.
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
class AnnouncementFailureMappingTest {

    private static final String VALID_BODY = "{"
            + "\"title\":\"t\",\"content\":\"c\",\"priority\":\"HIGH\","
            + "\"rolesAllowed\":[\"MEMBER\"],\"expiresAt\":\"2027-01-31T10:00:00\"}";

    private static final String BAD_ENUM_BODY = "{"
            + "\"title\":\"t\",\"content\":\"c\",\"priority\":\"ULTRA\","
            + "\"rolesAllowed\":[\"MEMBER\"],\"expiresAt\":\"2027-01-31T10:00:00\"}";

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private AnnouncementService announcementService;

    @Test
    void grpcUnavailableNeverMapsTo500() throws Exception {
        when(announcementService.createAnnouncement(any(), any()))
                .thenThrow(new StatusRuntimeException(Status.UNAVAILABLE.withDescription("church directory down")));

        MvcResult result = mockMvc.perform(post("/api/v1/announcements")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(VALID_BODY))
                .andReturn();

        int actual = result.getResponse().getStatus();
        assertThat(actual)
                .as("gRPC outage must map to typed 4xx/503, never 500")
                .matches(s -> (s >= 400 && s < 500) || s == 503);
        assertThat(result.getResponse().getContentAsString()).doesNotContain("INTERNAL_ERROR");
    }

    @Test
    void badPriorityEnumMapsTo400WithFieldErrors() throws Exception {
        mockMvc.perform(post("/api/v1/announcements")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(BAD_ENUM_BODY))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").isNotEmpty())
                .andExpect(jsonPath("$.code").value(org.hamcrest.Matchers.not("INTERNAL_ERROR")))
                .andExpect(jsonPath("$.details.fieldErrors[*].field")
                        .value(org.hamcrest.Matchers.hasItem("priority")));
    }

    @Test
    void unreadableBodyMapsTo400Never500() throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/announcements")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").isNotEmpty())
                .andReturn();

        assertThat(result.getResponse().getContentAsString()).doesNotContain("INTERNAL_ERROR");
    }
}
