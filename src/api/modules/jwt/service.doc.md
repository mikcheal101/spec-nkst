# JWT Security Starter (`mikkytrionze-jwt-security-starter`)

## 1. Purpose and Ownership

- Runtime type: **library/starter module** (not a deployable service). Evidence: `src/api/modules/jwt/mikkytrionze-jwt-security-starter/pom.xml` (`packaging` default jar, no Spring Boot app plugin, no `main` class).
- Purpose (from code): provide JWT token generation/validation utilities and shared role/event DTOs for consuming services.
  - JWT core: `com.mikkytrionze.infrastructure.jwt.JwtUtil`, `JwtClaims`, `JwtProperties`, `JwtUtilConfig`.
  - Shared DTOs/events: `com.mikkytrionze.role.application.dto.ERole`, `UserUpdatedEvent`; `com.mikkytrionze.member.application.dto.MemberCreatedEvent`, `MemberDeletedEvent`; `com.mikkytrionze.deacon.application.dto.DeaconCreatedEvent`; `com.mikkytrionze.elder.application.dto.ElderCreatedEvent`; `com.mikkytrionze.churchAdmin.application.dto.ChurchAdminUpdatedEvent`.
- Ownership: not declared in code. `[UNVERIFIED]` (no CODEOWNERS/owner metadata inside module).

## 2. Directory Map

```text
src/api/modules/jwt/
  mikkytrionze-jwt-security-starter/
    pom.xml
    src/main/java/com/mikkytrionze/
      infrastructure/jwt/
        JwtClaims.java
        JwtProperties.java
        JwtUtil.java
        JwtUtilConfig.java
      role/application/dto/
        ERole.java
        UserUpdatedEvent.java
      member/application/dto/
        MemberCreatedEvent.java
        MemberDeletedEvent.java
      deacon/application/dto/
        DeaconCreatedEvent.java
      elder/application/dto/
        ElderCreatedEvent.java
      churchAdmin/application/dto/
        ChurchAdminUpdatedEvent.java
    src/main/resources/META-INF/spring/
      org.springframework.boot.autoconfigure.AutoConfiguration.imports
    src/test/java/com/mikkytrionze/
      infrastructure/jwt/{JwtClaimsTest,JwtPropertiesTest,JwtUtilTest,JwtUtilConfigTest}.java
      role/application/dto/{ERoleTest,UserUpdatedEventTest}.java
      member/application/dto/MemberCreatedEventTest.java
      churchAdmin/application/dto/ChurchAdminUpdatedEventTest.java
    target/   (build output present in tree) [TODO/GAP: generated artifact committed/left in source tree]
```

Notes:
- No `src/main/resources/application*.yml/properties` in module. Configuration is consumed from the host application.
- No `Dockerfile`, Helm chart, or service manifest inside module.

## 3. Architecture and Data Flow

### 3.1 How a consuming service uses this module (inferred from code + consumers)

```mermaid
flowchart LR
    A[Consuming Spring Boot service] -->|depends on jar| B[mikkytrionze-jwt-security-starter]
    B --> C[JwtUtilConfig AutoConfiguration]
    C -->|@ConditionalOnProperty jwt.secret| D[JwtProperties bound from jwt.*]
    D --> E[JwtUtil bean]
    E --> F[Service security filter / auth code]
    F -->|generateToken / validateJwt / getClaims| G[JJWT 0.12.6 + HMAC SHA key]
    B --> H[Shared DTOs: ERole + domain events]
    H --> I[Producer/consumer services share event contract]:::risk

    classDef risk stroke:#d33,stroke-width:2px;
```

- `[UNVERIFIED]` Exact runtime wiring per consumer beyond observed dependency/filter usage. Observed evidence: `src/api/auth/pom.xml` and `src/api/api-service/pom.xml` depend on `mikkytrionze-jwt-security-starter`; `src/api/auth/Dockerfile` and `src/api/api-service/Dockerfile` build/install the module before service build. `src/api/announcement/src/main/java/com/mikkytrionze/announcement/security/JwtAuthFilter.java` injects `JwtUtil` and calls `validateJwt`, `getTokenIdFromToken`, `getAllClaims`, `getSubject`, `getClaim`.

