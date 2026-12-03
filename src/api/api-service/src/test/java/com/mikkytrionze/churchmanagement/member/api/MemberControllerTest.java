package com.mikkytrionze.churchmanagement.member.api;

import static org.hamcrest.Matchers.hasItem;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.mikkytrionze.churchmanagement.TestCacheConfig;
import com.mikkytrionze.churchmanagement.member.api.request.MemberRequest;
import com.mikkytrionze.churchmanagement.member.api.request.UpdateMemberRequest;
import com.mikkytrionze.churchmanagement.member.api.response.MemberResponse;
import com.mikkytrionze.churchmanagement.member.domain.service.MemberService;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.http.MediaType;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest
@AutoConfigureMockMvc(addFilters = false)
@Import(TestCacheConfig.class)
@WithMockUser(authorities = {"can_read_members", "can_view_members", "can_create_members", "can_update_members", "can_delete_members"})
class MemberControllerTest {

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

    @Test
    void shouldGetAllMembers() throws Exception {
        MemberResponse response = MemberResponse.builder()
                .id(1L)
                .firstName("John")
                .lastName("Doe")
                .tel("1234567890")
                .build();

        Page<MemberResponse> page = new PageImpl<>(List.of(response));

        when(memberService.getAllMembers(any(PageRequest.class), isNull())).thenReturn(page);

        mockMvc.perform(get("/api/v1/members")
                        .contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].id").value(1))
                .andExpect(jsonPath("$.content[0].firstName").value("John"));
    }

    @Test
    void shouldGetMemberById() throws Exception {
        MemberResponse response = MemberResponse.builder()
                .id(1L)
                .firstName("John")
                .lastName("Doe")
                .build();

        when(memberService.getById(1L)).thenReturn(response);

        mockMvc.perform(get("/api/v1/members/1")
                        .contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(1))
                .andExpect(jsonPath("$.firstName").value("John"));
    }

    @Test
    void shouldGetAllChurchMembers() throws Exception {
        MemberResponse response = MemberResponse.builder()
                .id(1L)
                .firstName("John")
                .lastName("Doe")
                .build();

        Page<MemberResponse> page = new PageImpl<>(List.of(response));

        when(memberService.getAllChurchMembers(eq(1L), any(PageRequest.class), isNull())).thenReturn(page);

        mockMvc.perform(get("/api/v1/members/church-members/1")
                        .contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].id").value(1))
                .andExpect(jsonPath("$.content[0].firstName").value("John"));
    }

    @Test
    void shouldGetChurchMember() throws Exception {
        MemberResponse response = MemberResponse.builder()
                .id(2L)
                .firstName("Jane")
                .lastName("Smith")
                .build();

        when(memberService.getChurchMember(1L, 2L)).thenReturn(response);

        mockMvc.perform(get("/api/v1/members/church-members/1/2")
                        .contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(2))
                .andExpect(jsonPath("$.firstName").value("Jane"));
    }

    @Test
    void shouldCreateMember() throws Exception {
        MemberRequest request = MemberRequest.builder()
                .firstName("John").lastName("Doe")
                .tel("1234567890").gender("MALE")
                .isBaptised(false).emailAddress("john@example.com")
                .churchId(1L)
                .build();

        com.mikkytrionze.churchmanagement.member.api.response.MemberCreateResponse response =
                com.mikkytrionze.churchmanagement.member.api.response.MemberCreateResponse.builder()
                .id(1L).userId(9L).firstName("John").lastName("Doe")
                .tel("1234567890").credentialStatus("ISSUED")
                .credential(new com.mikkytrionze.churchmanagement.member.api.response.OneTimeCredential(
                        "1234567890", "Temp!Passw0rd1", java.time.Instant.parse("2027-01-01T00:00:00Z")))
                .build();

        when(memberService.saveMember(any(MemberRequest.class))).thenReturn(response);

        mockMvc.perform(post("/api/v1/members")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(1))
                .andExpect(jsonPath("$.userId").value(9))
                .andExpect(jsonPath("$.credentialStatus").value("ISSUED"))
                .andExpect(jsonPath("$.credential.username").value("1234567890"))
                .andExpect(jsonPath("$.credential.temporaryPassword").value("Temp!Passw0rd1"))
                .andExpect(jsonPath("$.credential.expiresAt").value("2027-01-01T00:00:00Z"));
    }

