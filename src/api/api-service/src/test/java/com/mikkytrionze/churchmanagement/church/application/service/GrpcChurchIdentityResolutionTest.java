package com.mikkytrionze.churchmanagement.church.application.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import com.mikkytrionze.churchmanagement.TestCacheConfig;
import com.mikkytrionze.churchmanagement.church.domain.model.Church;
import com.mikkytrionze.churchmanagement.church.domain.repository.ChurchRepository;
import com.mikkytrionze.churchmanagement.member.domain.enums.Gender;
import com.mikkytrionze.churchmanagement.member.domain.model.Member;
import com.mikkytrionze.churchmanagement.member.domain.repository.MemberRepository;
import com.mikkytrionze.infrastructure.jwt.JwtUtil;
import com.mikkytrionze.proto.church.GetChurchRequest;
import com.mikkytrionze.proto.church.GetChurchResponse;
import io.grpc.Status;
import io.grpc.stub.StreamObserver;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.transaction.annotation.Transactional;

/**
 * Regression for the gRPC identity path: the church lookup must resolve the verified
 * {@code uid} claim first, never the mutable JWT subject (tel/email). Otherwise a member
 * who changed tel/email keeps a valid token with the OLD subject, and whoever claims that
 * identifier next determines the church returned (IDOR across churches).
 */
@SpringBootTest
@Import(TestCacheConfig.class)
@Transactional
class GrpcChurchIdentityResolutionTest {

    @Autowired GrpcChurchService grpcChurchService;
    @Autowired JwtUtil jwtUtil;
    @Autowired MemberRepository memberRepository;
    @Autowired ChurchRepository churchRepository;

    private Church churchA;
    private Church churchB;
    private String suffix;

    @BeforeEach
    void setUp() {
        suffix = UUID.randomUUID().toString().replace("-", "").substring(0, 10);
        churchA = churchRepository.save(Church.builder()
                .name("gRPC Church A " + suffix).address("1 A Way")
                .status("ACTIVE").churchType("PARENT").build());
        churchB = churchRepository.save(Church.builder()
                .name("gRPC Church B " + suffix).address("2 B Way")
                .status("ACTIVE").churchType("PARENT").build());
    }

    private Member member(String tel, Long userId, Church church) {
        return memberRepository.save(Member.builder()
                .tel(tel).emailAddress("grpc-" + UUID.randomUUID() + "@example.test")
                .firstName("Grpc").lastName("Member").middleName("T")
                .gender(Gender.MALE).church(church).userId(userId).build());
    }

    private String tel(String tag) {
        StringBuilder digits = new StringBuilder("25678");
        for (char c : (tag + suffix).toCharArray()) {
            digits.append(Character.isDigit(c) ? c : Math.abs(c) % 10);
        }
        return digits.toString();
    }

    private String token(String subject, Long uid) {
        Map<String, Object> claims = new HashMap<>();
        claims.put("sub", subject);
        if (uid != null) {
            claims.put("uid", uid);
            // A legacy token without uid predates perm_epoch too. An epoch claim with no
            // user to compare it against is undeterminable and is denied by the gate.
            claims.put("perm_epoch", 0L);
        }
        claims.put("must_change_password", false);
        claims.put("onboarding_required", false);
        claims.put("onboarding_missing", java.util.List.of());
        claims.put("cred_state", "ACTIVE");
        claims.put("cred_epoch", 0);
        claims.put("sec_state_v", 1);
        return jwtUtil.generateToken(subject, 3_600_000L, "access", claims);
    }

    private Observer call(String token) {
        Observer observer = new Observer();
        grpcChurchService.getChurchByToken(
                GetChurchRequest.newBuilder().setToken(token).build(), observer);
        return observer;
    }

    @Test
    void staleSubjectClaimedByAnotherMemberNeverResolvesToTheirChurch() {
        long uidB = 202L;
        long uidA = 101L;
        String telX = tel("x");
        String telY = tel("y");

        // B rotates its login tel away from telX...
        Member memberB = member(telX, uidB, churchB);
        memberB.setTel(telY);
        memberRepository.saveAndFlush(memberB);

        // ...and A claims the freed identifier.
        member(telX, uidA, churchA);

        // B's still-valid token carries the stale subject telX but the immutable uid.
        Observer observer = call(token(telX, uidB));

        assertNull(observer.error);
        assertEquals(churchB.getId(), observer.response.getChurchId());
        assertEquals(churchB.getName(), observer.response.getChurchName());
    }

    @Test
    void uidWithoutMemberRowFailsClosedInsteadOfResolvingTheSubject() {
        String telX = tel("z");
        member(telX, 101L, churchA);

        Observer observer = call(token(telX, 999L));

        assertNull(observer.response);
        assertEquals(Status.Code.UNAUTHENTICATED,
                Status.fromThrowable(observer.error).getCode());
    }

    @Test
    void legacyTokenWithoutUidStillResolvesByIdentifier() {
        String telX = tel("l");
        member(telX, null, churchB);

        Observer observer = call(token(telX, null));

        assertNull(observer.error);
        assertEquals(churchB.getId(), observer.response.getChurchId());
    }

    private static final class Observer implements StreamObserver<GetChurchResponse> {
        private GetChurchResponse response;
        private Throwable error;

        @Override
        public void onNext(GetChurchResponse value) {
            response = value;
        }

        @Override
        public void onError(Throwable throwable) {
            error = throwable;
        }

        @Override
        public void onCompleted() {
        }
    }
}
