package com.mikkytrionze.churchmanagement.church.application.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.mikkytrionze.churchmanagement.church.domain.model.Church;
import com.mikkytrionze.churchmanagement.member.domain.model.Member;
import com.mikkytrionze.churchmanagement.member.domain.repository.MemberRepository;
import com.mikkytrionze.churchmanagement.shared.security.AccessTokenGate;
import com.mikkytrionze.churchmanagement.shared.security.SecurityStateReader;
import com.mikkytrionze.churchmanagement.shared.security.TokenRevocationService;
import com.mikkytrionze.infrastructure.jwt.JwtUtil;
import com.mikkytrionze.proto.church.GetChurchRequest;
import com.mikkytrionze.proto.church.GetChurchResponse;
import io.grpc.Status;
import io.grpc.stub.StreamObserver;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/**
 * The gRPC edge applies the same {@link AccessTokenGate} as the HTTP edge: refresh tokens,
 * gated security states and unusable claims are rejected before any identity lookup, and
 * rejections never disclose the subject or an internal message.
 */
@ExtendWith(MockitoExtension.class)
class GrpcChurchTokenGateTest {

    @Mock
    private MemberRepository memberRepository;

    @Mock
    private JwtUtil jwtUtil;

    @Mock
    private TokenRevocationService tokenRevocationService;

    @Mock
    private StreamObserver<GetChurchResponse> responseObserver;

    private GrpcChurchService service;

    @BeforeEach
    void setUp() {
        service = new GrpcChurchService(memberRepository, jwtUtil,
                new AccessTokenGate(tokenRevocationService, new SecurityStateReader()));
    }

    /** A complete, admissible access-token claim set; entries override individual claims. */
    private Map<String, Object> claims(Object... entries) {
        Map<String, Object> claims = new HashMap<>();
        claims.put("type", "access");
        claims.put("perm_epoch", 0L);
        claims.put("must_change_password", false);
        claims.put("onboarding_required", false);
        claims.put("onboarding_missing", List.of());
        claims.put("cred_state", "ACTIVE");
        claims.put("cred_epoch", 0);
        claims.put("sec_state_v", 1);
        for (int i = 0; i < entries.length; i += 2) {
            claims.put((String) entries[i], entries[i + 1]);
        }
        return claims;
    }

    private void signedToken(String token, Map<String, Object> claims) {
        when(jwtUtil.validateJwt(token)).thenReturn(true);
        when(jwtUtil.getTokenIdFromToken(token)).thenReturn("jti-" + token);
        when(jwtUtil.getAllClaims(token)).thenReturn(claims);
    }

    @Test
    void rejectsFractionalUidInsteadOfTruncating() {
        signedToken("good", claims("uid", 42.9d));

        service.getChurchByToken(request("good"), responseObserver);

        assertCode(Status.Code.UNAUTHENTICATED);
        verifyNoInteractions(memberRepository);
    }

    @Test
    void rejectsRefreshToken() {
        // Refresh tokens carry uid but no permission epoch or security state.
        signedToken("refresh", claims("type", "refresh", "uid", 5L));

        service.getChurchByToken(request("refresh"), responseObserver);

        assertCode(Status.Code.UNAUTHENTICATED);
        verifyNoInteractions(memberRepository);
        verify(tokenRevocationService, never()).isEpochStale(any(), any());
    }

    @Test
    void rejectsExpiredCredentialState() {
        signedToken("good", claims("uid", 5L, "cred_state", "EXPIRED"));

        service.getChurchByToken(request("good"), responseObserver);

        assertCode(Status.Code.UNAUTHENTICATED);
        verifyNoInteractions(memberRepository);
    }

    @Test
    void rejectsMustChangePassword() {
        signedToken("good", claims("uid", 5L, "must_change_password", true));

        service.getChurchByToken(request("good"), responseObserver);

        assertCode(Status.Code.UNAUTHENTICATED);
        verifyNoInteractions(memberRepository);
    }

    @Test
    void rejectsPendingOnboarding() {
        signedToken("good", claims("uid", 5L, "onboarding_required", true,
                "onboarding_missing", List.of("PASSWORD")));

        service.getChurchByToken(request("good"), responseObserver);

        assertCode(Status.Code.UNAUTHENTICATED);
        verifyNoInteractions(memberRepository);
    }

    @Test
    void rejectsUnparseablePermissionEpochAsStale() {
        signedToken("good", claims("uid", 5L, "perm_epoch", "not-a-number"));

        service.getChurchByToken(request("good"), responseObserver);

        assertCode(Status.Code.UNAUTHENTICATED);
        verifyNoInteractions(memberRepository);
        verify(tokenRevocationService, never()).isEpochStale(any(), any());
    }

    @Test
    void rejectsUnreadableClaimsAsUnauthenticated() {
        when(jwtUtil.validateJwt("good")).thenReturn(true);
        when(jwtUtil.getAllClaims("good")).thenThrow(new IllegalArgumentException("boom"));

        service.getChurchByToken(request("good"), responseObserver);

        Throwable error = assertCode(Status.Code.UNAUTHENTICATED);
        assertFalse(Status.fromThrowable(error).getDescription().contains("boom"));
        verifyNoInteractions(memberRepository);
    }

    @Test
    void mapsMemberWithoutChurchToUnauthenticated() {
        signedToken("good", claims("uid", 5L));
        when(memberRepository.findByUserId(5L))
                .thenReturn(Optional.of(Member.builder().id(1L).userId(5L).church(null).build()));

        service.getChurchByToken(request("good"), responseObserver);

        assertCode(Status.Code.UNAUTHENTICATED);
        verify(responseObserver, never()).onNext(any());
    }

    @Test
    void mapsChurchWithoutIdToUnauthenticated() {
        signedToken("good", claims("uid", 5L));
        when(memberRepository.findByUserId(5L)).thenReturn(Optional.of(Member.builder()
                .id(1L).userId(5L)
                .church(Church.builder().name("No Id Church").address("X").build())
                .build()));

        service.getChurchByToken(request("good"), responseObserver);

        assertCode(Status.Code.UNAUTHENTICATED);
        verify(responseObserver, never()).onNext(any());
    }

    private GetChurchRequest request(String token) {
        return GetChurchRequest.newBuilder().setToken(token).build();
    }

    private Throwable assertCode(Status.Code code) {
        ArgumentCaptor<Throwable> error = ArgumentCaptor.forClass(Throwable.class);
        verify(responseObserver).onError(error.capture());
        assertEquals(code, Status.fromThrowable(error.getValue()).getCode());
        verify(responseObserver, never()).onCompleted();
        return error.getValue();
    }
}