    @Test
    void createWithoutIssuedCredentialNeverReturnsPlaintext() throws Exception {
        MemberRequest request = MemberRequest.builder()
                .firstName("John").lastName("Doe")
                .tel("1234567890").gender("MALE")
                .isBaptised(false).emailAddress("john@example.com")
                .churchId(1L)
                .build();
        com.mikkytrionze.churchmanagement.member.api.response.MemberCreateResponse response =
                com.mikkytrionze.churchmanagement.member.api.response.MemberCreateResponse.builder()
                        .id(2L).userId(null).firstName("John").lastName("Doe")
                        .tel("1234567890").credentialStatus("FAILED")
                        .credentialError(new com.mikkytrionze.churchmanagement.member.api.response
                                .MemberCreateResponse.CredentialError("CREDENTIAL_PROVISIONING_TIMEOUT",
                                        "Credential issuance failed; retry is available"))
                        .build();
        when(memberService.saveMember(any(MemberRequest.class))).thenReturn(response);

        mockMvc.perform(post("/api/v1/members")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.credentialStatus").value("FAILED"))
                .andExpect(jsonPath("$.credential").doesNotExist())
                .andExpect(jsonPath("$.credentialError.code")
                        .value("CREDENTIAL_PROVISIONING_TIMEOUT"));
    }

    @Test
    void retryCredentialReturnsStatusOnly() throws Exception {
        when(memberService.retryCredential(5L)).thenReturn(
                new com.mikkytrionze.churchmanagement.member.api.response.CredentialStatusResponse(
                        5L, 9L, "ISSUED"));

        mockMvc.perform(post("/api/v1/members/5/credentials/retry")
                        .contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.memberId").value(5))
                .andExpect(jsonPath("$.userId").value(9))
                .andExpect(jsonPath("$.credentialStatus").value("ISSUED"))
                .andExpect(jsonPath("$.credential").doesNotExist())
                .andExpect(jsonPath("$.credentialStatus").isString());

        verify(memberService).retryCredential(5L);
    }

    @Test
    void retryForAnAlreadyProvisionedMemberNeverReturnsPlaintext() throws Exception {
        when(memberService.retryCredential(5L)).thenReturn(
                new com.mikkytrionze.churchmanagement.member.api.response.CredentialStatusResponse(
                        5L, 9L, "ISSUED"));

        mockMvc.perform(post("/api/v1/members/5/credentials/retry")
                        .contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.temporaryPassword").doesNotExist())
                .andExpect(jsonPath("$.oneTimePassword").doesNotExist());

        verify(memberService, never()).saveMember(any(MemberRequest.class));
    }

    @Test
    void rejectsMemberCreationWithoutChurchBeforeCallingTheService() throws Exception {
        MemberRequest request = MemberRequest.builder()
                .firstName("John").lastName("Doe")
                .tel("1234567890").gender("MALE")
                .isBaptised(false).emailAddress("john@example.com")
                .churchId(null)
                .build();

        mockMvc.perform(post("/api/v1/members")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.details.fieldErrors[*].field").value(hasItem("churchId")))
                .andExpect(jsonPath("$.details.fieldErrors[*].message").value(hasItem("MEMBER_CHURCH_REQUIRED")));

        verify(memberService, never()).saveMember(any(MemberRequest.class));
    }

    @Test
    void shouldUpdateMember() throws Exception {
        MemberRequest request = MemberRequest.builder()
                .firstName("John").lastName("Doe")
                .tel("1234567890").gender("MALE")
                .isBaptised(false).emailAddress("john@example.com")
                .churchId(1L)
                .build();

        MemberResponse response = MemberResponse.builder()
                .id(1L).firstName("John").lastName("Doe")
                .tel("1234567890")
                .build();

        when(memberService.updateMember(eq(1L), any(UpdateMemberRequest.class))).thenReturn(response);

        mockMvc.perform(put("/api/v1/members/1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(1));
    }

    @Test
    void shouldDeleteMember() throws Exception {
        doNothing().when(memberService).deleteMember(1L);

        mockMvc.perform(delete("/api/v1/members/1")
                        .contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isNoContent());
    }

    @Test
    void shouldSearchMembers() throws Exception {
        MemberResponse response = MemberResponse.builder()
                .id(1L)
                .firstName("John")
                .lastName("Doe")
                .build();

        Page<MemberResponse> page = new PageImpl<>(List.of(response));

        when(memberService.searchMembers(eq("John"), any(PageRequest.class), isNull())).thenReturn(page);

        mockMvc.perform(get("/api/v1/members/search")
                        .param("query", "John")
                        .contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].id").value(1))
                .andExpect(jsonPath("$.content[0].firstName").value("John"));
    }

    @Test
    void shouldForwardBaptisedFilterForAllMembers() throws Exception {
        when(memberService.getAllMembers(any(Pageable.class), eq(false)))
                .thenReturn(new PageImpl<>(List.of()));

        mockMvc.perform(get("/api/v1/members").param("baptised", "false"))
                .andExpect(status().isOk());

        verify(memberService).getAllMembers(any(Pageable.class), eq(false));
    }

    @Test
    void shouldForwardBaptisedFilterForChurchMembers() throws Exception {
        when(memberService.getAllChurchMembers(eq(1L), any(Pageable.class), eq(true)))
                .thenReturn(new PageImpl<>(List.of()));

        mockMvc.perform(get("/api/v1/members/church-members/1").param("baptised", "true"))
                .andExpect(status().isOk());

        verify(memberService).getAllChurchMembers(eq(1L), any(Pageable.class), eq(true));
    }

    @Test
    void shouldForwardBaptisedFilterForSearch() throws Exception {
        when(memberService.searchMembers(eq("John"), any(Pageable.class), eq(true)))
                .thenReturn(new PageImpl<>(List.of()));

        mockMvc.perform(get("/api/v1/members/search").param("query", "John").param("baptised", "true"))
                .andExpect(status().isOk());

        verify(memberService).searchMembers(eq("John"), any(Pageable.class), eq(true));
    }
}
