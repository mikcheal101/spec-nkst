# grpc-proto (mikkytrionze-grpc-proto) Service Documentation

## 1. Purpose and Ownership

- Runtime type: library/proto contract module. It is not a deployable service.
- Purpose: defines shared gRPC contracts (`.proto`) and generates Java protobuf/gRPC stubs for church microservices.
- Evidence: `src/api/modules/grpc-proto/mikkytrionze-grpc-proto/pom.xml:8-12` (`artifactId` `mikkytrionze-grpc-proto`, `packaging` `jar`, description "Shared gRPC contracts (proto + generated stubs) for Church microservices").
- Ownership: no CODEOWNERS or owner metadata found in this module. `[UNVERIFIED]`

## 2. Directory Map

```text
src/api/modules/grpc-proto/
└── mikkytrionze-grpc-proto/
    ├── pom.xml                                  # Maven build; protobuf/grpc code generation
    ├── .gitignore                               # ignores .idea, .settings, coverage, target, Eclipse files
    ├── .classpath/.project/.settings/           # Eclipse IDE metadata (local)
    ├── .idea/                                   # IntelliJ IDE metadata (local)
    ├── src/main/proto/
    │   ├── church_service.proto                 # ChurchService contract
    │   └── member_service.proto                 # MemberService contract
    └── target/                                  # Local build output; generated sources/classes/jar/plugins/dependencies
```

Evidence: `find src/api/modules/grpc-proto/mikkytrionze-grpc-proto -maxdepth 3 -type f` (source files only under `src/main/proto` and `pom.xml`; `target/` exists locally).

## 3. Architecture and Data Flow

### 3.1 Component/Data Flow

```mermaid
flowchart LR
    Proto["grpc-proto module\nchurch_service.proto + member_service.proto"] --> Gen["protobuf-maven-plugin\ngenerates Java messages + gRPC stubs"]
    Gen --> Jar["mikkytrionze-grpc-proto jar"]

    Jar --> ApiSvc["api-service\nGrpcChurchService extends ChurchServiceGrpc.ChurchServiceImplBase"]
    Jar --> AnnClient["announcement\nChurchGrpcClientImpl uses ChurchServiceGrpc.ChurchServiceBlockingStub"]
    AnnClient -->|"gRPC GetChurchByToken(token)"| ApiSvc

    Jar -.-> MemberSvc["member-service consumer\n[UNVERIFIED] no code reference found"]
    MemberSvc -.->|"MemberService.GetMember\n[UNVERIFIED]"| UnknownImpl["MemberService implementation\n[UNVERIFIED] not found in src/api"]
```

Evidence:
- Contract source: `src/api/modules/grpc-proto/mikkytrionze-grpc-proto/src/main/proto/church_service.proto:10-21`, `member_service.proto:9-22`.
- Build generation: `pom.xml:55-72` (`protobuf-maven-plugin`, goals `compile`, `compile-custom`).
- api-service dependency: `src/api/api-service/pom.xml:224-227` (`mikkytrionze-grpc-proto`).
- api-service server implementation: `src/api/api-service/src/main/java/com/mikkytrionze/churchmanagement/church/application/service/GrpcChurchService.java:45-115` (`extends ChurchServiceGrpc.ChurchServiceImplBase`, implements `getChurchByToken` at `:54-74` and resolves identity in `resolveChurch` at `:76-109`).
- announcement dependency: `src/api/announcement/pom.xml:99-102`.
- announcement client: `src/api/announcement/src/main/java/com/mikkytrionze/announcement/application/grpc/ChurchGrpcClientImpl.java:16-26` (blocking stub call).
- announcement channel/stub config: `src/api/announcement/src/main/java/com/mikkytrionze/announcement/config/GrpcConfig.java:14-29`.
- No `MemberServiceGrpc`/`GetMember` references found outside proto module: `rg` search in `src/api` excluding `target/` returned only proto-module files. `[UNVERIFIED]` no runtime consumer/implementer.

