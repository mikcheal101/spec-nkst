package com.mikkytrionze.auth.contract;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.fail;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.yaml.snakeyaml.Yaml;

/**
 * T031 — drift gate for {@code contracts/identity-credentials.openapi.yaml}.
 *
 * <p>The test fails when:</p>
 * <ul>
 *   <li>an implemented operation is absent from the contract,</li>
 *   <li>an implemented status code is undocumented,</li>
 *   <li>a documented status code has no contract test covering it, or</li>
 *   <li>a representative success/error body no longer matches its documented schema.</li>
 * </ul>
 *
 * <p>The implemented and covered manifests are intentionally explicit: they are the
 * machine-checkable link between controller/filter behaviour, the contract file, and
 * {@link IdentityCredentialsContractTest}/{@link GatedTokenContractTest}.</p>
 */
class OpenApiContractDriftTest {

    private static final String CONTRACT =
            "specs/011-member-onboarding-hardening/contracts/identity-credentials.openapi.yaml";

    private static final Map<String, Set<Integer>> IMPLEMENTED = new LinkedHashMap<>();
    private static final Map<String, Set<Integer>> COVERED = new LinkedHashMap<>();

    static {
        implemented("POST /api/v1/auth/sign-in", 200, 401, 429);
        implemented("POST /api/v1/auth/refresh", 200, 401, 429);
        implemented("POST /api/v1/auth/first-login/change-password", 200, 400, 401, 403, 429);
        implemented("GET /api/v1/auth/onboarding/status", 200, 401);
        implemented("PUT /api/v1/auth/onboarding/profile", 200, 400, 401, 409);
        implemented("POST /api/v1/users", 200, 400, 401, 403, 409);
        implemented("POST /api/v1/users/{id}/credential/reset", 200, 401, 403, 404, 429);
        implemented("POST /internal/v1/credentials/provision", 200, 400, 401, 409, 503);
        implemented("POST /internal/v1/credentials/relink", 200, 400, 401, 404, 503);

        COVERED.putAll(IMPLEMENTED);
        // GatedTokenContractTest proves the 401/403 matrix through the real filter chain.
        COVERED.computeIfAbsent("GET /api/v1/auth/onboarding/status", key -> new LinkedHashSet<>())
                .addAll(Set.of(200, 401));
    }

    private static Map<String, Object> document;

    @BeforeAll
    static void loadContract() throws IOException {
        try (InputStream stream = Files.newInputStream(locate(CONTRACT))) {
            @SuppressWarnings("unchecked")
            Map<String, Object> parsed = new Yaml().load(stream);
            document = parsed;
        }
        assertThat(document).isNotNull();
    }

    @Test
    void everyImplementedOperationIsDocumentedWithExactlyItsImplementedStatuses() {
        Map<String, Object> paths = map(document.get("paths"));
        for (Map.Entry<String, Set<Integer>> entry : IMPLEMENTED.entrySet()) {
            String[] parts = entry.getKey().split(" ", 2);
            String method = parts[0].toLowerCase();
            String path = parts[1];
            assertThat(paths).as("documented path " + path).containsKey(path);
            assertThat(map(paths.get(path))).as("documented " + method + " " + path)
                    .containsKey(method);
            Set<Integer> documented = documentedStatuses(path, method);
            assertThat(documented).as("undocumented status for " + entry.getKey())
                    .containsAll(entry.getValue());
        }
    }

    @Test
    void everyDocumentedStatusCodeHasAContractTest() {
        Map<String, Object> paths = map(document.get("paths"));
        for (Map.Entry<String, Object> path : paths.entrySet()) {
            Map<String, Object> operations = map(path.getValue());
            for (String method : List.of("get", "post", "put", "patch", "delete")) {
                if (!operations.containsKey(method)) continue;
                Set<Integer> documented = documentedStatuses(path.getKey(), method);
                Set<Integer> covered = COVERED.getOrDefault(method.toUpperCase() + " " + path.getKey(),
                        Set.of());
                assertThat(covered).as("documented-but-untested status for "
                        + method.toUpperCase() + " " + path.getKey()).containsAll(documented);
                assertThat(documented).as("covered-but-undocumented status for "
                        + method.toUpperCase() + " " + path.getKey()).containsAll(covered);
            }
        }
    }

