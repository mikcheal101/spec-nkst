package com.mikkytrionze.churchmanagement.member.api;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.mikkytrionze.churchmanagement.TestCacheConfig;
import com.mikkytrionze.churchmanagement.member.domain.service.MemberService;
import com.mikkytrionze.churchmanagement.shared.exception.ResourceNotFoundException;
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
 * HYG-US3-LEAK-005 negative test. Error boundaries must use only the documented code and
 * message vocabulary: {@code 404 NOT_FOUND} keeps the resource vocabulary, invalid
 * bodies fail with the fixed {@code 400 VALIDATION_ERROR} shape, and neither body may
 * carry storage, constraint, or field-internal detail. The probe performs zero writes.
 */
@SpringBootTest
@AutoConfigureMockMvc(addFilters = false)
@Import(TestCacheConfig.class)
@WithMockUser(authorities = {"MEMBERS:READ", "MEMBERS:CREATE"})
class NotFoundAndBadRequestUseFixedMessagesTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private MemberService memberService;

    @Test
    void notFoundUsesDocumentedVocabularyWithoutInternals() throws Exception {
        when(memberService.getById(999L)).thenThrow(new ResourceNotFoundException("Member", 999L));

        MvcResult result = mockMvc.perform(get("/api/v1/members/999"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"))
                .andExpect(jsonPath("$.message").value("Member not found with id: 999"))
                .andReturn();

        String body = result.getResponse().getContentAsString().toLowerCase();
        assertFalse(body.contains("hibernate"), "storage internals must not leak");
        assertFalse(body.contains("constraint"), "constraint detail must not leak");
        assertFalse(body.contains("select "), "query detail must not leak");
        assertTrue(body.contains("member not found"), "message must keep the documented vocabulary");

        verify(memberService, times(1)).getById(999L);
        verifyNoMoreInteractions(memberService);
    }

    @Test
    void invalidBodyUsesFixedValidationMessage() throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/members")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.message").value("Request validation failed"))
                .andExpect(jsonPath("$.details.fieldErrors").isArray())
                .andReturn();

        String body = result.getResponse().getContentAsString().toLowerCase();
        assertFalse(body.contains("hibernate"), "storage internals must not leak");
        assertFalse(body.contains("constraint"), "constraint detail must not leak");

        verifyNoMoreInteractions(memberService);
    }
}