### 3.2 Primary Happy Path (GetChurchByToken)

```mermaid
sequenceDiagram
    participant A as announcement ChurchGrpcClientImpl
    participant S as api-service GrpcChurchService
    participant G as AccessTokenGate
    participant J as JwtUtil
    participant IR as IdentityResolver
    participant R as MemberRepository

    A->>S: GetChurchByToken(GetChurchRequest{token})
    S->>J: validateJwt(token)
    J-->>S: true
    S->>J: getAllClaims(token)
    J-->>S: claims (uid, sub, perm_epoch, ...)
    S->>G: evaluate(claims, jti)
    Note over G: revocation, type=access, uid,<br/>epoch, security state
    G-->>S: ALLOWED or a denial
    S->>IR: resolve(memberRepository, claims, sub)
    IR->>R: findByUserId(uid), or findByIdentifier(sub) only for uid-less legacy tokens
    R-->>IR: Optional(Member) -> Church
    IR-->>S: Optional(Member)
    S-->>A: GetChurchResponse{churchId, churchName}
```

Evidence: `src/api/announcement/src/main/java/com/mikkytrionze/announcement/application/grpc/ChurchGrpcClientImpl.java:19-27`; `src/api/api-service/src/main/java/com/mikkytrionze/churchmanagement/church/application/service/GrpcChurchService.java:55-109`; `src/api/api-service/src/main/java/com/mikkytrionze/churchmanagement/shared/security/IdentityResolver.java:75-81` (`findByUserId(uid)` at `:78`, identifier fallback only for uid-less tokens at `:80`).

### 3.3 Key Failure Path (Invalid/Missing Token)

```mermaid
sequenceDiagram
    participant A as announcement ChurchGrpcClientImpl
    participant S as api-service GrpcChurchService
    participant J as JwtUtil

    A->>S: GetChurchByToken(GetChurchRequest{token blank/invalid})
    S->>S: StringUtils.isBlank(token) || !jwtUtil.validateJwt(token)
    alt blank token
        S-->>A: gRPC Status.UNAUTHENTICATED "Invalid or expired JWT token"
    else invalid token
        S->>J: validateJwt(token)
        J-->>S: false
        S-->>A: gRPC Status.UNAUTHENTICATED "Invalid or expired JWT token"
    end
```

Evidence: `GrpcChurchService.java:76-80` (blank/invalid path: `StringUtils.isBlank(token) || !jwtUtil.validateJwt(token)` throws `UNAUTHENTICATED`). The generic failure path is separate: `GrpcChurchService.java:66-73` passes a `StatusRuntimeException` through and maps any other exception to `Status.INTERNAL` with the fixed description `"Internal server error"` (`INTERNAL_FAILURE`, `:48`), logging the exception server-side only (`:69`). Test evidence: `src/api/api-service/src/test/java/com/mikkytrionze/churchmanagement/church/application/service/CovPushAdminScopeRound4GrpcTest.java:156-174` (blank and invalid token) and `:188-198` (unexpected failure maps to generic `INTERNAL` without the cause message).

## 4. Interfaces and Contracts

### 4.1 Proto Contracts

| Proto file | Package | Java options | Service | RPC | Request | Response |
|---|---|---|---|---|---|---|
| `src/main/proto/church_service.proto` | `com.mikkytrionze.proto.church` | `java_multiple_files=true`, `java_package=com.mikkytrionze.proto.church`, `java_outer_classname=ChurchServiceProto` | `ChurchService` | `GetChurchByToken(GetChurchRequest) returns (GetChurchResponse)` | `token` (`string`, field 1) | `churchId` (`int64`, field 1), `churchName` (`string`, field 2) |
| `src/main/proto/member_service.proto` | `com.mikkytrionze.proto.member` | `java_multiple_files=true`, `java_package=com.mikkytrionze.proto.member`, `java_outer_classname=MemberServiceProto` | `MemberService` | `GetMember(GetMemberRequest) returns (GetMemberResponse)` | `member_id` (`string`, field 1) | `member_id` (`string`, 1), `name` (`string`, 2), `email` (`string`, 3), `telephone` (`string`, 4) |

