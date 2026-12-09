package com.mikkytrionze.churchmanagement.church.application.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.mikkytrionze.churchmanagement.church.domain.model.Church;
import com.mikkytrionze.churchmanagement.member.domain.repository.MemberRepository;
import com.mikkytrionze.infrastructure.jwt.JwtUtil;
import com.mikkytrionze.proto.church.GetChurchRequest;
import com.mikkytrionze.proto.church.GetChurchResponse;
import io.grpc.Status;
import io.grpc.stub.StreamObserver;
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
    private StreamObserver<GetChurchResponse> responseObserver;

    private GrpcChurchService service;

    @BeforeEach
    void setUp() {
        service = new GrpcChurchService(memberRepository, jwtUtil);
    }

    @Test
    void getChurchByToken_deliversOwnChurchIdAndName() {
        Church church = Church.builder().id(7L).name("Grace Chapel").address("1 Main St").build();
        when(jwtUtil.validateJwt("good")).thenReturn(true);
        when(jwtUtil.getUsernameFromToken("good")).thenReturn("owner-1");
        when(memberRepository.findChurchByIdentifier("owner-1")).thenReturn(Optional.of(church));

        service.getChurchByToken(request("good"), responseObserver);

        ArgumentCaptor<GetChurchResponse> body = ArgumentCaptor.forClass(GetChurchResponse.class);
        verify(responseObserver).onNext(body.capture());
        assertEquals(7L, body.getValue().getChurchId());
        assertEquals("Grace Chapel", body.getValue().getChurchName());
        verify(responseObserver).onCompleted();
        verify(responseObserver, never()).onError(any());
    }

    @Test
    void getChurchByToken_rejectsBlankTokenWithoutTouchingRepositories() {
        service.getChurchByToken(GetChurchRequest.newBuilder().build(), responseObserver);

        assertCode(Status.Code.UNAUTHENTICATED);
        verifyNoInteractions(memberRepository);
        verifyNoInteractions(jwtUtil);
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
    void getChurchByToken_mapsMissingChurchToInternal() {
        when(jwtUtil.validateJwt("good")).thenReturn(true);
        when(jwtUtil.getUsernameFromToken("good")).thenReturn("ghost");
        when(memberRepository.findChurchByIdentifier("ghost")).thenReturn(Optional.empty());

        service.getChurchByToken(request("good"), responseObserver);

        Throwable error = assertCode(Status.Code.INTERNAL);
        assertEquals(true, Status.fromThrowable(error).getDescription().contains("ghost"));
        verify(responseObserver, never()).onNext(any());
    }

    @Test
    void getChurchByToken_mapsUnexpectedFailureToInternal() {
        when(jwtUtil.validateJwt("good")).thenReturn(true);
        when(jwtUtil.getUsernameFromToken("good")).thenReturn("owner-1");
        when(memberRepository.findChurchByIdentifier("owner-1"))
                .thenThrow(new IllegalStateException("db down"));

        service.getChurchByToken(request("good"), responseObserver);

        Throwable error = assertCode(Status.Code.INTERNAL);
        assertEquals(true, Status.fromThrowable(error).getDescription().contains("db down"));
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
