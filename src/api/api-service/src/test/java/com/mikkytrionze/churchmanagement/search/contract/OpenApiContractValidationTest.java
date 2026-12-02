package com.mikkytrionze.churchmanagement.search.contract;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.fail;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.mikkytrionze.churchmanagement.dashboard.api.response.CounterAvailability;
import com.mikkytrionze.churchmanagement.dashboard.api.response.CounterUnavailableReason;
import com.mikkytrionze.churchmanagement.dashboard.api.response.DashboardResponse;
import com.mikkytrionze.churchmanagement.search.api.response.SearchGroup;
import com.mikkytrionze.churchmanagement.search.api.response.SearchResponse;
import com.mikkytrionze.churchmanagement.search.api.response.SearchResult;
import com.mikkytrionze.churchmanagement.search.api.response.SearchReindexResponse;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.yaml.snakeyaml.Yaml;

/**
 * T095 - validates the implemented search/dashboard/announcement/reindex payloads against the
 * checked-in OpenAPI contract. Every {@code $ref} is resolved before validation; unknown properties
 * are rejected because the documented schemas set {@code additionalProperties: false}.
 */
class OpenApiContractValidationTest {

    private static final String CONTRACT = "specs/010-church-search-live-sync/contracts/search-and-dashboard.openapi.yaml";

    private static Map<String, Object> document;
    private static final ObjectMapper MAPPER = new ObjectMapper()
            .registerModule(new com.fasterxml.jackson.datatype.jsr310.JavaTimeModule())
            .disable(com.fasterxml.jackson.databind.SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);

    @BeforeAll
    static void loadContract() throws IOException {
        Path contract = locate(CONTRACT);
        try (InputStream stream = Files.newInputStream(contract)) {
            @SuppressWarnings("unchecked")
            Map<String, Object> parsed = new Yaml().load(stream);
            document = parsed;
        }
        assertThat(document).isNotNull();
        assertThat(resolveRefs(document)).isNotNull();
    }

    @Test
    void documentsEveryFeatureOperationAndItsRequestCaps() {
        Map<String, Object> paths = map(document.get("paths"));
        assertThat(paths).containsKeys(
                "/api/v1/search",
                "/api/v1/churches",
                "/api/v1/dashboard/counters",
                "/api/v1/announcements/count",
                "/api/v1/admin/search/reindex");

        Map<String, Map<String, Object>> searchParameters = parameterSchemas(paths, "/api/v1/search", "get");
        assertThat(searchParameters.get("q")).containsEntry("maxLength", 200).containsEntry("minLength", 1);
        assertThat(searchParameters.get("limit")).containsEntry("minimum", 1).containsEntry("maximum", 50);
        assertThat(searchParameters.get("page")).containsEntry("minimum", 0);
        assertThat(searchParameters.get("types")).isNotNull();
        assertThat(searchParameters.get("includeEmpty")).containsEntry("type", "boolean");

        Map<String, Map<String, Object>> churchParameters = parameterSchemas(paths, "/api/v1/churches", "get");
        assertThat(churchParameters.get("search")).containsEntry("maxLength", 200);
        assertThat(churchParameters.get("size")).containsEntry("maximum", 100);

        Map<String, Object> groupType = map(map(schema("SearchGroup").get("properties")).get("type"));
        assertThat(groupType.get("enum")).as("documented result types").isEqualTo(List.of("CHURCH", "MEMBER"));
    }

    @Test
    void searchResponseMatchesTheDocumentedShape() throws Exception {
        SearchResponse response = new SearchResponse(
                "grace",
                "grace",
                "ELASTICSEARCH",
                false,
                12,
                List.of(new SearchGroup("CHURCH", "Churches", 1, false,
                        List.of(new SearchResult("CHURCH", 42L, "Gracious Church", "1 Way", null,
                                "/churches/42", List.of("PARENT"))))));

        validate(toMap(response), schema("SearchResponse"), "SearchResponse");

        SearchResponse degraded = new SearchResponse(
                "grace", "grace", "MYSQL_FALLBACK", true, 33,
                List.of(new SearchGroup("MEMBER", "People", 0, false, List.of())));
        validate(toMap(degraded), schema("SearchResponse"), "SearchResponse");
    }

