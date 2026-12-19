package com.mikkytrionze.churchmanagement.church.application.service;

import com.mikkytrionze.churchmanagement.member.domain.model.Member;
import com.mikkytrionze.churchmanagement.member.domain.repository.MemberRepository;
import com.mikkytrionze.churchmanagement.shared.security.AccessTokenGate;
import com.mikkytrionze.churchmanagement.shared.security.IdentityResolver;
import com.mikkytrionze.infrastructure.jwt.JwtUtil;
import com.mikkytrionze.proto.church.ChurchServiceGrpc;
import com.mikkytrionze.proto.church.GetChurchRequest;
import com.mikkytrionze.proto.church.GetChurchResponse;
import io.grpc.Status;
import io.grpc.StatusRuntimeException;
import io.grpc.stub.StreamObserver;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;

import java.util.Map;
import java.util.Optional;

/**
 * Internal service-to-service gRPC church lookup ({@code ChurchService.GetChurchByToken}),
 * consumed by sibling services (for example announcement) over the plaintext gRPC channel on
 * port 7075 - it is not an end-user surface. The HTTP edge ({@code JwtAuthFilter}) and this
 * endpoint share the same {@link AccessTokenGate}: signature/expiry validation plus
 * revocation, access-token type, permission-epoch staleness and the credential/onboarding
 * security-state gates, so a refresh token, revoked token, stale token or gated principal
 * cannot resolve identity either way.
 *
 * <p>Identity is resolved immutable-first through {@link IdentityResolver}: the verified
 * {@code uid} claim wins over the mutable subject identifier (tel/email), and a token that
 * carries a uid never falls back to the identifier when the member row is missing - it fails
 * closed with {@code UNAUTHENTICATED}. Identifier lookup remains only for uid-less legacy
 * tokens, so a member who changed tel/email cannot hand their old identifier (and church) to
 * whoever claims it next.</p>
 *
 * <p>Rejections never disclose which check failed, the subject, or a database message:
 * identity misses are {@code UNAUTHENTICATED} with a generic description, other failures are
 * a generic {@code INTERNAL}; details go to the log only.</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class GrpcChurchService extends ChurchServiceGrpc.ChurchServiceImplBase {

    private static final String AUTHENTICATION_FAILED = "Invalid or expired JWT token";
    private static final String INTERNAL_FAILURE = "Internal server error";

    private final MemberRepository memberRepository;
    private final JwtUtil jwtUtil;
    private final AccessTokenGate accessTokenGate;

    @Override
    public void getChurchByToken(GetChurchRequest getChurchRequest, StreamObserver<GetChurchResponse> responseObserver) {
        try {
            var church = resolveChurch(getChurchRequest.getToken());

            var response = GetChurchResponse.newBuilder()
                    .setChurchId(church.getId())
                    .setChurchName(church.getName())
                    .build();

            responseObserver.onNext(response);
            responseObserver.onCompleted();
        } catch (StatusRuntimeException rejection) {
            responseObserver.onError(rejection);
        } catch (Exception e) {
            log.error("Error processing getChurchByToken gRPC call", e);
            responseObserver.onError(Status.INTERNAL
                    .withDescription(INTERNAL_FAILURE)
                    .asRuntimeException());
        }
    }

    private com.mikkytrionze.churchmanagement.church.domain.model.Church resolveChurch(String token) {
        if (StringUtils.isBlank(token) || !jwtUtil.validateJwt(token)) {
            log.warn("Invalid or missing JWT token received in gRPC request");
            throw unauthenticated();
        }

        Map<String, Object> claims;
        String jti;
        try {
            claims = jwtUtil.getAllClaims(token);
            jti = jwtUtil.getTokenIdFromToken(token);
        } catch (RuntimeException malformed) {
            log.warn("Unreadable JWT claims received in gRPC request");
            throw unauthenticated();
        }
        AccessTokenGate.Denial denial = accessTokenGate.evaluate(claims, jti);
        if (denial != null) {
            log.warn("gRPC token denied by the shared access-token gate: {}", denial);
            throw unauthenticated();
        }

        String identifier = claims.get("sub") == null ? null : claims.get("sub").toString();
        Optional<Member> member = IdentityResolver.resolve(memberRepository, claims, identifier);
        if (member.isEmpty()) {
            log.warn("No member resolved for the gRPC token identity");
            throw unauthenticated();
        }
        return member.map(Member::getChurch)
                .filter(church -> church != null && church.getId() != null)
                .orElseThrow(() -> {
                    log.warn("Resolved member has no usable church for the gRPC token identity");
                    return unauthenticated();
                });
    }

    private static StatusRuntimeException unauthenticated() {
        return Status.UNAUTHENTICATED
                .withDescription(AUTHENTICATION_FAILED)
                .asRuntimeException();
    }
}
