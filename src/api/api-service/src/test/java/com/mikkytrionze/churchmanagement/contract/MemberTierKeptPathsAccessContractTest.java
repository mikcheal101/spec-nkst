package com.mikkytrionze.churchmanagement.contract;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.mikkytrionze.churchmanagement.TestCacheConfig;
import com.mikkytrionze.churchmanagement.church.domain.model.Church;
import com.mikkytrionze.churchmanagement.church.domain.repository.ChurchRepository;
import com.mikkytrionze.churchmanagement.member.domain.enums.Gender;
import com.mikkytrionze.churchmanagement.member.domain.enums.MemberTier;
import com.mikkytrionze.churchmanagement.member.domain.model.Member;
import com.mikkytrionze.churchmanagement.member.domain.model.MemberVerificationStatus;
import com.mikkytrionze.churchmanagement.member.domain.repository.MemberRepository;
import com.mikkytrionze.churchmanagement.member.domain.repository.MemberVerificationStatusRepository;
import com.mikkytrionze.churchmanagement.shared.security.TokenRevocationService;
import com.mikkytrionze.infrastructure.jwt.JwtUtil;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

/** Kept-paths contract for the verification access surface only. */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestCacheConfig.class)
@Transactional
class MemberTierKeptPathsAccessContractTest {

    private static final String ACCESS_URL = "/api/v1/members/me/verification/access";

    @Autowired MockMvc mockMvc;
    @Autowired JwtUtil jwtUtil;
    @Autowired ChurchRepository churchRepository;
    @Autowired MemberRepository memberRepository;
    @Autowired MemberVerificationStatusRepository verificationStatusRepository;
    @MockitoBean TokenRevocationService tokenRevocationService;

    private Church churchA;
    private Church churchB;
    private Member verifiedMember;
    private Member pendingMember;
    private Member communicantReader;
    private Member standardReader;
    private Member guestReader;

    @BeforeEach
    void setUp() {
        churchA = churchRepository.save(Church.builder()
                .name("Kept Paths Church A").address("1 Kept Way")
                .status("ACTIVE").churchType("PARENT").build());
        churchB = churchRepository.save(Church.builder()
                .name("Kept Paths Church B").address("2 Kept Way")
                .status("ACTIVE").churchType("PARENT").build());

        verifiedMember = saveMember(churchA, "+234910100101", "kept.verified@example.test", 41101L,
                MemberTier.STANDARD_MEMBER);
        seedStatus(verifiedMember.getId(), MemberVerificationStatus.VERIFIED);
        pendingMember = saveMember(churchA, "+234910100102", "kept.pending@example.test", 41102L,
                MemberTier.STANDARD_MEMBER);
        seedStatus(pendingMember.getId(), MemberVerificationStatus.PENDING_VERIFICATION);

        communicantReader = saveMember(churchA, "+234910100103", "kept.communicant@example.test",
                41103L, MemberTier.VERIFIED_COMMUNICANT);
        standardReader = saveMember(churchA, "+234910100104", "kept.standard@example.test", 41104L,
                MemberTier.STANDARD_MEMBER);
        guestReader = saveMember(churchA, "+234910100105", "kept.guest@example.test", 41105L,
                MemberTier.GUEST);
    }

    @Test
    void access_verifiedMemberInOwnChurchIsGrantedForContributions() throws Exception {
        mockMvc.perform(post(ACCESS_URL)
                        .header("Authorization", bearer(verifiedMember.getUserId()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(accessBody("contributions", churchA.getId())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.granted").value(true))
                .andExpect(jsonPath("$.feature").value("contributions"))
                .andExpect(jsonPath("$.churchId").value(churchA.getId().intValue()))
                .andExpect(jsonPath("$.status").value("verified"));
    }

    @Test
    void access_pendingMemberIsStatusGatedForContributions() throws Exception {
        mockMvc.perform(post(ACCESS_URL)
                        .header("Authorization", bearer(pendingMember.getUserId()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(accessBody("contributions", churchA.getId())))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.status").value(403))
                .andExpect(jsonPath("$.error").value("STATUS_GATED"))
                .andExpect(jsonPath("$.currentStatus").value("pending_verification"))
                .andExpect(jsonPath("$.requestedStatus").value("verified"))
                .andExpect(jsonPath("$.requestId").exists());
    }

    @Test
    void access_directoryRestrictedIsRejectedAsUnknownFeature() throws Exception {
        mockMvc.perform(post(ACCESS_URL)
                        .header("Authorization", bearer(verifiedMember.getUserId()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(accessBody("directory_restricted", churchA.getId())))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.status").value(422))
                .andExpect(jsonPath("$.error").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.fields.feature").exists())
                .andExpect(jsonPath("$.requestId").exists());
    }

    @Test
    void access_workflowsRestrictedIsRejectedAsUnknownFeature() throws Exception {
        mockMvc.perform(post(ACCESS_URL)
                        .header("Authorization", bearer(verifiedMember.getUserId()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(accessBody("workflows_restricted", churchA.getId())))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.status").value(422))
                .andExpect(jsonPath("$.error").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.fields.feature").exists())
                .andExpect(jsonPath("$.requestId").exists());
    }

    @Test
    void access_crossChurchContributionsIsDeniedWithoutDisclosure() throws Exception {
        String body = mockMvc.perform(post(ACCESS_URL)
                        .header("Authorization", bearer(verifiedMember.getUserId()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(accessBody("contributions", churchB.getId())))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.status").value(403))
                .andExpect(jsonPath("$.error").value("CROSS_CHURCH_DENIED"))
                .andExpect(jsonPath("$.requestId").exists())
                .andReturn().getResponse().getContentAsString();

        assertThat(body).doesNotContain("granted");
    }

    @Test
    void access_unauthenticatedIsDenied() throws Exception {
        mockMvc.perform(post(ACCESS_URL)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(accessBody("contributions", 1L)))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401))
                .andExpect(jsonPath("$.error").value("UNAUTHENTICATED"));
    }

    private Member saveMember(Church church, String tel, String email, long userId, MemberTier tier) {
        return memberRepository.save(Member.builder()
                .tel(tel).firstName("Kept").lastName("Paths" + userId).middleName("T")
                .emailAddress(email).gender(Gender.FEMALE)
                .church(church).userId(userId).tier(tier).build());
    }

    private void seedStatus(Long memberId, String statusValue) {
        verificationStatusRepository.save(MemberVerificationStatus.builder()
                .memberId(memberId)
                .status(statusValue)
                .effectiveAt(LocalDateTime.now()).actorId(10L).build());
    }

    private String accessBody(String feature, long churchId) {
        return "{\"feature\":\"" + feature + "\",\"churchId\":" + churchId + "}";
    }

    private String bearer(Long uid) {
        Map<String, Object> claims = new HashMap<>();
        claims.put("uid", uid);
        claims.put("perm_epoch", 0L);
        claims.put("must_change_password", false);
        claims.put("onboarding_required", false);
        claims.put("onboarding_missing", List.of());
        claims.put("cred_state", "ACTIVE");
        claims.put("cred_epoch", 0L);
        claims.put("sec_state_v", 1);
        claims.put("authorities", new ArrayList<>(List.of("ROLE_MEMBER")));
        return "Bearer " + jwtUtil.generateToken(
                "kept-paths-" + UUID.randomUUID().toString().substring(0, 8),
                3_600_000L, "access", claims);
    }
}
