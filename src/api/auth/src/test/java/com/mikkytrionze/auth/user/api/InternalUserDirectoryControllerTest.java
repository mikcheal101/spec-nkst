package com.mikkytrionze.auth.user.api;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.mikkytrionze.auth.TestInfraConfig;
import com.mikkytrionze.auth.common.application.exception.ApiException;
import com.mikkytrionze.auth.user.application.service.UserDirectoryService;
import com.mikkytrionze.auth.user.infrastructure.security.InternalServiceTokenFilter;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.MOCK, properties = {
        "spring.liquibase.enabled=false",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "auth.internal.service-token=directory-test-token",
        "spring.autoconfigure.exclude=net.ttddyy.observation.boot.autoconfigure.DataSourceObservationAutoConfiguration,"
                + "org.springframework.boot.actuate.autoconfigure.observation.ObservationAutoConfiguration,"
                + "org.springframework.boot.actuate.autoconfigure.observation.web.servlet.WebMvcObservationAutoConfiguration,"
                + "org.springframework.boot.autoconfigure.liquibase.LiquibaseAutoConfiguration,"
                + "org.springframework.boot.autoconfigure.data.redis.RedisAutoConfiguration,"
                + "org.springframework.boot.autoconfigure.data.redis.RedisRepositoriesAutoConfiguration,"
                + "org.springframework.boot.autoconfigure.kafka.KafkaAutoConfiguration"
})
@AutoConfigureMockMvc
@Import(TestInfraConfig.class)
class InternalUserDirectoryControllerTest {

    private static final String TOKEN = "directory-test-token";

    @Autowired
    MockMvc mockMvc;

    @MockitoBean
    UserDirectoryService userDirectoryService;

    @BeforeEach
    void resetStubCounters() {
        // T140: clear singleton stub counters so budgets never leak across tests.
        TestInfraConfig.reset();
        // T073: drop any Authentication leaked by unit tests sharing this fork
        // (e.g. MetricsScrapeAuthFilterTest's "metrics-scraper"). SecurityStateFilter
        // denies unknown principals with 401 before the controller is reached.
        org.springframework.security.core.context.SecurityContextHolder.clearContext();
    }

    @AfterEach
    void clearSecurityContext() {
        org.springframework.security.core.context.SecurityContextHolder.clearContext();
    }

    @Test
    void rejectsMissingTokenWithoutIdentityData() throws Exception {
        mockMvc.perform(get("/internal/v1/users/7/directory-profile"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.userId").doesNotExist())
                .andExpect(jsonPath("$.username").doesNotExist());
    }

    @Test
    void rejectsWrongTokenWithoutIdentityData() throws Exception {
        mockMvc.perform(get("/internal/v1/users/7/directory-profile")
                        .header(InternalServiceTokenFilter.HEADER, "wrong"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.userId").doesNotExist());
    }

    @Test
    void returnsOnlyTheAllowListedIdentityFields() throws Exception {
        when(userDirectoryService.find(7L)).thenReturn(new UserDirectoryService.DirectoryProfile(
                7L, "admin-a", "Admin A", "a@example.test", "080"));

        mockMvc.perform(get("/internal/v1/users/7/directory-profile")
                        .header(InternalServiceTokenFilter.HEADER, TOKEN))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.userId").value(7))
                .andExpect(jsonPath("$.username").value("admin-a"))
                .andExpect(jsonPath("$.fullName").value("Admin A"))
                .andExpect(jsonPath("$.email").value("a@example.test"))
                .andExpect(jsonPath("$.phoneNumber").value("080"))
                .andExpect(jsonPath("$.roles").doesNotExist())
                .andExpect(jsonPath("$.permissions").doesNotExist())
                .andExpect(jsonPath("$.accountStatus").doesNotExist())
                .andExpect(jsonPath("$.credential").doesNotExist());
    }

    @Test
    void unknownUserReturns404WithoutIdentityData() throws Exception {
        when(userDirectoryService.find(99L)).thenThrow(
                new ApiException(HttpStatus.NOT_FOUND, "USER_NOT_FOUND", "User not found"));

        mockMvc.perform(get("/internal/v1/users/99/directory-profile")
                        .header(InternalServiceTokenFilter.HEADER, TOKEN))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("USER_NOT_FOUND"))
                .andExpect(jsonPath("$.userId").doesNotExist());
    }
}
