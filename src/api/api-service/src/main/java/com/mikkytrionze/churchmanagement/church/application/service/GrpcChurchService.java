package com.mikkytrionze.churchmanagement.church.application.service;

import com.mikkytrionze.churchmanagement.member.domain.model.Member;
import com.mikkytrionze.churchmanagement.member.domain.repository.MemberRepository;
import com.mikkytrionze.churchmanagement.shared.security.IdentityResolver;
import com.mikkytrionze.churchmanagement.shared.security.TokenRevocationService;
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
 * port 7075 - it is not an end-user surface. The HTTP edge ({@code JwtAuthFilter}) owns the
 * credential/onboarding gates before a user token is forwarded here; this endpoint repeats
 * the signature/expiry validation plus the revocation (jti blacklist) and permission-epoch
 * staleness checks so a revoked or stale token cannot resolve identity either way.
 *
 * <p>Identity is resolved immutable-first through {@link IdentityResolver}: the verified
 * {@code uid} claim wins over the mutable subject identifier (tel/email), and a token that
 * carries a uid never falls back to the identifier when the member row is missing - it fails
 * closed with {@code UNAUTHENTICATED}. Identifier lookup remains only for uid-less legacy
 * tokens, so a member who changed tel/email cannot hand their old identifier (and church) to
 * whoever claims it next.</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class GrpcChurchService extends ChurchServiceGrpc.ChurchServiceImplBase {

    private final MemberRepository memberRepository;
    private final JwtUtil jwtUtil;
    private final TokenRevocationService tokenRevocationService;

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
                    .withDescription("An error occurred! " + e.getMessage())
                    .asRuntimeException());
        }
    }

    private com.mikkytrionze.churchmanagement.church.domain.model.Church resolveChurch(String token) {
        if (StringUtils.isBlank(token) || !jwtUtil.validateJwt(token)) {
            log.warn("Invalid or missing JWT token received in gRPC request");
            throw Status.UNAUTHENTICATED
                    .withDescription("Invalid or expired JWT token")
                    .asRuntimeException();
        }
        if (tokenRevocationService.isBlacklisted(jwtUtil.getTokenIdFromToken(token))) {
            throw Status.UNAUTHENTICATED
                    .withDescription("Revoked JWT token")
                    .asRuntimeException();
        }

        Map<String, Object> claims = jwtUtil.getAllClaims(token);
        Long uid = IdentityResolver.uidFrom(claims);
        Long epoch = claims.get("perm_epoch") instanceof Number number ? number.longValue() : null;
        if (tokenRevocationService.isEpochStale(uid, epoch)) {
            throw Status.UNAUTHENTICATED
                    .withDescription("Stale JWT token")
                    .asRuntimeException();
        }

        String identifier = claims.get("sub") == null ? null : claims.get("sub").toString();
        Optional<Member> member = IdentityResolver.resolve(memberRepository, claims, identifier);
        if (member.isEmpty() && IdentityResolver.hasUidClaim(claims)) {
            throw Status.UNAUTHENTICATED
                    .withDescription("No member for the token identity")
                    .asRuntimeException();
        }
        return member.map(Member::getChurch)
                .filter(church -> church != null && church.getId() != null)
                .orElseThrow(() -> new RuntimeException("Church not found for identifier: " + identifier));
    }
}