    @Test
    void dashboardCountersMatchTheDocumentedShapeIncludingAvailability() throws Exception {
        Map<String, CounterAvailability> availability = new LinkedHashMap<>();
        availability.put("members", CounterAvailability.available(10));
        availability.put("contributions", CounterAvailability.unavailable(CounterUnavailableReason.NO_PROVIDER_CONFIGURED));
        availability.put("churches", CounterAvailability.available(3));
        availability.put("projects", CounterAvailability.error(CounterUnavailableReason.PROVIDER_ERROR));
        availability.put("announcements", CounterAvailability.unavailable(CounterUnavailableReason.PROVIDER_TIMEOUT));

        DashboardResponse response = DashboardResponse.builder()
                .members(10)
                .churches(3)
                .availability(availability)
                .build();

        validate(toMap(response), schema("DashboardCountersResponse"), "DashboardCountersResponse");
    }

    @Test
    void announcementCountAndReindexResponsesMatchTheDocumentedShape() throws Exception {
        validate(Map.of("count", 7L), schema("AnnouncementCountResponse"), "AnnouncementCountResponse");
        validate(Map.of("count", 0L), schema("AnnouncementCountResponse"), "AnnouncementCountResponse");

        SearchReindexResponse reindex = new SearchReindexResponse(
                true, List.of("CHURCH"), true,
                Instant.parse("2026-12-01T00:00:00Z"), Instant.parse("2026-12-01T00:00:05Z"),
                Map.of("CHURCH", 1L));
        validate(toMap(reindex), schema("SearchReindexResponse"), "SearchReindexResponse");
    }