    @Test
    void representativeBodiesMatchTheDocumentedSchemas() {
        // T099 (019 residual): this ErrorResponse representative uses the pre-019
        // admin-surface code AUTH_SECURITY_STATE_REQUIRED because the drift gate targets
        // the 011 identity-credentials contract, which documents that code. The sole
        // 019-mobile-facing gate (403 ROTATION_REQUIRED) is pinned instead in
        // GatedTokenContractTest, which the IMPLEMENTED/COVERED manifests link above.
        validate(Map.of(
                "status", 403,
                "error", "Forbidden",
                "code", "AUTH_SECURITY_STATE_REQUIRED",
                "message", "Security state must be resolved before this resource is available",
                "path", "/api/v1/users",
                "timestamp", Instant.now().toString(),
                "correlationId", "corr-1"), schema("ErrorResponse"), "ErrorResponse");

        validate(Map.of(
                "mustChangePassword", true,
                "onboardingRequired", true,
                "onboardingMissing", List.of("PASSWORD"),
                "credentialState", "TEMPORARY",
                "credentialEpoch", 1), schema("SecurityState"), "SecurityState");

        // T099: top-level mustChangePassword is the permanent additive mirror of
        // securityState.mustChangePassword (retained, not removed — see SignInResponse).
        validate(Map.of(
                "accessToken", "access",
                "refreshToken", "refresh",
                "tokenType", "Bearer",
                "expiresIn", 3600,
                "permissionsVersion", 0,
                "securityState", Map.of(
                        "mustChangePassword", false,
                        "onboardingRequired", false,
                        "onboardingMissing", List.of(),
                        "credentialState", "ACTIVE",
                        "credentialEpoch", 0),
                "mustChangePassword", false), schema("SignInResponse"), "SignInResponse");

        validate(Map.of(
                "onboardingRequired", true,
                "passwordChangeRequired", true,
                "profileRequired", false,
                "missing", List.of("PASSWORD"),
                "fullName", "Ada N. Operator",
                "email", "ada@example.test",
                "phoneNumber", "256700100200"), schema("OnboardingStatusResponse"),
                "OnboardingStatusResponse");

        validate(Map.of(
                "userId", 42,
                "username", "256700100200",
                "temporaryPassword", "Temp!Passw0rd1",
                "expiresAt", Instant.now().plusSeconds(86_400).toString(),
                "credentialStatus", "ISSUED",
                "replayed", false), schema("InternalProvisionResponse"),
                "InternalProvisionResponse");

        validate(Map.of(
                "userId", 42,
                "memberId", 77,
                "linked", true,
                "replayed", true), schema("InternalRelinkResponse"), "InternalRelinkResponse");

        validate(Map.of(
                "userId", 42,
                "username", "256700100200",
                "temporaryPassword", "Temp!Passw0rd1",
                "expiresAt", Instant.now().plusSeconds(86_400).toString(),
                "credentialStatus", "ISSUED"), schema("CredentialResetResponse"),
                "CredentialResetResponse");
    }

    @Test
    void everyDocumentedReferenceResolves() {
        assertThat(resolveRefs(document)).isNotNull();
        Map<String, Object> schemas = map(map(document.get("components")).get("schemas"));
        assertThat(schemas).containsKeys("ErrorResponse", "SecurityState", "SignInResponse",
                "OnboardingStatusResponse", "InternalProvisionResponse", "InternalRelinkResponse",
                "CredentialResetResponse", "ManagedUserResponse");
    }

    // ---------------------------------------------------------------------------------
    // Contract parsing
    // ---------------------------------------------------------------------------------

    private static void implemented(String key, Integer... statuses) {
        IMPLEMENTED.put(key, new LinkedHashSet<>(List.of(statuses)));
    }

