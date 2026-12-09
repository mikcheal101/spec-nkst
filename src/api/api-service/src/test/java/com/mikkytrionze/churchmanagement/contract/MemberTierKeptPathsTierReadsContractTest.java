package com.mikkytrionze.churchmanagement.contract;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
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
import com.mikkytrionze.churchmanagement.member.support.MemberTierFixtures;
import com.mikkytrionze.churchmanagement.shared.security.TokenRevocationService;
import com.mikkytrionze.infrastructure.jwt.JwtUtil;
import java.time.LocalDateTime;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.annotation.Transactional;

/** Kept-paths contract for tier-gated contribution and announcement reads. */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestCacheConfig.class)
@Transactional
class MemberTierKeptPathsTierReadsContractTest {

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
    void communicant_contributionReadReturnsRequestedId() throws Exception {
        mockMvc.perform(get("/api/v1/contributions/offering-12")
                        .header("Authorization", tierBearer("kept-communicant",
                                communicantReader.getUserId(), MemberTierFixtures.VERIFIED_COMMUNICANT)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value("offering-12"));
    }

    @Test
    void communicant_announcementReadReturnsRequestedId() throws Exception {
        mockMvc.perform(get("/api/v1/announcements/general-notice")
                        .header("Authorization", tierBearer("kept-communicant",
                                communicantReader.getUserId(), MemberTierFixtures.VERIFIED_COMMUNICANT)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value("general-notice"));
    }

    @Test
    void standard_contributionReadIsDeniedWithoutData() throws Exception {
        // Standard caller is below Verified: exact 403 with no data and no details.
        mockMvc.perform(get("/api/v1/contributions/offering-12")
                        .header("Authorization", tierBearer("kept-standard",
                                standardReader.getUserId(), MemberTierFixtures.STANDARD_MEMBER)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.status").value(403))
                .andExpect(jsonPath("$.error").value("Forbidden"))
                .andExpect(jsonPath("$.code").value("AUTHZ_FORBIDDEN"))
                .andExpect(jsonPath("$.message").value("Access denied"))
                .andExpect(jsonPath("$.details").doesNotExist())
                .andExpect(jsonPath("$.data").doesNotExist())
                .andExpect(header().exists("X-Correlation-ID"));
    }

    @Test
    void guest_announcementReadIsDeniedWithoutData() throws Exception {
        // Guest caller is below Verified: exact 403 with no data and no details.
        mockMvc.perform(get("/api/v1/announcements/general-notice")
                        .header("Authorization", tierBearer("kept-guest",
                                guestReader.getUserId(), MemberTierFixtures.GUEST)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.status").value(403))
                .andExpect(jsonPath("$.error").value("Forbidden"))
                .andExpect(jsonPath("$.code").value("AUTHZ_FORBIDDEN"))
                .andExpect(jsonPath("$.message").value("Access denied"))
                .andExpect(jsonPath("$.details").doesNotExist())
                .andExpect(jsonPath("$.data").doesNotExist())
                .andExpect(header().exists("X-Correlation-ID"));
    }

    @Test
    void deniedAndNonexistent_shareIdenticalDenialWithNoExistenceLeak() throws Exception {
        // Denied and nonexistent ids share one identical 403, so existence never leaks.
        String reader = tierBearer("kept-standard",
                standardReader.getUserId(), MemberTierFixtures.STANDARD_MEMBER);

        MvcResult denied = mockMvc.perform(get("/api/v1/contributions/offering-12")
                        .header("Authorization", reader))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("AUTHZ_FORBIDDEN"))
                .andReturn();

        MvcResult missing = mockMvc.perform(get("/api/v1/contributions/no-such-contribution-404")
                        .header("Authorization", reader))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("AUTHZ_FORBIDDEN"))
                .andExpect(jsonPath("$.message").value("Access denied"))
                .andExpect(jsonPath("$.data").doesNotExist())
                .andReturn();

        assertThat(normalize(denied.getResponse().getContentAsString()))
                .as("denied and nonexistent ids share one identical denial body")
                .isEqualTo(normalize(missing.getResponse().getContentAsString()));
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

    private String tierBearer(String subject, Long uid, String tier) {
        Map<String, Object> claims =
                MemberTierFixtures.claimsForTier(tier, churchA.getId());
        claims.put("uid", uid);
        return "Bearer " + jwtUtil.generateToken(subject, 3_600_000L, "access", claims);
    }

    private String normalize(String json) {
        return json.replaceAll("\"timestamp\":\"[^\"]*\"", "\"timestamp\":\"\"")
                .replaceAll("\"path\":\"[^\"]*\"", "\"path\":\"\"")
                .replaceAll("\"correlationId\":\"[^\"]*\"", "\"correlationId\":\"\"");
    }
}
