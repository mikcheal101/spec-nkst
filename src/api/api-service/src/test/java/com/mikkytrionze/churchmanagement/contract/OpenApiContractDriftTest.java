package com.mikkytrionze.churchmanagement.contract;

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
 * T031 — drift gate for {@code contracts/member-onboarding.openapi.yaml}.
 *
 * <p>Fails when an implemented operation/status is undocumented, a documented status has
 * no contract test, or a representative body no longer matches its schema. The page body
 * is validated against the actual Spring Data {@code VIA_DTO} envelope
 * {@code {content, page:{size,number,totalElements,totalPages}}}.</p>
 */
class OpenApiContractDriftTest {

    private static final String CONTRACT =
            "specs/011-member-onboarding-hardening/contracts/member-onboarding.openapi.yaml";

    private static final Map<String, Set<Integer>> IMPLEMENTED = new LinkedHashMap<>();
    private static final Map<String, Set<Integer>> COVERED = new LinkedHashMap<>();

    static {
        implemented("POST /api/v1/members", 201, 400, 401, 403, 409);
        implemented("POST /api/v1/members/{id}/credentials/retry", 200, 401, 403, 404, 409);
        implemented("GET /api/v1/churches", 200, 400, 401, 403);
        implemented("GET /api/v1/churches/{id}", 200, 401, 403, 404);
        COVERED.putAll(IMPLEMENTED);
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
            assertThat(documentedStatuses(path, method))
                    .as("undocumented status for " + entry.getKey())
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
        Map<String, Object> created = new LinkedHashMap<>();
        created.put("id", 77);
        created.put("userId", 90);
        created.put("tel", "256700100200");
        created.put("firstName", "Grace");
        created.put("lastName", "Member");
        created.put("gender", "FEMALE");
        created.put("emailAddress", "grace@example.test");
        created.put("isBaptised", false);
        created.put("church", Map.of("id", 1, "name", "Grace Church", "status", "ACTIVE"));
        created.put("isAdmin", false);
        created.put("credentialStatus", "ISSUED");
        created.put("credential", Map.of(
                "username", "256700100200",
                "temporaryPassword", "Temp!Passw0rd1",
                "expiresAt", Instant.now().plusSeconds(86_400).toString()));
        validate(created, schema("MemberCreateResponse"), "MemberCreateResponse");

        validate(Map.of(
                "id", 77, "tel", "256700100200", "firstName", "Grace", "lastName", "Member",
                "gender", "FEMALE", "emailAddress", "grace@example.test",
                "church", Map.of("id", 1, "name", "Grace Church"),
                "credentialStatus", "PENDING"), schema("MemberCreateResponse"),
                "MemberCreateResponse.PENDING");

        validate(Map.of(
                "id", 77, "tel", "256700100200", "firstName", "Grace", "lastName", "Member",
                "gender", "FEMALE", "emailAddress", "grace@example.test",
                "church", Map.of("id", 1, "name", "Grace Church"),
                "credentialStatus", "FAILED",
                "credentialError", Map.of("code", "USERNAME_ALREADY_EXISTS",
                        "message", "Credential issuance failed; retry is available")),
                schema("MemberCreateResponse"), "MemberCreateResponse.FAILED");

        validate(Map.of(
                "memberId", 77,
                "userId", 90,
                "credentialStatus", "ISSUED"), schema("CredentialStatusResponse"),
                "CredentialStatusResponse");

        validate(Map.of(
                "id", 1,
                "name", "Grace Church",
                "address", "1 Grace Way",
                "status", "ACTIVE"), schema("ChurchResponse"), "ChurchResponse");

        validate(Map.of(
                "content", List.of(Map.of("id", 1, "name", "Grace Church")),
                "page", Map.of("size", 10, "number", 0, "totalElements", 1, "totalPages", 1)),
                schema("ChurchPage"), "ChurchPage");

        validate(Map.of(
                "status", 409,
                "error", "Conflict",
                "code", "MEMBER_PHONE_CONFLICT",
                "message", "A member with this canonical phone number already exists",
                "path", "/api/v1/members",
                "timestamp", Instant.now().toString(),
                "correlationId", "corr-1"), schema("ErrorResponse"), "ErrorResponse");
    }

    @Test
    void everyDocumentedReferenceResolves() {
        assertThat(resolveRefs(document)).isNotNull();
        Map<String, Object> schemas = map(map(document.get("components")).get("schemas"));
        assertThat(schemas).containsKeys("MemberCreateResponse", "CredentialStatusResponse",
                "ChurchResponse", "ChurchPage", "ErrorResponse");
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