### 3.2 Primary happy path (token issue + validate)

```mermaid
sequenceDiagram
    participant App as Consuming service
    participant Cfg as JwtUtilConfig
    participant Props as JwtProperties
    participant Util as JwtUtil
    participant JJWT as JJWT/Keys

    App->>Cfg: Spring context startup (jwt.secret present)
    Cfg->>Props: Bind jwt.secret / jwt.expiration / jwt.refreshExpiration
    Cfg->>Util: new JwtUtil(props)
    Util->>JJWT: Keys.hmacShaKeyFor(secret UTF-8 bytes)
    App->>Util: generateToken(username, ttlMs, tokenType, extraClaims)
    Util->>JJWT: build signed JWT (id=random UUID, sub, type, iat, exp, claims)
    JJWT-->>App: compact JWT string
    App->>Util: validateJwt(token)
    Util->>JJWT: parseSignedClaims(token) with verify key
    JJWT-->>Util: claims parsed
    Util-->>App: true
```

### 3.3 Key failure path (invalid/missing/expired token or bad config)

```mermaid
sequenceDiagram
    participant App as Consuming service
    participant Cfg as JwtUtilConfig
    participant Util as JwtUtil
    participant JJWT as JJWT

    App->>Cfg: Startup without jwt.secret
    Cfg-->>App: JwtUtil bean not created (@ConditionalOnProperty "jwt.secret")

    Note over App,Util: When bean exists
    App->>Util: validateJwt(null)
    Util-->>App: false
    App->>Util: validateJwt(malformed/expired/wrong-signature/unsupported/empty)
    Util->>JJWT: parseSignedClaims(...)
    JJWT-->>Util: JwtException / IllegalArgumentException
    Util->>Util: log.error(...) and return false
    Util-->>App: false
```

- `[DRIFT]` Failure observability: validation failures are logged at ERROR level (`JwtUtil.validateJwt`) even for expected client-side bad tokens (expired/malformed). This can create noisy error logs/alerts in production. Evidence: `JwtUtil.java` lines 69-85.

## 4. Interfaces and Contracts

### 4.1 Public Java API (exported by jar)

| Symbol | Kind | Contract (from code) |
|---|---|---|
| `com.mikkytrionze.infrastructure.jwt.JwtUtil` | Class | Token generation and validation. Constructors: `JwtUtil(JwtProperties)`, `JwtUtil(String secret, long expirationMs, long refreshExpirationMs)`. Generates HMAC-signed JWT (`Keys.hmacShaKeyFor(secret.getBytes(UTF_8))`). |
| `JwtUtil.generateToken(String username)` | Method | Access token, default `expirationMs`, type `"access"`, no extra claims. |
| `JwtUtil.generateToken(String username, Map<String,Object> extraClaims)` | Method | Access token with extra claims. |
| `JwtUtil.generateToken(String username, String tokenType)` | Method | Uses `refreshExpirationMs` when `tokenType.equals("refresh")`, else `expirationMs`. |
| `JwtUtil.generateToken(String username, long ttlMs, String tokenType)` | Method | Custom TTL/type, no extra claims. |
| `JwtUtil.generateToken(String username, long ttlMs, String tokenType, Map<String,Object> extraClaims)` | Method | Full control; sets `id` UUID, `subject`, `type`, `iat`, `exp`, signs with secret key. |
| `JwtUtil.validate(String)` / `validateJwt(String)` | Method | `null` -> `false`. Parses signed claims; catches `SecurityException`, `MalformedJwtException`, `ExpiredJwtException`, `UnsupportedJwtException`, `IllegalArgumentException`; logs error; returns `false`. |
| `JwtUtil.getClaims(String)` | Method | Parses and returns JJWT `Claims`; throws on invalid token (no catch). |
| `JwtUtil.getSubject/getUsernameFromToken` | Method | Returns subject. |
| `JwtUtil.getTokenId/getTokenIdFromToken` | Method | Returns JTI (`id`). |
| `JwtUtil.getClaim(String,String,Class<T>)` | Method | Returns typed claim. |
| `JwtUtil.getExpirationMs/getExpirationFromToken` | Method | Returns `expiration.getTime() - System.currentTimeMillis()` (remaining ms; may be negative). |
| `JwtUtil.getAllClaims(String)` | Method | Returns claims as `Map<String,Object>`. |
| `com.mikkytrionze.infrastructure.jwt.JwtClaims` | Wrapper class | Wraps JJWT `Claims`; exposes `subject()`, `jti()`, `type()`, `authorities()`, `issuedAt()`, `expiration()`, `get(name,type)`. `authorities()` returns empty set when missing; otherwise maps raw list values with `toString()`. |
| `com.mikkytrionze.infrastructure.jwt.JwtProperties` | `@ConfigurationProperties(prefix="jwt")` | Fields: `secret` (`@NotEmpty`), `expiration` default `3600000`, `refreshExpiration` default `86400000`. |
| `com.mikkytrionze.infrastructure.jwt.JwtUtilConfig` | `@AutoConfiguration` | Registers `JwtUtil` bean when `jwt.secret` is present and `JwtUtil` bean is missing. |

