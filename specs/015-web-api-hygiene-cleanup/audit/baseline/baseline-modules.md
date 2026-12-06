# Baseline — shared modules (M1, M2, no HTTP surface)

**Feature**: `015-web-api-hygiene-cleanup` (task T004) | **Date**: 2026-12-06
**Method**: Read-only scan. No source file changed.

## M1 — jwt-security-starter

- **Path**: `src/api/modules/jwt/mikkytrionze-jwt-security-starter/`
- **Kind**: Shared Spring Boot starter library (JJWT 0.12.6). It issues and validates tokens. It exposes no HTTP route and no controller.
- **Baseline**: Zero HTTP routes. Hygiene scope covers dead code, duplication, magic values, and version drift only. Log-leak and response-leak do not apply (no HTTP boundary, no personal-data logging).
- **Evidence**: STATIC (library; live HTTP probing does not apply). No gap for T033.

## M2 — grpc-proto

- **Path**: `src/api/modules/grpc-proto/mikkytrionze-grpc-proto/`
- **Kind**: Protobuf 3.25.5 plus gRPC 1.68.1 generated stubs. Plain library, no Spring parent. It defines the `GetChurch` contract. The server side runs in api-service (`GrpcChurchService`, port 7075); the client side runs in announcement.
- **Baseline**: Zero HTTP routes. Hygiene scope covers dead code, duplication, magic values, and contract drift only. Log-leak and response-leak do not apply.
- **Evidence**: STATIC (contract library; live HTTP probing does not apply). gRPC behavior confirmation belongs to T033 only if a later task touches the gRPC boundary.
