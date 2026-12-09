package com.mikkytrionze.announcement.config;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.mikkytrionze.announcement.TestInfraConfig;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.MockMvc;

/**
 * Exercises the {@link SecurityConfig} authentication entry point through the
 * real filter chain: unauthenticated requests receive the 401 auth envelope,
 * and the correlation id is echoed or regenerated per the request header.
 */
@SpringBootTest(properties = {
        "spring.autoconfigure.exclude=net.ttddyy.observation.boot.autoconfigure.DataSourceObservationAutoConfiguration,org.springframework.boot.autoconfigure.data.redis.RedisAutoConfiguration,org.springframework.boot.autoconfigure.data.redis.RedisRepositoriesAutoConfiguration,org.springframework.boot.autoconfigure.kafka.KafkaAutoConfiguration,org.springframework.boot.actuate.autoconfigure.observation.ObservationAutoConfiguration,org.springframework.boot.actuate.autoconfigure.observation.web.servlet.WebMvcObservationAutoConfiguration"
})
@AutoConfigureMockMvc
@Import(TestInfraConfig.class)
class SecurityConfigEntryPointTest {

    @Autowired private MockMvc mockMvc;

    @Test
    void unauthenticatedRequestReturnsAuthEnvelope() throws Exception {
        mockMvc.perform(get("/api/v1/announcements"))
                .andExpect(status().isUnauthorized())
                .andExpect(header().exists("X-Correlation-ID"))
                .andExpect(jsonPath("$.code").value("AUTH_UNAUTHORIZED"))
                .andExpect(jsonPath("$.message").value("Authentication required"));
    }

    @Test
    void providedCorrelationIdIsEchoed() throws Exception {
        mockMvc.perform(get("/api/v1/announcements").header("X-Correlation-ID", "cid-entry"))
                .andExpect(status().isUnauthorized())
                .andExpect(header().string("X-Correlation-ID", "cid-entry"))
                .andExpect(jsonPath("$.correlationId").value("cid-entry"));
    }

    @Test
    void blankCorrelationIdIsRegenerated() throws Exception {
        mockMvc.perform(get("/api/v1/announcements").header("X-Correlation-ID", "   "))
                .andExpect(status().isUnauthorized())
                .andExpect(header().exists("X-Correlation-ID"))
                .andExpect(jsonPath("$.correlationId").exists());
    }
}