### 4.2 Auto-configuration contract

- Registration file: `src/main/resources/META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports` -> `com.mikkytrionze.infrastructure.jwt.JwtUtilConfig`.
- Conditions on config class (`JwtUtilConfig.java`):
  - `@AutoConfiguration`
  - `@EnableConfigurationProperties(JwtProperties.class)`
  - `@ConditionalOnProperty("jwt.secret")`
  - `@ConditionalOnClass(name = "org.springframework.boot.autoconfigure.AutoConfiguration")`
  - Bean method: `@ConditionalOnMissingBean` for `JwtUtil`.

### 4.3 Shared event/role DTO contracts

| DTO | Fields (from code) | Notes |
|---|---|---|
| `ERole` enum | `SUPER_ADMIN, CHURCH_ADMIN, PASTOR, ELDER, DEACON, TREASURER, MEMBER_BAPTISED, MEMBER_UNBAPTISED` | 8 values. |
| `UserUpdatedEvent` | `memberId`, `userId` | Lombok builder/getter/no-args/all-args. |
| `MemberCreatedEvent` | `memberId`, `eventId`, `username`, `password`, `roles(List<String>)` | Comment states `eventId` is immutable outbox id / consumer dedup key. |
| `MemberDeletedEvent` | `memberId`, `eventId`, `userId`, `username` | Comment states `eventId` is immutable outbox id / consumer dedup key; `userId` may be null. |
| `DeaconCreatedEvent` | `userId`, `deaconId`, `memberId`, `activate` (default `false`) | Lombok `@Data`/builder. |
| `ElderCreatedEvent` | `userId`, `elderId`, `memberId`, `activate` (default `false`) | Lombok `@Data`/builder. |
| `ChurchAdminUpdatedEvent` | `eventId`, `memberId`, `churchId`, `activate` (default `false`) | Manual ctor normalizes `activate==null` to `false`; has 3-arg ctor setting `eventId=null`. |

- `[DRIFT]` Event contract consistency: some events carry `eventId` for dedup (`MemberCreatedEvent`, `MemberDeletedEvent`, `ChurchAdminUpdatedEvent`), others do not (`UserUpdatedEvent`, `DeaconCreatedEvent`, `ElderCreatedEvent`). Consumer dedup/idempotency cannot rely on a uniform field. Evidence: DTO source files listed above.
- `[DRIFT]` `MemberCreatedEvent` includes `password` (plaintext field name/shape). Carrying credentials in shared event payload is a high-risk contract choice. `[UNVERIFIED]` whether payload is encrypted/redacted in transit or storage by producers/consumers.

## 5. Configuration, Secrets, and Feature Flags

