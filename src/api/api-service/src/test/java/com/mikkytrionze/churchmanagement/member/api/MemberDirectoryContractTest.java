package com.mikkytrionze.churchmanagement.member.api;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.mikkytrionze.churchmanagement.TestCacheConfig;
import com.mikkytrionze.churchmanagement.member.api.response.DirectoryChurch;
import com.mikkytrionze.churchmanagement.member.api.response.MemberDirectoryResponse;
import com.mikkytrionze.churchmanagement.member.api.response.MemberResponse;
import com.mikkytrionze.churchmanagement.member.domain.service.MemberService;
import com.mikkytrionze.churchmanagement.shared.exception.ResourceNotFoundException;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest
@AutoConfigureMockMvc(addFilters = false)
@Import(TestCacheConfig.class)
@WithMockUser(authorities = {"can_view_members", "can_read_members"})
class MemberDirectoryContractTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private MemberService memberService;

    @Test
    void directoryReturnsOnlyTheReadOnlyProjection() throws Exception {
        when(memberService.getDirectory(1L)).thenReturn(MemberDirectoryResponse.builder()
                .id(1L).firstName("Ada").lastName("Obi").gender("FEMALE")
                .address("1 Main").tel("080").emailAddress("ada@example.test")
                .church(DirectoryChurch.builder().id(3L).name("A1").address("1 Main").build())
                .readOnly(true).build());

        mockMvc.perform(get("/api/v1/members/1/directory"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(1))
                .andExpect(jsonPath("$.readOnly").value(true))
                .andExpect(jsonPath("$.church.name").value("A1"))
                .andExpect(jsonPath("$.userId").doesNotExist())
                .andExpect(jsonPath("$.admin").doesNotExist())
                .andExpect(jsonPath("$.baptismRecord").doesNotExist())
                .andExpect(jsonPath("$.church.parentChurchName").doesNotExist());
    }

    @Test
    void directoryMissingAndOutOfScopeShareTheSame404Body() throws Exception {
        when(memberService.getDirectory(404L)).thenThrow(new ResourceNotFoundException("Member", 404L));
        when(memberService.getDirectory(999L)).thenThrow(new ResourceNotFoundException("Member", 999L));

        String outOfScope = mockMvc.perform(get("/api/v1/members/404/directory"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"))
                .andReturn().getResponse().getContentAsString();
        String missing = mockMvc.perform(get("/api/v1/members/999/directory"))
                .andExpect(status().isNotFound())
                .andReturn().getResponse().getContentAsString();

        org.assertj.core.api.Assertions.assertThat(normalize(outOfScope))
                .isEqualTo(normalize(missing));
    }

    @Test
    void managementDetailKeepsItsSchemaAndReadPermission() throws Exception {
        when(memberService.getById(1L)).thenReturn(MemberResponse.builder()
                .id(1L).userId(77L).isAdmin(true).firstName("Ada").build());

        mockMvc.perform(get("/api/v1/members/1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.userId").value(77))
                .andExpect(jsonPath("$.admin").value(true));

        PreAuthorize annotation = MemberController.class
                .getMethod("getMember", Long.class).getAnnotation(PreAuthorize.class);
        org.assertj.core.api.Assertions.assertThat(annotation.value()).contains("MEMBERS", "READ");
    }

    private String normalize(String body) {
        return body.replaceAll("\"message\":\"[^\"]*\"", "\"message\":\"\"")
                .replaceAll("\"timestamp\":\"[^\"]*\"", "\"timestamp\":\"\"")
                .replaceAll("\"path\":\"[^\"]*\"", "\"path\":\"\"")
                .replaceAll("\"correlationId\":\"[^\"]*\"", "\"correlationId\":\"\"");
    }
}