    @Test
    void everyDocumentedReferenceResolves() {
        assertThat(resolveRefs(document)).isNotNull();
        Map<String, Object> schemas = map(map(document.get("components")).get("schemas"));
        assertThat(schemas).containsKeys("SearchResponse", "SearchGroup", "SearchResult",
                "DashboardCountersResponse", "CounterAvailability", "AnnouncementCountResponse",
                "SearchReindexRequest", "SearchReindexResponse", "ErrorResponse");
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> schema(String name) {
        return map(map(map(document.get("components")).get("schemas")).get(name));
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Map<String, Object>> parameterSchemas(Map<String, Object> paths, String path, String method) {
        Map<String, Object> operation = map(map(paths.get(path)).get(method));
        List<Object> parameters = (List<Object>) operation.get("parameters");
        Map<String, Map<String, Object>> result = new LinkedHashMap<>();
        for (Object raw : parameters) {
            Map<String, Object> parameter = castMap(resolveRefs(map(raw)));
            result.put(String.valueOf(parameter.get("name")), map(parameter.get("schema")));
        }
        return result;
    }

    private static Map<String, Object> toMap(Object value) throws IOException {
        return MAPPER.readValue(MAPPER.writeValueAsString(value),
                new com.fasterxml.jackson.core.type.TypeReference<Map<String, Object>>() { });
    }

    private static void validate(Object value, Map<String, Object> schema, String path) {
        Map<String, Object> resolved = castMap(resolveRefs(schema));
        if (value == null) {
            if (!Boolean.TRUE.equals(resolved.get("nullable"))) {
                fail(path + " must not be null");
            }
            return;
        }
        if (resolved.containsKey("enum")) {
            List<?> allowed = (List<?>) resolved.get("enum");
            assertThat(allowed).as(path + " enum").anyMatch(candidate -> candidate.equals(value));
        }
        String type = String.valueOf(resolved.get("type"));
        switch (type) {
            case "object" -> validateObject(value, resolved, path);
            case "array" -> validateArray(value, resolved, path);
            case "string" -> {
                assertThat(value).as(path).isInstanceOf(String.class);
                String text = (String) value;
                if (resolved.get("maxLength") instanceof Number max) {
                    assertThat(text.codePointCount(0, text.length())).as(path + " maxLength")
                            .isLessThanOrEqualTo(max.intValue());
                }
                if (resolved.get("minLength") instanceof Number min) {
                    assertThat(text.codePointCount(0, text.length())).as(path + " minLength")
                            .isGreaterThanOrEqualTo(min.intValue());
                }
            }
            case "integer" -> {
                assertThat(value).as(path).isInstanceOf(Number.class);
                Number number = (Number) value;
                assertThat(number.doubleValue() % 1).as(path + " must be integral").isZero();
                validateBounds(number, resolved, path);
            }
            case "number" -> {
                assertThat(value).as(path).isInstanceOf(Number.class);
                validateBounds((Number) value, resolved, path);
            }
            case "boolean" -> assertThat(value).as(path).isInstanceOf(Boolean.class);
            default -> fail("Unsupported documented type '" + type + "' at " + path);
        }
    }

    private static void validateBounds(Number value, Map<String, Object> schema, String path) {
        if (schema.get("minimum") instanceof Number minimum) {
            assertThat(value.doubleValue()).as(path + " minimum").isGreaterThanOrEqualTo(minimum.doubleValue());
        }
        if (schema.get("maximum") instanceof Number maximum) {
            assertThat(value.doubleValue()).as(path + " maximum").isLessThanOrEqualTo(maximum.doubleValue());
        }
    }

    private static void validateObject(Object value, Map<String, Object> schema, String path) {
        assertThat(value).as(path).isInstanceOf(Map.class);
        Map<String, Object> object = map(value);
        Map<String, Object> properties = map(schema.get("properties"));
        List<Object> required = schema.get("required") instanceof List<?> list ? new ArrayList<>(list) : List.of();
        for (Object key : required) {
            assertThat(object).as(path + " required " + key).containsKey(String.valueOf(key));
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

    /** Resolves every {@code $ref} in the document and fails on an unresolvable reference. */
    private static Object resolveRefs(Object node) {
        if (node instanceof Map<?, ?> rawMap) {
            Map<String, Object> map = new LinkedHashMap<>();
            for (Map.Entry<?, ?> entry : rawMap.entrySet()) {
                map.put(String.valueOf(entry.getKey()), entry.getValue());
            }
            Object reference = map.get("$ref");
            if (reference instanceof String pointer) {
                Object target = pointer(pointer);
                if (target == null) {
                    fail("Unresolvable $ref: " + pointer);
                }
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
            for (Object item : list) {
                resolved.add(resolveRefs(item));
            }
            return resolved;
        }
        return node;
    }

    private static Object pointer(String reference) {
        if (!reference.startsWith("#/")) {
            return null;
        }
        Object current = document;
        for (String segment : reference.substring(2).split("/")) {
            if (!(current instanceof Map<?, ?> map)) {
                return null;
            }
            current = map.get(segment.replace("~1", "/").replace("~0", "~"));
            if (current == null) {
                return null;
            }
        }
        return current;
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> map(Object value) {
        return value instanceof Map<?, ?> ? (Map<String, Object>) value : Map.of();
    }

    private static Map<String, Object> castMap(Object value) {
        if (!(value instanceof Map<?, ?>)) {
            fail("Expected a resolved object schema but found " + value);
        }
        return map(value);
    }

    private static Path locate(String relative) {
        Path current = Paths.get(System.getProperty("user.dir")).toAbsolutePath();
        while (current != null) {
            Path candidate = current.resolve(relative);
            if (Files.exists(candidate)) {
                return candidate;
            }
            current = current.getParent();
        }
        throw new IllegalStateException("Could not locate " + relative + " from " + System.getProperty("user.dir"));
    }
}