| Key | Source | Required | Default | Behavior |
|---|---|---|---|---|
| `jwt.secret` | `JwtProperties.secret` (`@NotEmpty`) | Yes for bean creation | none | `JwtUtilConfig` creates bean only when property exists (`@ConditionalOnProperty`). `JwtProperties` also validates non-empty. |
| `jwt.expiration` | `JwtProperties.expiration` | No | `3600000` ms | Default access-token TTL in `JwtUtil`. |
| `jwt.refreshExpiration` | `JwtProperties.refreshExpiration` | No | `86400000` ms | Refresh-token TTL when `tokenType` is `"refresh"`. |

- No feature flags.
- No environment-variable names defined in module code (Spring Boot property binding may map env vars externally). `[UNVERIFIED]` deployment env var naming.
- Secret handling: secret is passed as raw string into `JwtUtil` and converted to bytes with UTF-8 (`JwtUtil.java` line 26-27). No secret rotation, no KMS/Vault integration, no key ID (`kid`) support.

## 6. State, Storage, and Migrations

- **None.** No database, repository, migration, cache, or persistent store in module code.
- Module is stateless except in-memory configured `SecretKey` and TTL values held by `JwtUtil` instance.
- Evidence: source tree contains only JWT utility/config and DTO classes; no Spring Data/JPA/JDBC/Flyway/Liquibase dependencies in `pom.xml`.

## 7. Bells, Whistles, and Hidden Behaviors

- JTI generation: every `generateToken(... )` sets `id(UUID.randomUUID())`. Evidence: `JwtUtil.generateToken` line 52-59.
- Token type claim: generator always sets claim `type` (`access` default or provided). Evidence: `JwtUtil.java`.
- Refresh selection rule: `generateToken(username, "refresh")` switches TTL to `refreshExpirationMs` by string equality (`tokenType.equals("refresh")`). Non-"refresh" values use access TTL. Evidence: `JwtUtil.java` line 42-44.
- Validation is boolean and swallow-logs exceptions; extraction methods (`getClaims` and callers) do not catch and will throw on invalid tokens.
- `JwtClaims.authorities()` tolerates missing authorities (`null` -> empty set) and coerces list entries with `toString()`. It performs unchecked cast from raw claim list. Evidence: `JwtClaims.java` line 20-27.
- `JwtUtil.getExpirationFromToken/getExpirationMs` returns remaining milliseconds, not absolute expiry; can be negative for expired tokens. Evidence: `JwtUtil.java` line 119-125.
- `JwtProperties` is `@Validated` and marks `secret` as `@NotEmpty`; no minimum length check. JJWT `Keys.hmacShaKeyFor` enforces key length at runtime (throws if too short). `[UNVERIFIED]` exact minimum by JJWT/runtime for configured algorithm.
- `JwtUtilConfig` has `@ConditionalOnClass(name = "org.springframework.boot.autoconfigure.AutoConfiguration")` in addition to being an auto-configuration class. `[UNVERIFIED]` intent; likely redundant guard.
- Module POM declares `spring-kafka` dependency, but no Kafka producer/consumer code exists in module source. `[TODO/GAP]` confirm dependency is required; otherwise remove to reduce attack/dependency surface.
- `target/` directory is present under module path (`src/api/modules/jwt/mikkytrionze-jwt-security-starter/target/...`). `[TODO/GAP]` build output should not be kept in source tree.

## 8. Local Run, Build, and Test

From module root `src/api/modules/jwt/mikkytrionze-jwt-security-starter`:

```bash
mvn test
mvn verify
```

- Build coordinates: `com.mikkytrionze:mikkytrionze-jwt-security-starter:1.0-SNAPSHOT` (`pom.xml`).
- Java: `maven.compiler.source/target` = `25` (`pom.xml`).
- Parent: `spring-boot-starter-parent:4.0.6`.
- Key deps: `jjwt-api/impl/jackson` `0.12.6`, `spring-boot-autoconfigure`, `spring-boot-configuration-processor` (optional), `spring-boot-starter-validation` (optional), `lombok` (optional), `spring-kafka`, test `spring-boot-starter-test`.
- JaCoCo configured in `pom.xml` (`0.8.13`) with `check` bound to `verify`: INSTRUCTION and BRANCH minimum `0.95`.
- Tests present: `JwtUtilTest`, `JwtUtilConfigTest`, `JwtClaimsTest`, `JwtPropertiesTest`, `ERoleTest`, `UserUpdatedEventTest`, `MemberCreatedEventTest`, `ChurchAdminUpdatedEventTest`.
- `[TODO/GAP]` No tests found for `MemberDeletedEvent`, `DeaconCreatedEvent`, `ElderCreatedEvent`. Coverage gate result is `[UNVERIFIED]` in this audit (not executed).

