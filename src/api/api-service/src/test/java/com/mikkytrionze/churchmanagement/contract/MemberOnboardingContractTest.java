package com.mikkytrionze.churchmanagement.contract;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.mikkytrionze.churchmanagement.TestCacheConfig;
import com.mikkytrionze.churchmanagement.church.api.response.ChurchResponse;
import com.mikkytrionze.churchmanagement.church.domain.service.ChurchService;
import com.mikkytrionze.churchmanagement.churchAdmin.domain.service.SubChurchAdminAssignmentService;
import com.mikkytrionze.churchmanagement.member.api.response.CredentialStatusResponse;
import com.mikkytrionze.churchmanagement.member.api.response.MemberCreateResponse;
import com.mikkytrionze.churchmanagement.member.api.response.OneTimeCredential;
import com.mikkytrionze.churchmanagement.member.domain.service.MemberService;
import com.mikkytrionze.churchmanagement.shared.exception.ConflictException;
import com.mikkytrionze.churchmanagement.shared.exception.ResourceNotFoundException;
import com.mikkytrionze.churchmanagement.shared.security.TokenRevocationService;
import com.mikkytrionze.infrastructure.jwt.JwtUtil;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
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
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/**
 * T030 — the member-onboarding surface in
 * {@code contracts/member-onboarding.openapi.yaml}: create (ISSUED/PENDING/FAILED),
 * credential retry without plaintext, authorization-scoped church search, edit-mode
 * church resolution, and the shared B1 gated/stale token denials on every protected
 * route.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestCacheConfig.class)
class MemberOnboardingContractTest {

    private static final String CREATED = """
            {"tel":"+256 700 100 200","firstName":"Grace","lastName":"Member",
             "gender":"FEMALE","emailAddress":"grace@example.test","churchId":1,
             "isBaptised":false,"address":"1 Grace Way"}
            """;

    @Autowired MockMvc mockMvc;
    @Autowired JwtUtil jwtUtil;
    @MockitoBean MemberService memberService;
    @MockitoBean ChurchService churchService;
    @MockitoBean SubChurchAdminAssignmentService subChurchAdminAssignmentService;
    // Contract semantics do not depend on an ambient Redis: keep the token-revocation checks
    // deterministic so a locally running compose Redis cannot stale these fixed test claims.
    @MockitoBean TokenRevocationService tokenRevocationService;

    // ---------------------------------------------------------------------------------
    // POST /api/v1/members — 201 with ISSUED / PENDING / FAILED
    // ---------------------------------------------------------------------------------

    @Test
    void createMember_issuedReturns201WithOneTimeCredential() throws Exception {
        when(memberService.saveMember(any())).thenReturn(createResponse("ISSUED").toBuilder()
                .credential(new OneTimeCredential("256700100200", "Temp!Passw0rd1", Instant.now().plusSeconds(86_400)))
                .build());

        mockMvc.perform(post("/api/v1/members")
                        .header("Authorization", superAdminBearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(CREATED))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(77))
                .andExpect(jsonPath("$.credentialStatus").value("ISSUED"))
                .andExpect(jsonPath("$.credential.username").value("256700100200"))
                .andExpect(jsonPath("$.credential.temporaryPassword").value("Temp!Passw0rd1"));
    }

    @Test
    void createMember_pendingReturns201WithoutPlaintext() throws Exception {
        when(memberService.saveMember(any())).thenReturn(createResponse("PENDING"));

        mockMvc.perform(post("/api/v1/members")
                        .header("Authorization", superAdminBearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(CREATED))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.credentialStatus").value("PENDING"))
                .andExpect(jsonPath("$.credential").doesNotExist());
    }

    @Test
    void createMember_failedReturns201WithCredentialErrorAndNoPlaintext() throws Exception {
        when(memberService.saveMember(any())).thenReturn(createResponse("FAILED").toBuilder()
                .credentialError(new MemberCreateResponse.CredentialError(
                        "USERNAME_ALREADY_EXISTS", "Credential issuance failed; retry is available"))
                .build());

        mockMvc.perform(post("/api/v1/members")
                        .header("Authorization", superAdminBearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(CREATED))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.credentialStatus").value("FAILED"))
                .andExpect(jsonPath("$.credentialError.code").value("USERNAME_ALREADY_EXISTS"))
                .andExpect(jsonPath("$.credential").doesNotExist());
    }

    @Test
    void createMember_validationFailureReturns400() throws Exception {
        mockMvc.perform(post("/api/v1/members")
                        .header("Authorization", superAdminBearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
    }

    @Test
    void createMember_missingAuthorityReturns403() throws Exception {
        assertError(mockMvc.perform(post("/api/v1/members")
                        .header("Authorization", bearer(activeClaims()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(CREATED)),
                403, "AUTHZ_FORBIDDEN", "/api/v1/members");
    }

    @Test
    void createMember_duplicatePhoneReturns409MemberPhoneConflict() throws Exception {
        when(memberService.saveMember(any())).thenThrow(new ConflictException(
                "MEMBER_PHONE_CONFLICT", "A member with this canonical phone number already exists"));

        assertError(mockMvc.perform(post("/api/v1/members")
                        .header("Authorization", superAdminBearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(CREATED)),
                409, "MEMBER_PHONE_CONFLICT", "/api/v1/members");
    }

    @Test
    void createMember_usernameCollisionReturns409UsernameAlreadyExists() throws Exception {
        when(memberService.saveMember(any())).thenThrow(new ConflictException(
                "USERNAME_ALREADY_EXISTS", "The canonical username is already in use"));

        assertError(mockMvc.perform(post("/api/v1/members")
                        .header("Authorization", superAdminBearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(CREATED)),
                409, "USERNAME_ALREADY_EXISTS", "/api/v1/members");
    }

    // ---------------------------------------------------------------------------------
    // POST /api/v1/members/{id}/credentials/retry — 200 / 403 / 404 / 409
    // ---------------------------------------------------------------------------------

    @Test
    void retryCredential_returns200WithoutPlaintext() throws Exception {
        when(memberService.retryCredential(77L)).thenReturn(new CredentialStatusResponse(77L, 90L, "ISSUED"));

        mockMvc.perform(post("/api/v1/members/77/credentials/retry")
                        .header("Authorization", superAdminBearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.memberId").value(77))
                .andExpect(jsonPath("$.userId").value(90))
                .andExpect(jsonPath("$.credentialStatus").value("ISSUED"))
                .andExpect(jsonPath("$.temporaryPassword").doesNotExist())
                .andExpect(jsonPath("$.credential").doesNotExist())
                .andExpect(content().string(not(containsString("Temp!Passw0rd1"))));
    }

    @Test
    void retryCredential_missingAuthorityReturns403() throws Exception {
        assertError(mockMvc.perform(post("/api/v1/members/77/credentials/retry")
                        .header("Authorization", bearer(activeClaims()))),
                403, "AUTHZ_FORBIDDEN", "/api/v1/members/77/credentials/retry");
    }

    @Test
    void retryCredential_unknownMemberReturns404() throws Exception {
        when(memberService.retryCredential(404L)).thenThrow(new ResourceNotFoundException("Member", 404L));

        assertError(mockMvc.perform(post("/api/v1/members/404/credentials/retry")
                        .header("Authorization", superAdminBearer())),
                404, "NOT_FOUND", "/api/v1/members/404/credentials/retry");
    }

    @Test
    void retryCredential_usernameConflictReturns409() throws Exception {
        when(memberService.retryCredential(77L)).thenThrow(new ConflictException(
                "USERNAME_ALREADY_EXISTS", "The canonical username is already in use"));

        assertError(mockMvc.perform(post("/api/v1/members/77/credentials/retry")
                        .header("Authorization", superAdminBearer())),
                409, "USERNAME_ALREADY_EXISTS", "/api/v1/members/77/credentials/retry");
    }

    // ---------------------------------------------------------------------------------
    // GET /api/v1/churches — 200 / 400 / 403
    // ---------------------------------------------------------------------------------

    @Test
    void searchChurches_returns200WithScopedPage() throws Exception {
        when(churchService.getChurches(any(Pageable.class), eq("grace"))).thenReturn(churchPage());

        mockMvc.perform(get("/api/v1/churches").param("search", "grace")
                        .header("Authorization", superAdminBearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].name").value("Grace Church"))
                .andExpect(jsonPath("$.page.totalElements").value(1));
    }

    @Test
    void searchChurches_overlongTermReturns400() throws Exception {
        assertError(mockMvc.perform(get("/api/v1/churches")
                        .param("search", "x".repeat(101))
                        .header("Authorization", superAdminBearer())),
                400, "BAD_REQUEST", "/api/v1/churches");
    }

    @Test
    void searchChurches_missingAuthorityReturns403() throws Exception {
        assertError(mockMvc.perform(get("/api/v1/churches")
                        .header("Authorization", bearer(activeClaims()))),
                403, "AUTHZ_FORBIDDEN", "/api/v1/churches");
    }

    // ---------------------------------------------------------------------------------
    // GET /api/v1/churches/{id} — 200 / 403 / 404
    // ---------------------------------------------------------------------------------

    @Test
    void getChurch_returns200() throws Exception {
        when(churchService.getChurch(1L)).thenReturn(church());

        mockMvc.perform(get("/api/v1/churches/1").header("Authorization", superAdminBearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(1))
                .andExpect(jsonPath("$.name").value("Grace Church"));
    }

    @Test
    void getChurch_missingAuthorityReturns403() throws Exception {
        assertError(mockMvc.perform(get("/api/v1/churches/1")
                        .header("Authorization", bearer(activeClaims()))),
                403, "AUTHZ_FORBIDDEN", "/api/v1/churches/1");
    }

    @Test
    void getChurch_unknownIdReturns404() throws Exception {
        when(churchService.getChurch(404L)).thenThrow(new ResourceNotFoundException("Church", 404L));

        assertError(mockMvc.perform(get("/api/v1/churches/404")
                        .header("Authorization", superAdminBearer())),
                404, "NOT_FOUND", "/api/v1/churches/404");
    }

    // ---------------------------------------------------------------------------------
    // B1 gated-token denials on every protected route
    // ---------------------------------------------------------------------------------

    @Test
    void gatedTokenDeniesEveryProtectedRouteWith403() throws Exception {
        String gated = bearer(gatedClaims());

        assertError(mockMvc.perform(post("/api/v1/members")
                        .header("Authorization", gated)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(CREATED)),
                403, "AUTH_SECURITY_STATE_REQUIRED", "/api/v1/members");

        assertError(mockMvc.perform(post("/api/v1/members/77/credentials/retry")
                        .header("Authorization", gated)),
                403, "AUTH_SECURITY_STATE_REQUIRED", "/api/v1/members/77/credentials/retry");

        assertError(mockMvc.perform(get("/api/v1/churches").header("Authorization", gated)),
                403, "AUTH_SECURITY_STATE_REQUIRED", "/api/v1/churches");

        assertError(mockMvc.perform(get("/api/v1/churches/1").header("Authorization", gated)),
                403, "AUTH_SECURITY_STATE_REQUIRED", "/api/v1/churches/1");
    }

    @Test
    void staleTokenDeniesEveryProtectedRouteWith401() throws Exception {
        Map<String, Object> stale = activeClaims();
        stale.remove("cred_state");
        String token = bearer(stale);

        assertError(mockMvc.perform(post("/api/v1/members")
                        .header("Authorization", token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(CREATED)),
                401, "AUTH_TOKEN_STALE", "/api/v1/members");

        assertError(mockMvc.perform(post("/api/v1/members/77/credentials/retry")
                        .header("Authorization", token)),
                401, "AUTH_TOKEN_STALE", "/api/v1/members/77/credentials/retry");

        assertError(mockMvc.perform(get("/api/v1/churches").header("Authorization", token)),
                401, "AUTH_TOKEN_STALE", "/api/v1/churches");

        assertError(mockMvc.perform(get("/api/v1/churches/1").header("Authorization", token)),
                401, "AUTH_TOKEN_STALE", "/api/v1/churches/1");
    }

    @Test
    void missingTokenReturns401AuthUnauthorized() throws Exception {
        assertError(mockMvc.perform(get("/api/v1/churches")),
                401, "AUTH_UNAUTHORIZED", "/api/v1/churches");
    }

    // ---------------------------------------------------------------------------------
    // Helpers
    // ---------------------------------------------------------------------------------

    private ResultActions assertError(ResultActions actions, int status, String code, String path)
            throws Exception {
        return actions.andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().is(status))
                .andExpect(jsonPath("$.status").value(status))
                .andExpect(jsonPath("$.error").exists())
                .andExpect(jsonPath("$.code").value(code))
                .andExpect(jsonPath("$.message").exists())
                .andExpect(jsonPath("$.path").value(path))
                .andExpect(jsonPath("$.correlationId").exists())
                .andExpect(jsonPath("$.timestamp").exists());
    }

    private String superAdminBearer() {
        Map<String, Object> claims = activeClaims();
        claims.put("authorities", List.of("ROLE_SUPER_ADMIN"));
        return bearer(claims);
    }

    private String bearer(Map<String, Object> claims) {
        return "Bearer " + jwtUtil.generateToken(
                "contract-user-" + UUID.randomUUID().toString().substring(0, 8),
                3_600_000L, "access", claims);
    }

    private Map<String, Object> activeClaims() {
        Map<String, Object> claims = new HashMap<>();
        claims.put("uid", 1L);
        claims.put("perm_epoch", 0L);
        claims.put("must_change_password", false);
        claims.put("onboarding_required", false);
        claims.put("onboarding_missing", List.of());
        claims.put("cred_state", "ACTIVE");
        claims.put("cred_epoch", 0L);
        claims.put("sec_state_v", 1);
        return claims;
    }

    private Map<String, Object> gatedClaims() {
        Map<String, Object> claims = activeClaims();
        claims.put("must_change_password", true);
        claims.put("onboarding_required", true);
        claims.put("onboarding_missing", List.of("PASSWORD"));
        claims.put("cred_state", "TEMPORARY");
        claims.put("cred_epoch", 1L);
        return claims;
    }

    private MemberCreateResponse createResponse(String credentialStatus) {
        return MemberCreateResponse.builder()
                .id(77L)
                .userId(90L)
                .tel("256700100200")
                .firstName("Grace")
                .lastName("Member")
                .gender("FEMALE")
                .emailAddress("grace@example.test")
                .credentialStatus(credentialStatus)
                .build();
    }

    private Page<ChurchResponse> churchPage() {
        return new PageImpl<>(List.of(church()), PageRequest.of(0, 10), 1);
    }

    private ChurchResponse church() {
        return ChurchResponse.builder()
                .id(1L)
                .name("Grace Church")
                .address("1 Grace Way")
                .status("ACTIVE")
                .build();
    }
}