Evidence: `church_service.proto:1-21`, `member_service.proto:1-22`.

### 4.2 Generated Artifacts

- Generated Java message/stub sources exist under `target/generated-sources/protobuf/java/...` and `target/generated-sources/protobuf/grpc-java/...` (local build output).
- Generated gRPC base/stub classes observed: `MemberServiceGrpc`, `ChurchServiceGrpc` with `*ImplBase`, `*BlockingStub`, `*FutureStub`, `*Stub`, `AsyncService` (class files under `target/classes/...`).
- Generated artifact jar observed locally: `target/mikkytrionze-grpc-proto-1.0-SNAPSHOT.jar`.
- `target/` is ignored by module `.gitignore` (`target` line). Generated outputs are build-time artifacts, not committed source.

### 4.3 Contract Consumers / Implementers (Code Evidence)

| Contract | Role | Evidence | Status |
|---|---|---|---|
| `ChurchService.GetChurchByToken` | Server implementation | `api-service/.../GrpcChurchService.java:45` extends `ChurchServiceGrpc.ChurchServiceImplBase` | Confirmed |
| `ChurchService.GetChurchByToken` | Client caller | `announcement/.../ChurchGrpcClientImpl.java:16-26` uses `ChurchServiceBlockingStub` | Confirmed |
| `MemberService.GetMember` | Any implementation/consumer | No `MemberServiceGrpc`/`GetMemberRequest`/`GetMemberResponse` reference outside proto module | `[UNVERIFIED]` / possible `[DEAD CODE]` contract |

## 5. Configuration, Secrets, and Feature Flags

- No runtime configuration files (`application*.yml/properties`), env vars, secrets, or feature flags exist in this module.
- Build-time properties in `pom.xml:14-20`: `maven.compiler.source/target=25`, `project.build.sourceEncoding=UTF-8`, `grpc.version=1.68.1`, `protobuf.version=3.25.5`.
- Build plugin config: `os-maven-plugin` 1.7.1 (`pom.xml:48-53`), `protobuf-maven-plugin` 0.6.1 (`pom.xml:56-72`), `maven-compiler-plugin` 3.13.0 (`pom.xml:74-81`).
- Consuming service runtime config related to this contract (external to module): announcement configures `grpc.church.server.host` default `localhost`, `grpc.church.server.port` default `7075` (`src/api/announcement/src/main/java/com/mikkytrionze/announcement/config/GrpcConfig.java:14-24`). `[UNVERIFIED]` for other consumers.

## 6. State, Storage, and Migrations

- None.
- Evidence: module contains only proto definitions and Maven build metadata; no datasource/entity/repository/migration files (`src/main/proto` has 2 proto files only, no `src/main/java`, no migration dirs).

## 7. Bells, Whistles, and Hidden Behaviors

- Code generation is build-coupled: `protobuf-maven-plugin` runs `compile` and `compile-custom` goals during Maven build (`pom.xml:64-71`), producing protobuf messages and gRPC Java stubs.
- `java_multiple_files = true` in both protos (`church_service.proto:5`, `member_service.proto:5`) generates separate Java classes per message/service support type.
- Generated sources are present in local `target/` but ignored by git (`.gitignore:4`). A clean checkout has no generated Java unless built. `[UNVERIFIED]` CI build behavior for this module.
- `javax.annotation-api` is `provided` (`pom.xml:38-43`), so consumers/runtime must supply compatible annotation classes when needed.
- `GetChurchByToken` contract carries a raw JWT token in `GetChurchRequest.token` (`church_service.proto:15`). Token handling/validation is implemented by consumer/server (`GrpcChurchService.java:55-109`), not by proto module.
- `GrpcChurchService` maps unexpected exceptions to `Status.INTERNAL` with the fixed description `"Internal server error"` and logs the exception server-side (`GrpcChurchService.java:68-73`). No exception message is sent to the caller. This is a consumer behavior; contract does not constrain error mapping.
- `MemberService` contract exists but has no in-repo implementation/consumer reference outside this module. `[DEAD CODE]` candidate / `[UNVERIFIED]`.

