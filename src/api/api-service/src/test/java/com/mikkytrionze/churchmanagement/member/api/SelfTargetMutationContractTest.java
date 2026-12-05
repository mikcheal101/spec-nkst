package com.mikkytrionze.churchmanagement.member.api;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.mikkytrionze.churchmanagement.TestCacheConfig;
import com.mikkytrionze.churchmanagement.churchAdmin.domain.service.ChurchAdminService;
import com.mikkytrionze.churchmanagement.member.api.request.UpdateMemberRequest;
import com.mikkytrionze.churchmanagement.member.domain.service.MemberService;
import com.mikkytrionze.churchmanagement.shared.exception.SelfTargetNotAllowedException;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest
@AutoConfigureMockMvc(addFilters = false)
@Import(TestCacheConfig.class)
@WithMockUser(authorities = {"can_update_members", "can_delete_members", "can_update_church"})
class SelfTargetMutationContractTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private MemberService memberService;
    @MockitoBean
    private ChurchAdminService churchAdminService;

    private final ObjectMapper objectMapper = new ObjectMapper().findAndRegisterModules();

    @Test
    void selfUpdateReturns403WithTheFixedCodeAndNoSuccessBody() throws Exception {
        when(memberService.updateMember(eq(5L), any(UpdateMemberRequest.class)))
                .thenThrow(new SelfTargetNotAllowedException("this operation"));
        UpdateMemberRequest request = UpdateMemberRequest.builder()
                .firstName("A").lastName("B").gender("MALE").isBaptised(false).churchId(1L).build();

        mockMvc.perform(put("/api/v1/members/5")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("SELF_TARGET_FORBIDDEN"))
                .andExpect(jsonPath("$.data").doesNotExist());

        verify(memberService, never()).deleteMember(any());
    }

    @Test
    void selfDeleteReturns403WithTheFixedCode() throws Exception {
        org.mockito.Mockito.doThrow(new SelfTargetNotAllowedException("this operation"))
                .when(memberService).deleteMember(5L);

        mockMvc.perform(delete("/api/v1/members/5"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("SELF_TARGET_FORBIDDEN"))
                .andExpect(jsonPath("$.data").doesNotExist());
    }

    @Test
    void selfMakeAdminReturns403WithTheFixedCode() throws Exception {
        when(churchAdminService.setChurchAdmin(5L))
                .thenThrow(new SelfTargetNotAllowedException("this operation"));

        mockMvc.perform(put("/api/v1/church-admin/5"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("SELF_TARGET_FORBIDDEN"))
                .andExpect(jsonPath("$.data").doesNotExist());
    }
}
