package com.mikkytrionze.churchmanagement.deacon.api;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.mikkytrionze.churchmanagement.TestCacheConfig;
import com.mikkytrionze.churchmanagement.deacon.api.request.MakeDeaconRequest;
import com.mikkytrionze.churchmanagement.deacon.domain.service.DeaconService;
import com.mikkytrionze.churchmanagement.elder.api.ElderController;
import com.mikkytrionze.churchmanagement.elder.api.request.MakeElderRequest;
import com.mikkytrionze.churchmanagement.elder.domain.service.ElderService;
import com.mikkytrionze.churchmanagement.support.LogCapture;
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
 * HYG-US3-LEAK-003 negative test. Promotion endpoints must return the baselined success
 * status while logging at most the member id plus the outcome — never the full request
 * or response objects — and must create exactly one role row with zero additional writes.
 */
@SpringBootTest
@AutoConfigureMockMvc(addFilters = false)
@Import(TestCacheConfig.class)
@WithMockUser(authorities = {"DEACONS:CREATE", "ELDERS:CREATE"})
class PromotionDoesNotLogRequestObjectsTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private DeaconService deaconService;

    @MockitoBean
    private ElderService elderService;

    @Test
    void deaconPromotionLogsMemberIdAndOutcomeOnly() throws Exception {
        when(deaconService.createDeacon(any(MakeDeaconRequest.class))).thenReturn(true);

        try (LogCapture logs = new LogCapture(DeaconController.class)) {
            mockMvc.perform(post("/api/v1/deacons")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"memberId\":7}"))
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$").value(true));

            String logged = logs.loggedText();
            assertTrue(logged.contains("7"), "expected the promoted member id in the logs");
            assertFalse(logged.contains("MakeDeaconRequest("),
                    "request object must not appear in deacon promotion logs");
            assertFalse(logged.contains("memberId=7") && logged.contains("MakeDeaconRequest"),
                    "serialized request must not appear in deacon promotion logs");
        }

        verify(deaconService, times(1)).createDeacon(any(MakeDeaconRequest.class));
        verifyNoMoreInteractions(deaconService);
        verifyNoMoreInteractions(elderService);
    }

    @Test
    void elderPromotionLogsMemberIdAndOutcomeOnly() throws Exception {
        when(elderService.makeElder(any(MakeElderRequest.class))).thenReturn(true);

        try (LogCapture logs = new LogCapture(ElderController.class)) {
            mockMvc.perform(post("/api/v1/elders")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"memberId\":7}"))
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$").value(true));

            String logged = logs.loggedText();
            assertTrue(logged.contains("7"), "expected the promoted member id in the logs");
            assertFalse(logged.contains("MakeElderRequest("),
                    "request object must not appear in elder promotion logs");
        }

        verify(elderService, times(1)).makeElder(any(MakeElderRequest.class));
        verifyNoMoreInteractions(elderService);
        verifyNoMoreInteractions(deaconService);
    }
}