## 9. Container and Chart Binding

- **Not deployable; library module.** No container image, no Helm chart, no Kubernetes manifest, no runtime process.
- Packaging/use evidence:
  - `src/api/auth/pom.xml` declares dependency `com.mikkytrionze:mikkytrionze-jwt-security-starter:1.0-SNAPSHOT`.
  - `src/api/api-service/pom.xml` declares same dependency.
  - `src/api/auth/Dockerfile` copies `modules/jwt/mikkytrionze-jwt-security-starter` and runs `mvn ... install -Dmaven.test.skip=true -Djacoco.skip=true` before building auth.
  - `src/api/api-service/Dockerfile` copies same module and installs it before building api-service.
- `[DRIFT]` Docker build installs the starter with `-Dmaven.test.skip=true -Djacoco.skip=true` (evidence: both Dockerfiles). This speeds image build but bypasses the module's own quality gates at image-build time.

## 10. Manager Risk Register

| Severity | Risk | Evidence | Impact / Notes |
|---|---|---|---|
| High | Shared event carries a `password` field. | `src/main/java/com/mikkytrionze/member/application/dto/MemberCreatedEvent.java` (`private String password`) and test constructs it. | Credential leakage risk if event is logged, stored, replayed, or exposed. `[UNVERIFIED]` transport/storage protections. |
| High | Weak secret can be accepted by configuration shape. | `JwtProperties.secret` only `@NotEmpty` (`JwtProperties.java`); `JwtUtil` uses raw UTF-8 bytes (`JwtUtil.java`). | Weak HMAC secret weakens token integrity. Runtime may fail late for too-short keys; policy/entropy is not enforced. |
| Medium | Event contract is inconsistent for dedup/idempotency. | `MemberCreatedEvent`/`MemberDeletedEvent`/`ChurchAdminUpdatedEvent` have `eventId`; `UserUpdatedEvent`/`DeaconCreatedEvent`/`ElderCreatedEvent` do not. | Consumers cannot apply one uniform replay-protection rule. |
| Medium | Validation logs token parse failures as ERROR. | `JwtUtil.validateJwt` logs every exception with `log.error` (`JwtUtil.java` lines 69-85). | Expired/invalid client tokens can flood error monitoring and hide real faults. |
| Medium | Docker image builds skip starter tests/coverage. | `src/api/auth/Dockerfile`, `src/api/api-service/Dockerfile` use `-Dmaven.test.skip=true -Djacoco.skip=true` for module install. | Broken starter can be packaged when not caught earlier. |
| Medium | DTO test coverage gaps for some shared events. | Tests exist for 5 DTO/JWT classes; no tests found for `MemberDeletedEvent`, `DeaconCreatedEvent`, `ElderCreatedEvent`. | Contract regressions may pass unnoticed; JaCoCo gate result `[UNVERIFIED]`. |
| Low | `spring-kafka` dependency is declared but no Kafka code is in module. | `pom.xml` includes `spring-kafka`; no Kafka classes under `src/main/java`. | Unneeded dependency surface and build weight. `[UNVERIFIED]` transitive need. |
| Low | Build artifact `target/` is present in module directory. | `src/api/modules/jwt/mikkytrionze-jwt-security-starter/target/` exists. | Source-tree noise; risk of stale/confusing artifacts. |
| Low | `JwtClaims.authorities()` performs unchecked cast and `toString()` coercion. | `JwtClaims.java` lines 22-27. | Malformed claim shapes can throw at runtime or mask type issues. |