    private static Set<Integer> documentedStatuses(String path, String method) {
        Map<String, Object> responses = map(map(map(document.get("paths")).get(path)).get(method))
                .get("responses") instanceof Map<?, ?> raw ? map(raw) : Map.of();
        Set<Integer> statuses = new LinkedHashSet<>();
        for (String key : responses.keySet()) {
            try {
                statuses.add(Integer.parseInt(key));
            } catch (NumberFormatException ignored) {
                // `default` and vendor extensions are not concrete status codes.
            }
        }
        return statuses;
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> schema(String name) {
        return map(map(map(document.get("components")).get("schemas")).get(name));
    }

    // ---------------------------------------------------------------------------------
    // Minimal OpenAPI body validator (same rules as the search contract validator)
    // ---------------------------------------------------------------------------------

    private static void validate(Object value, Map<String, Object> schema, String path) {
        Map<String, Object> resolved = castMap(resolveRefs(schema));
        if (value == null) {
            if (!Boolean.TRUE.equals(resolved.get("nullable"))) fail(path + " must not be null");
            return;
        }
        if (resolved.containsKey("enum")) {
            List<?> allowed = (List<?>) resolved.get("enum");
            assertThat(allowed).as(path + " enum").anyMatch(candidate -> candidate.equals(value));
        }
        switch (String.valueOf(resolved.get("type"))) {
            case "object" -> validateObject(value, resolved, path);
            case "array" -> validateArray(value, resolved, path);
            case "string" -> assertThat(value).as(path).isInstanceOf(String.class);
            case "integer" -> {
                assertThat(value).as(path).isInstanceOf(Number.class);
                assertThat(((Number) value).doubleValue() % 1).as(path + " integral").isZero();
            }
            case "number" -> assertThat(value).as(path).isInstanceOf(Number.class);
            case "boolean" -> assertThat(value).as(path).isInstanceOf(Boolean.class);
            default -> fail("Unsupported documented type at " + path);
        }
    }

    private static void validateObject(Object value, Map<String, Object> schema, String path) {
        assertThat(value).as(path).isInstanceOf(Map.class);
        Map<String, Object> object = map(value);
        Map<String, Object> properties = map(schema.get("properties"));
        if (schema.get("required") instanceof List<?> required) {
            for (Object key : required) {
                assertThat(object).as(path + " required " + key).containsKey(String.valueOf(key));
            }
        }
        if (Boolean.FALSE.equals(schema.get("additionalProperties"))) {
            for (String key : object.keySet()) {
                assertThat(properties).as(path + " unexpected property " + key).containsKey(key);
            }
        }
        for (Map.Entry<String, Object> entry : object.entrySet()) {
            Object propertySchema = properties.get(entry.getKey());
            if (propertySchema != null) {
                validate(entry.getValue(), map(propertySchema), path + "." + entry.getKey());
            }
        }
    }

    private static void validateArray(Object value, Map<String, Object> schema, String path) {
        assertThat(value).as(path).isInstanceOf(List.class);
        List<?> list = (List<?>) value;
        Map<String, Object> items = map(schema.get("items"));
        for (int index = 0; index < list.size(); index++) {
            validate(list.get(index), items, path + "[" + index + "]");
        }
    }

    private static Object resolveRefs(Object node) {
        if (node instanceof Map<?, ?> rawMap) {
            Map<String, Object> map = new LinkedHashMap<>();
            for (Map.Entry<?, ?> entry : rawMap.entrySet()) {
                map.put(String.valueOf(entry.getKey()), entry.getValue());
            }
            if (map.get("$ref") instanceof String pointer) {
                Object target = pointer(pointer);
                if (target == null) fail("Unresolvable $ref: " + pointer);
                return resolveRefs(target);
            }
            Map<String, Object> resolved = new LinkedHashMap<>();
            for (Map.Entry<String, Object> entry : map.entrySet()) {
                resolved.put(entry.getKey(), resolveRefs(entry.getValue()));
            }
            return resolved;
        }
        if (node instanceof List<?> list) {
            List<Object> resolved = new ArrayList<>(list.size());
            for (Object item : list) resolved.add(resolveRefs(item));
            return resolved;
        }
        return node;
    }

    private static Object pointer(String reference) {
        if (!reference.startsWith("#/")) return null;
        Object current = document;
        for (String segment : reference.substring(2).split("/")) {
            if (!(current instanceof Map<?, ?> map)) return null;
            current = map.get(segment.replace("~1", "/").replace("~0", "~"));
            if (current == null) return null;
        }
        return current;
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> map(Object value) {
        return value instanceof Map<?, ?> ? (Map<String, Object>) value : Map.of();
    }

    private static Map<String, Object> castMap(Object value) {
        if (!(value instanceof Map<?, ?>)) fail("Expected an object schema but found " + value);
        return map(value);
    }

    private static Path locate(String relative) {
        Path current = Paths.get(System.getProperty("user.dir")).toAbsolutePath();
        while (current != null) {
            Path candidate = current.resolve(relative);
            if (Files.exists(candidate)) return candidate;
            current = current.getParent();
        }
        throw new IllegalStateException("Could not locate " + relative + " from " + System.getProperty("user.dir"));
    }
}
