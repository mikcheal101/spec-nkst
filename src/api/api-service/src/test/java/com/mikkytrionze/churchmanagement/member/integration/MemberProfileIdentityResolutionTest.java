package com.mikkytrionze.churchmanagement.member.integration;

import static org.hamcrest.Matchers.is;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.mikkytrionze.churchmanagement.TestCacheConfig;
import com.mikkytrionze.churchmanagement.church.domain.model.Church;
import com.mikkytrionze.churchmanagement.church.domain.repository.ChurchRepository;
import com.mikkytrionze.churchmanagement.member.domain.enums.Gender;
import com.mikkytrionze.churchmanagement.member.domain.model.Member;
import com.mikkytrionze.churchmanagement.member.domain.repository.MemberRepository;
import com.mikkytrionze.infrastructure.jwt.JwtUtil;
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
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

/**
 * Regression for the self-service identity rewrite: PATCH /members/me can change the
 * mutable login identifier (tel/email), so resolution must prefer the verified
 * {@code uid} claim over that identifier. Otherwise a member who claims a stale tel
 * hijacks the first member's session (cross-member IDOR).
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestCacheConfig.class)
@Transactional
class MemberProfileIdentityResolutionTest {

    private static final String SELF_URL = "/api/v1/members/me/profile";

    @Autowired MockMvc mockMvc;
    @Autowired JwtUtil jwtUtil;
    @Autowired MemberRepository memberRepository;
    @Autowired ChurchRepository churchRepository;

    private Church church;
    private String suffix;

    @BeforeEach
    void setUp() {
        suffix = UUID.randomUUID().toString().replace("-", "").substring(0, 10);
        church = churchRepository.save(Church.builder()
                .name("Identity Church " + suffix).address("1 Identity Way")
                .status("ACTIVE").churchType("PARENT").build());
    }

    private Member member(String tel, String email, Long userId) {
        return memberRepository.save(Member.builder()
                .tel(tel).emailAddress(email).firstName("Identity").lastName("Member")
                .middleName("T").gender(Gender.MALE).church(church).userId(userId).build());
    }

    private long uid() {
        return Math.abs((long) suffix.hashCode()) * 1000 + 7;
    }

    private String tel(String tag) {
        StringBuilder digits = new StringBuilder("25678");
        for (char c : (tag + suffix).toCharArray()) {
            digits.append(Character.isDigit(c) ? c : Math.abs(c) % 10);
        }
        return digits.toString();
    }

    private String bearer(String subject, Long uid) {
        Map<String, Object> claims = new HashMap<>();
        claims.put("sub", subject);
        if (uid != null) {
            claims.put("uid", uid);
        }
        claims.put("perm_epoch", 0L);
        claims.put("must_change_password", false);
        claims.put("onboarding_required", false);
        claims.put("onboarding_missing", List.of());
        claims.put("cred_state", "ACTIVE");
        claims.put("cred_epoch", 0L);
        claims.put("sec_state_v", 1);
        claims.put("authorities", List.of("ROLE_MEMBER"));
        return "Bearer " + jwtUtil.generateToken(
                subject, 3_600_000L, "access", claims);
    }

    @Test
    void staleIdentifierClaimedByAnotherMemberNeverHijacksTheUidOwner() throws Exception {
        long uidA = uid() + 1;
        long uidB = uid() + 2;
        String telA = tel("a");
        String telB = tel("b");
        Member memberA = member(telA, "a-" + suffix + "@example.test", uidA);
        Member memberB = member(telB, "b-" + suffix + "@example.test", uidB);

        // B rotates its login tel away from telB.
        String telBNew = tel("z");
        mockMvc.perform(patch(SELF_URL)
                        .header("Authorization", bearer(telB, uidB))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"phone\":\"" + telBNew + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id", is(memberB.getId().intValue())));

        // A claims B's old tel.
        mockMvc.perform(patch(SELF_URL)
                        .header("Authorization", bearer(telA, uidA))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"phone\":\"" + telB + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id", is(memberA.getId().intValue())));

        // B's still-valid session carries the stale subject telB but the immutable uid.
        mockMvc.perform(get(SELF_URL).header("Authorization", bearer(telB, uidB)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id", is(memberB.getId().intValue())))
                .andExpect(jsonPath("$.phone", is(telBNew)));

        mockMvc.perform(patch(SELF_URL)
                        .header("Authorization", bearer(telB, uidB))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"address\":\"B only address\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id", is(memberB.getId().intValue())));

        Member savedB = memberRepository.findById(memberB.getId()).orElseThrow();
        Member savedA = memberRepository.findById(memberA.getId()).orElseThrow();
        org.junit.jupiter.api.Assertions.assertEquals("B only address", savedB.getAddress());
        org.springframework.util.Assert.isNull(savedA.getAddress(),
                "A must not be touched by B's patch");
        org.junit.jupiter.api.Assertions.assertEquals(telBNew, savedB.getTel());
        org.junit.jupiter.api.Assertions.assertEquals(telB, savedA.getTel());
    }

    @Test
    void unlinkedMemberKeepsReadAndUpdateAfterChangingTel() throws Exception {
        long noRowUid = uid() + 99;
        String telOld = tel("c");
        Member unlinked = member(telOld, "c-" + suffix + "@example.test", null);

        // uid has no member row: the current identifier still resolves the caller.
        String telNew = tel("q");
        mockMvc.perform(patch(SELF_URL)
                        .header("Authorization", bearer(telOld, noRowUid))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"phone\":\"" + telNew + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id", is(unlinked.getId().intValue())));

        // After the change, the new identifier resolves the same row (still no uid link).
        mockMvc.perform(get(SELF_URL).header("Authorization", bearer(telNew, noRowUid)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id", is(unlinked.getId().intValue())));

        mockMvc.perform(patch(SELF_URL)
                        .header("Authorization", bearer(telNew, noRowUid))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"address\":\"Unlinked address\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.address", is("Unlinked address")));

        Member saved = memberRepository.findById(unlinked.getId()).orElseThrow();
        org.junit.jupiter.api.Assertions.assertEquals(telNew, saved.getTel());
        org.junit.jupiter.api.Assertions.assertEquals("Unlinked address", saved.getAddress());
    }
}