## 8. Local Run, Build, and Test

- Build/install (from module): `cd src/api/modules/grpc-proto/mikkytrionze-grpc-proto && mvn clean install`.
- Code generation only: `cd src/api/modules/grpc-proto/mikkytrionze-grpc-proto && mvn clean generate-sources` (protobuf plugin bound to compile goals; generate-sources may still trigger plugin depending on Maven lifecycle). `[UNVERIFIED]` exact minimal command used by team.
- Consuming Docker builds install this module first:
  - `src/api/api-service/Dockerfile:9-12` copies module and runs `mvn -q -f modules/grpc-proto/mikkytrionze-grpc-proto/pom.xml install -Dmaven.test.skip=true -Djacoco.skip=true`.
  - `src/api/announcement/Dockerfile:9-12` same pattern.
- Tests: no `src/test` directory and no test files found in module. `[TODO/GAP]` no contract/compatibility tests.

## 9. Container and Chart Binding

- Not deployable; library module.
- No Dockerfile, Helm chart, Kubernetes manifest, or runtime entrypoint in `src/api/modules/grpc-proto`.
- Packaging path: built as Maven jar (`pom.xml:10`) and installed into local Maven repo for consuming services.
- Consumer packaging evidence: `api-service` and `announcement` Dockerfiles copy `modules/grpc-proto/mikkytrionze-grpc-proto` and run `mvn ... install` before building the service (`src/api/api-service/Dockerfile:9-12`, `src/api/announcement/Dockerfile:9-12`).

## 10. Manager Risk Register

| Severity | Risk | Evidence | Impact | Status |
|---|---|---|---|---|
| High | `MemberService` proto has no confirmed consumer or server implementation in `src/api` | `member_service.proto:9-22`; `rg` found references only under `src/api/modules/grpc-proto/mikkytrionze-grpc-proto/src/main/proto` and generated `target/` | Contract can drift or remain dead; maintenance cost without runtime value | `[UNVERIFIED]` / `[DEAD CODE]` candidate |
| High | Auth token is carried as raw string in gRPC request contract | `church_service.proto:14-16` (`GetChurchRequest.token`); client sends token (`ChurchGrpcClientImpl.java:22-26`) | Sensitive credential crosses service boundary; logging/interceptor mistakes can leak tokens | Confirmed contract design |
| Low | Server maps internal errors to gRPC `INTERNAL` with a generic description; exception detail stays in server logs | `GrpcChurchService.java:68-73` returns the fixed `INTERNAL_FAILURE` (`"Internal server error"`, `:48`) and logs the exception (`:69`); `CovPushAdminScopeRound4GrpcTest.java:188-198` asserts the description does not contain the cause message | Callers get no internal detail; residual risk is log-side exposure only | Mitigated in consumer implementation |
| Medium | No automated tests for proto module | No `src/test` files; `pom.xml` has no test plugins/dependencies | Contract changes (field/type/RPC) can break consumers without module-level detection | `[TODO/GAP]` |
| Medium | gRPC client channel uses plaintext | `announcement/.../GrpcConfig.java:21-24` uses `ManagedChannelBuilder.forAddress(...).usePlaintext()` | Token and response data can be exposed on untrusted networks | Confirmed in consumer config |
| Low | Build artifacts (`target/`) are present locally in module directory | `target/` exists; `.gitignore` ignores `target` | Noise in local audits; stale generated artifacts can confuse manual inspection | Confirmed local state |
| Low | Java/toolchain is pinned to Java 25 and specific protoc/grpc versions | `pom.xml:15-20`, `78-80` | Builds fail on environments without matching JDK/tooling | Confirmed |

