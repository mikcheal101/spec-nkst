package com.mikkytrionze.churchmanagement.member.api;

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
import com.mikkytrionze.churchmanagement.member.api.request.MemberRequest;
import com.mikkytrionze.churchmanagement.member.api.response.MemberCreateResponse;
import com.mikkytrionze.churchmanagement.member.domain.service.MemberService;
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
 * HYG-US3-LEAK-001 negative test. An authorized member create must return {@code 201},
 * log only scalar operational keys (church scope, created member id), and perform no
 * additional writes beyond the single save.
 */
@SpringBootTest
@AutoConfigureMockMvc(addFilters = false)
@Import(TestCacheConfig.class)
@WithMockUser(authorities = {"MEMBERS:CREATE"})
class CreateMemberDoesNotLogPersonalDataTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private MemberService memberService;

    @Test
    void createMemberLogsOnlyOperationalKeys() throws Exception {
        String tel = "+15550104242";
        String email = "grace.hopper@example.com";
        String address = "42 Compiler Lane";
        String firstName = "Grace";
        String lastName = "Hopper";

        when(memberService.saveMember(any(MemberRequest.class)))
                .thenReturn(MemberCreateResponse.builder().id(7L).build());

        String body = """
                {"tel":"%s","firstName":"%s","lastName":"%s","middleName":"M","gender":"FEMALE",
                "emailAddress":"%s","churchId":3,"address":"%s","isBaptised":false,"isAdmin":false}
                """.formatted(tel, firstName, lastName, email, address);

        try (LogCapture logs = new LogCapture(MemberController.class)) {
            mockMvc.perform(post("/api/v1/members")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(body))
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.id").value(7));

            String logged = logs.loggedText();
            assertTrue(logged.contains("3"), "expected the church scope in the logs");
            assertTrue(logged.contains("7"), "expected the created member id in the logs");
            assertFalse(logged.contains(tel), "telephone number must not appear in logs");
            assertFalse(logged.contains(email), "email address must not appear in logs");
            assertFalse(logged.contains(address), "home address must not appear in logs");
            assertFalse(logged.contains(firstName), "first name must not appear in logs");
            assertFalse(logged.contains(lastName), "last name must not appear in logs");
        }

        verify(memberService, times(1)).saveMember(any(MemberRequest.class));
        verifyNoMoreInteractions(memberService);
    }
}
