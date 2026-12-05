package com.mikkytrionze.churchmanagement.member.api;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.mikkytrionze.churchmanagement.TestCacheConfig;
import com.mikkytrionze.churchmanagement.member.api.response.MemberResponse;
import com.mikkytrionze.churchmanagement.member.domain.service.MemberService;
import com.mikkytrionze.churchmanagement.shared.exception.ResourceNotFoundException;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.MediaType;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest
@AutoConfigureMockMvc(addFilters = false)
@Import(TestCacheConfig.class)
@WithMockUser(authorities = {"can_read_members", "can_view_members"})
class MemberScopingContractTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private MemberService memberService;

    @Test
    void listReturnsTheScopedServerPageWithoutClientFiltering() throws Exception {
        MemberResponse row = MemberResponse.builder().id(1L).firstName("A1").build();
        Page<MemberResponse> page = new PageImpl<>(List.of(row), PageRequest.of(0, 20), 1);
        when(memberService.getAllMembers(any(PageRequest.class), isNull())).thenReturn(page);

        mockMvc.perform(get("/api/v1/members").contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].id").value(1))
                .andExpect(jsonPath("$.page.totalElements").value(1));
    }

    @Test
    void searchReturnsTheScopedServerPage() throws Exception {
        when(memberService.searchMembers(eq("grace"), any(PageRequest.class), isNull()))
                .thenReturn(new PageImpl<MemberResponse>(List.of(), PageRequest.of(0, 20), 0));

        mockMvc.perform(get("/api/v1/members/search").param("query", "grace"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.page.totalElements").value(0));
    }

    @Test
    void missingAndOutOfScopeMemberDetailsShareTheSame404Body() throws Exception {
        when(memberService.getById(404L)).thenThrow(new ResourceNotFoundException("Member", 404L));
        when(memberService.getById(999L)).thenThrow(new ResourceNotFoundException("Member", 999L));

        String outOfScope = mockMvc.perform(get("/api/v1/members/404"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"))
                .andExpect(jsonPath("$.message").value("Member not found with id: 404"))
                .andExpect(jsonPath("$.data").doesNotExist())
                .andReturn().getResponse().getContentAsString();

        String missing = mockMvc.perform(get("/api/v1/members/999"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"))
                .andReturn().getResponse().getContentAsString();

        String outOfScopeKeys = outOfScope.replaceAll("\"message\":\"[^\"]*\"", "\"message\":\"\"")
                .replaceAll("\"timestamp\":\"[^\"]*\"", "\"timestamp\":\"\"")
                .replaceAll("\"path\":\"[^\"]*\"", "\"path\":\"\"")
                .replaceAll("\"correlationId\":\"[^\"]*\"", "\"correlationId\":\"\"");
        String missingKeys = missing.replaceAll("\"message\":\"[^\"]*\"", "\"message\":\"\"")
                .replaceAll("\"timestamp\":\"[^\"]*\"", "\"timestamp\":\"\"")
                .replaceAll("\"path\":\"[^\"]*\"", "\"path\":\"\"")
                .replaceAll("\"correlationId\":\"[^\"]*\"", "\"correlationId\":\"\"");
        org.assertj.core.api.Assertions.assertThat(outOfScopeKeys).isEqualTo(missingKeys);
    }

    @Test
    void deprecatedChurchMemberRouteReturns404AndIsMarkedDeprecated() throws Exception {
        when(memberService.getChurchMember(1L, 404L))
                .thenThrow(new ResourceNotFoundException("Member", 404L));

        mockMvc.perform(get("/api/v1/members/church-members/1/404"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"));

        org.assertj.core.api.Assertions.assertThat(
                        MemberController.class.getMethod("getChurchMember", Long.class, Long.class)
                                .isAnnotationPresent(Deprecated.class))
                .isTrue();
    }

    @Test
    void deprecatedChurchMemberRouteStillReturnsMemberResponseInScope() throws Exception {
        when(memberService.getChurchMember(1L, 2L))
                .thenReturn(MemberResponse.builder().id(2L).firstName("Jane").build());

        mockMvc.perform(get("/api/v1/members/church-members/1/2"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(2))
                .andExpect(jsonPath("$.firstName").value("Jane"));
    }
}
