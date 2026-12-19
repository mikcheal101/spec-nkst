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

@ExtendWith(MockitoExtension.class)
class CovPushAdminScopeRound4GrpcTest {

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
    void getChurchByToken_deliversOwnChurchIdAndName() {
        Church church = Church.builder().id(7L).name("Grace Chapel").address("1 Main St").build();
        signedToken("good", claims("sub", "owner-1"));
        when(memberRepository.findByIdentifier("owner-1"))
                .thenReturn(Optional.of(Member.builder().id(1L).tel("owner-1").church(church).build()));

        service.getChurchByToken(request("good"), responseObserver);

        ArgumentCaptor<GetChurchResponse> body = ArgumentCaptor.forClass(GetChurchResponse.class);
        verify(responseObserver).onNext(body.capture());
        assertEquals(7L, body.getValue().getChurchId());
        assertEquals("Grace Chapel", body.getValue().getChurchName());
        verify(responseObserver).onCompleted();
        verify(responseObserver, never()).onError(any());
    }

    @Test
    void getChurchByToken_prefersUidOverTheMutableSubject() {
        Church churchB = Church.builder().id(7L).name("B Church").address("B").build();
        signedToken("good", claims("sub", "stale-tel", "uid", 202L));
        when(memberRepository.findByUserId(202L)).thenReturn(Optional.of(
                Member.builder().id(2L).userId(202L).tel("new-tel").church(churchB).build()));

        service.getChurchByToken(request("good"), responseObserver);

        ArgumentCaptor<GetChurchResponse> body = ArgumentCaptor.forClass(GetChurchResponse.class);
        verify(responseObserver).onNext(body.capture());
        assertEquals(7L, body.getValue().getChurchId());
        verify(memberRepository, never()).findByIdentifier(any());
    }

    @Test
    void getChurchByToken_failsClosedWhenUidHasNoMemberRow() {
        signedToken("good", claims("sub", "stale-tel", "uid", 999L));
        when(memberRepository.findByUserId(999L)).thenReturn(Optional.empty());

        service.getChurchByToken(request("good"), responseObserver);

        assertCode(Status.Code.UNAUTHENTICATED);
        verify(memberRepository, never()).findByIdentifier(any());
        verify(responseObserver, never()).onNext(any());
    }

    @Test
    void getChurchByToken_rejectsUnusableUidWithoutIdentifierFallback() {
        signedToken("good", claims("sub", "stale-tel", "uid", "abc"));

        service.getChurchByToken(request("good"), responseObserver);

        assertCode(Status.Code.UNAUTHENTICATED);
        verifyNoInteractions(memberRepository);
    }

    @Test
    void getChurchByToken_rejectsRevokedToken() {
        signedToken("good", claims("sub", "owner-1"));
        when(tokenRevocationService.isBlacklisted("jti-good")).thenReturn(true);

        service.getChurchByToken(request("good"), responseObserver);

        assertCode(Status.Code.UNAUTHENTICATED);
        verifyNoInteractions(memberRepository);
    }

    @Test
    void getChurchByToken_rejectsStalePermissionEpoch() {
        signedToken("good", claims("sub", "owner-1", "uid", 5L, "perm_epoch", 2L));
        when(tokenRevocationService.isEpochStale(5L, 2L)).thenReturn(true);

        service.getChurchByToken(request("good"), responseObserver);

        assertCode(Status.Code.UNAUTHENTICATED);
        verifyNoInteractions(memberRepository);
    }

    @Test
    void getChurchByToken_rejectsBlankTokenWithoutTouchingRepositories() {
        service.getChurchByToken(GetChurchRequest.newBuilder().build(), responseObserver);

        assertCode(Status.Code.UNAUTHENTICATED);
        verifyNoInteractions(memberRepository);
        verifyNoInteractions(jwtUtil);
        verifyNoInteractions(tokenRevocationService);
    }

    @Test
    void getChurchByToken_rejectsInvalidJwtBeforeResolvingPrincipal() {
        when(jwtUtil.validateJwt("stale")).thenReturn(false);

        service.getChurchByToken(request("stale"), responseObserver);

        assertCode(Status.Code.UNAUTHENTICATED);
        verify(jwtUtil, never()).getUsernameFromToken(any());
        verifyNoInteractions(memberRepository);
    }

    @Test
    void getChurchByToken_mapsMissingChurchToUnauthenticatedWithoutEchoingTheSubject() {
        signedToken("good", claims("sub", "ghost"));
        when(memberRepository.findByIdentifier("ghost")).thenReturn(Optional.empty());

        service.getChurchByToken(request("good"), responseObserver);

        Throwable error = assertCode(Status.Code.UNAUTHENTICATED);
        assertFalse(Status.fromThrowable(error).getDescription().contains("ghost"));
        verify(responseObserver, never()).onNext(any());
    }

    @Test
    void getChurchByToken_mapsUnexpectedFailureToGenericInternal() {
        signedToken("good", claims("sub", "owner-1"));
        when(memberRepository.findByIdentifier("owner-1"))
                .thenThrow(new IllegalStateException("db down"));

        service.getChurchByToken(request("good"), responseObserver);

        Throwable error = assertCode(Status.Code.INTERNAL);
        assertFalse(Status.fromThrowable(error).getDescription().contains("db down"));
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
