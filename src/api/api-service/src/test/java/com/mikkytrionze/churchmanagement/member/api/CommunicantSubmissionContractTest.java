package com.mikkytrionze.churchmanagement.member.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.mikkytrionze.churchmanagement.TestCacheConfig;
import com.mikkytrionze.churchmanagement.member.domain.model.MemberProfile;
import com.mikkytrionze.churchmanagement.member.domain.repository.MemberProfileRepository;
import com.mikkytrionze.churchmanagement.member.support.MemberTierFixtures;
import com.mikkytrionze.churchmanagement.shared.security.TokenRevocationService;
import com.mikkytrionze.infrastructure.jwt.JwtUtil;
import java.time.LocalDate;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

/**
 * T102 follow-up: {@code POST /api/v1/members/me/communicant-submission} never answers
 * 500. A fresh-token submission with matching church answers 200 when the member's
 * baptism and communicant evidence is complete and 422 when it is missing or
 * incomplete; identity or scope failures fail closed. The clerk-approval edge still
 * moves a fully-evidenced Standard Member to Verified Communicant.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.MOCK, properties = {
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.autoconfigure.exclude=net.ttddyy.observation.boot.autoconfigure.DataSourceObservationAutoConfiguration,org.springframework.boot.actuate.autoconfigure.observation.ObservationAutoConfiguration,org.springframework.boot.actuate.autoconfigure.observation.web.servlet.WebMvcObservationAutoConfiguration,org.springframework.boot.autoconfigure.kafka.KafkaAutoConfiguration,org.springframework.boot.autoconfigure.data.redis.RedisAutoConfiguration,org.springframework.boot.autoconfigure.data.redis.RedisRepositoriesAutoConfiguration",
        "tier.fixtures.isolation=020"
})
@AutoConfigureMockMvc
@Import(TestCacheConfig.class)
class CommunicantSubmissionContractTest {

    private static final String SUBMISSION_URL = "/api/v1/members/me/communicant-submission";

    @MockitoBean TokenRevocationService tokenRevocationService;

    @Autowired MockMvc mockMvc;
    @Autowired JwtUtil jwtUtil;
    @Autowired JdbcTemplate jdbcTemplate;
    @Autowired MemberProfileRepository memberProfileRepository;

    @BeforeEach
    void seedTierRows() {
        MemberTierFixtures.seedTierData(jdbcTemplate);
    }

    @Test
    void freshTokenSubmission_withoutEvidence_returns422Not500() throws Exception {
        String member = MemberTierFixtures.bearer(
                jwtUtil, "member-5001", MemberTierFixtures.verifiedCommunicantClaims(1L));

        mockMvc.perform(post(SUBMISSION_URL)
                        .header("Authorization", member)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"churchId\":1}"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.submissionStatus").value("EVIDENCE_INCOMPLETE"))
                .andExpect(jsonPath("$.memberId").value("5001"))
                .andExpect(jsonPath("$.churchId").value("1"))
                .andExpect(header().exists("X-Correlation-ID"));
    }

    @Test
    void freshTokenSubmission_withCompleteEvidence_returns200Submitted() throws Exception {
        seedCompleteProfile(8002L, 1L);
        String member = MemberTierFixtures.bearer(
                jwtUtil, "member-8002", MemberTierFixtures.standardMemberClaims(1L));

        mockMvc.perform(post(SUBMISSION_URL)
                        .header("Authorization", member)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"churchId\":1}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.submissionStatus").value("SUBMITTED"))
                .andExpect(jsonPath("$.memberId").value("8002"))
                .andExpect(jsonPath("$.churchId").value("1"))
                .andExpect(header().exists("X-Correlation-ID"));

        mockMvc.perform(get("/api/v1/members/me/tier").header("Authorization", member))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.tier").value("STANDARD_MEMBER"))
                .andExpect(jsonPath("$.version").value(1));
    }

    @Test
    void submission_withoutBody_usesMemberChurch() throws Exception {
        String member = MemberTierFixtures.bearer(
                jwtUtil, "member-5001", MemberTierFixtures.verifiedCommunicantClaims(1L));

        mockMvc.perform(post(SUBMISSION_URL)
                        .header("Authorization", member)
                        .contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.submissionStatus").value("EVIDENCE_INCOMPLETE"))
                .andExpect(header().exists("X-Correlation-ID"));
    }

    @Test
    void submission_ignoresExtraFieldsPerT102() throws Exception {
        String member = MemberTierFixtures.bearer(
                jwtUtil, "member-5001", MemberTierFixtures.verifiedCommunicantClaims(1L));

        mockMvc.perform(post(SUBMISSION_URL)
                        .header("Authorization", member)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"churchId\":1,\"targetMemberId\":5001,"
                                + "\"expectedVersion\":0,\"approved\":true,"
                                + "\"operation\":\"APPROVE_TO_VERIFIED\",\"evidence\":{}}"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.submissionStatus").value("EVIDENCE_INCOMPLETE"));
    }

    @Test
    void submission_withStringOrBlankChurchId_never500() throws Exception {
        String member = MemberTierFixtures.bearer(
                jwtUtil, "member-5001", MemberTierFixtures.verifiedCommunicantClaims(1L));

        mockMvc.perform(post(SUBMISSION_URL)
                        .header("Authorization", member)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"churchId\":\"1\"}"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.submissionStatus").value("EVIDENCE_INCOMPLETE"));

        mockMvc.perform(post(SUBMISSION_URL)
                        .header("Authorization", member)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"churchId\":\"   \"}"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.submissionStatus").value("EVIDENCE_INCOMPLETE"));

        mockMvc.perform(post(SUBMISSION_URL)
                        .header("Authorization", member)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"churchId\":\"not-a-church\"}"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.submissionStatus").value("EVIDENCE_INCOMPLETE"));
    }

    @Test
    void submission_crossChurch_deniesFailClosed() throws Exception {
        String member = MemberTierFixtures.bearer(
                jwtUtil, "member-8002", MemberTierFixtures.standardMemberClaims(1L));

        String body = mockMvc.perform(post(SUBMISSION_URL)
                        .header("Authorization", member)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"churchId\":2}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("AUTHZ_FORBIDDEN"))
                .andExpect(jsonPath("$.message").value("Access denied"))
                .andExpect(header().exists("X-Correlation-ID"))
                .andReturn().getResponse().getContentAsString();

        assertThat(body).doesNotContain("8002");
    }

    @Test
    void submission_unauthenticated_returns401Not500() throws Exception {
        mockMvc.perform(post(SUBMISSION_URL)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"churchId\":1}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("AUTH_UNAUTHORIZED"));
    }

    @Test
    void clerkApproval_withCompleteEvidence_stillApprovesToVerified() throws Exception {
        seedCompleteProfile(4003L, 1L);
        String clerk = MemberTierFixtures.bearer(
                jwtUtil, "clerk-a", MemberTierFixtures.clerkClaims(1L));

        mockMvc.perform(post("/api/v1/members/4003/communicant-approval")
                        .header("Authorization", clerk)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"expectedVersion\":2,\"approved\":true}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.beforeTier").value("STANDARD_MEMBER"))
                .andExpect(jsonPath("$.afterTier").value("VERIFIED_COMMUNICANT"))
                .andExpect(jsonPath("$.version").value(3))
                .andExpect(header().exists("X-Correlation-ID"));
    }

    private void seedCompleteProfile(Long memberId, Long churchId) {
        if (memberProfileRepository.findByMemberId(memberId).isPresent()) {
            return;
        }
        memberProfileRepository.save(MemberProfile.builder()
                .memberId(memberId).churchId(churchId)
                .baptismStatus(MemberProfile.BaptismStatus.BAPTIZED)
                .baptismDate(LocalDate.of(2020, 4, 12)).baptismPlace("Tier Chapel One")
                .communicantStatus(MemberProfile.CommunicantStatus.COMMUNICANT)
                .communicantDate(LocalDate.of(2021, 6, 6)).communicantPlace("Tier Chapel One")
                .completionFlag(true)
                .idempotencyKey("submission-seed-" + memberId + "-" + UUID.randomUUID())
                .build());
    }
}
