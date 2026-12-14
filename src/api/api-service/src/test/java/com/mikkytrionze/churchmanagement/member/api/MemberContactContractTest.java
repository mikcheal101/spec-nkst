package com.mikkytrionze.churchmanagement.member.api;

import static org.hamcrest.Matchers.hasItem;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.mikkytrionze.churchmanagement.TestCacheConfig;
import com.mikkytrionze.churchmanagement.member.api.request.MemberRequest;
import com.mikkytrionze.churchmanagement.member.api.response.MemberCreateResponse;
import com.mikkytrionze.churchmanagement.member.api.response.OneTimeCredential;
import com.mikkytrionze.churchmanagement.member.domain.service.MemberService;
import java.time.Instant;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

/**
 * T018 - member-contact contract (contracts/member-contact.openapi.yaml).
 * Phone is required (7 to 15 digits, optional leading plus). Email is
 * optional: blank or omitted email normalizes to null and never collides.
 * Bad contact values fail with 422 field errors and zero side effects.
 */
@SpringBootTest
@AutoConfigureMockMvc(addFilters = false)
@Import(TestCacheConfig.class)
@WithMockUser(authorities = {"can_read_members", "can_view_members", "can_create_members", "can_update_members", "can_delete_members"})
class MemberContactContractTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private MemberService memberService;

    private ObjectMapper objectMapper;

    @BeforeEach
    void setUp() {
        objectMapper = new ObjectMapper();
        objectMapper.registerModule(new JavaTimeModule());
    }

    private MemberRequest request(String tel, String email) {
        return MemberRequest.builder()
                .firstName("Ada").lastName("Lovelace")
                .tel(tel).gender("FEMALE")
                .isBaptised(false).emailAddress(email)
                .churchId(1L)
                .build();
    }

    private void stubIssued() {
        MemberCreateResponse response = MemberCreateResponse.builder()
                .id(1L).userId(9L).firstName("Ada").lastName("Lovelace")
                .tel("08012345678").credentialStatus("PENDING")
                .credential(new OneTimeCredential(
                        "08012345678", null, Instant.parse("2027-01-01T00:00:00Z")))
                .build();
        when(memberService.saveMember(any(MemberRequest.class))).thenReturn(response);
    }

    @Test
    void validPhoneWithBlankEmailCreatesMember() throws Exception {
        stubIssued();

        mockMvc.perform(post("/api/v1/members")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request("08012345678", ""))))
                .andExpect(status().isCreated());
    }

    @Test
    void blankEmailNormalizesToNullBeforeService() throws Exception {
        stubIssued();

        mockMvc.perform(post("/api/v1/members")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request("08012345678", "   "))))
                .andExpect(status().isCreated());

        ArgumentCaptor<MemberRequest> captor = ArgumentCaptor.forClass(MemberRequest.class);
        verify(memberService).saveMember(captor.capture());
        assertNull(captor.getValue().getEmailAddress());
    }

    @Test
    void validPhoneWithOmittedEmailCreatesMember() throws Exception {
        stubIssued();

        mockMvc.perform(post("/api/v1/members")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request("08012345678", null))))
                .andExpect(status().isCreated());
    }

    @Test
    void blankPhoneFailsWith422FieldError() throws Exception {
        mockMvc.perform(post("/api/v1/members")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request("   ", "ada@example.com"))))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.details.fieldErrors[*].field").value(hasItem("tel")));

        verify(memberService, never()).saveMember(any(MemberRequest.class));
    }

    @Test
    void lettersInPhoneFailWith422FieldError() throws Exception {
        mockMvc.perform(post("/api/v1/members")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request("0803ABC0000", "ada@example.com"))))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.details.fieldErrors[*].field").value(hasItem("tel")));

        verify(memberService, never()).saveMember(any(MemberRequest.class));
    }

    @Test
    void tooShortPhoneFailsWith422FieldError() throws Exception {
        mockMvc.perform(post("/api/v1/members")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request("12345", "ada@example.com"))))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.details.fieldErrors[*].field").value(hasItem("tel")));

        verify(memberService, never()).saveMember(any(MemberRequest.class));
    }

    @Test
    void badNonEmptyEmailFailsWith422FieldError() throws Exception {
        mockMvc.perform(post("/api/v1/members")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request("08012345678", "not-an-email"))))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.details.fieldErrors[*].field").value(hasItem("emailAddress")));

        verify(memberService, never()).saveMember(any(MemberRequest.class));
    }

    @Test
    void validPhoneWithLeadingPlusAndSeparatorsCreatesMember() throws Exception {
        stubIssued();

        mockMvc.perform(post("/api/v1/members")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request("+234 (803) 000-0000", null))))
                .andExpect(status().isCreated());
    }

    @Test
    void separatorsOnlyPhoneFailsWith422FieldError() throws Exception {
        mockMvc.perform(post("/api/v1/members")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request("---", "ada@example.com"))))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.details.fieldErrors[*].field").value(hasItem("tel")));

        verify(memberService, never()).saveMember(any(MemberRequest.class));
    }

    @Test
    void innerPlusPhoneFailsWith422FieldError() throws Exception {
        mockMvc.perform(post("/api/v1/members")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request("12+3456789", "ada@example.com"))))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.details.fieldErrors[*].field").value(hasItem("tel")));

        verify(memberService, never()).saveMember(any(MemberRequest.class));
    }

    @Test
    void nullPhoneFailsWith422RequiredError() throws Exception {
        mockMvc.perform(post("/api/v1/members")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request(null, "ada@example.com"))))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.details.fieldErrors[*].field").value(hasItem("tel")))
                .andExpect(jsonPath("$.details.fieldErrors[*].message").value(hasItem("MEMBER_PHONE_REQUIRED")));

        verify(memberService, never()).saveMember(any(MemberRequest.class));
    }
}
