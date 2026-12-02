package com.mikkytrionze.announcement.api;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.mikkytrionze.announcement.TestInfraConfig;
import com.mikkytrionze.announcement.domain.service.AnnouncementService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

/** T078 - announcement count endpoint contract and permission gate. */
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
@WithMockUser(authorities = {"ANNOUNCEMENTS:VIEW"})
class AnnouncementCountControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private AnnouncementService announcementService;

    @Test
    void returnsTheScopedCount() throws Exception {
        when(announcementService.countVisible(any())).thenReturn(5L);

        mockMvc.perform(get("/api/v1/announcements/count"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.count").value(5));
    }

    @Test
    void zeroIsReturnedAsZero() throws Exception {
        when(announcementService.countVisible(any())).thenReturn(0L);

        mockMvc.perform(get("/api/v1/announcements/count"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.count").value(0));
    }

    @Test
    void countEndpointRequiresAnnouncementsView() throws Exception {
        PreAuthorize annotation = AnnouncementController.class
                .getMethod("count", org.springframework.security.core.Authentication.class)
                .getAnnotation(PreAuthorize.class);

        org.assertj.core.api.Assertions.assertThat(annotation).isNotNull();
        org.assertj.core.api.Assertions.assertThat(annotation.value()).contains("'ANNOUNCEMENTS', 'VIEW'");
    }
}
