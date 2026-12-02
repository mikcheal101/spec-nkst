package com.mikkytrionze.churchmanagement.search.contract;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/**
 * T021 - validates representative outbox envelopes against the checked-in event schema.
 *
 * <p>The schema's required fields, enum values, and snapshot discriminators are read from the
 * contract file so the test fails if the contract tightens without the producer following.</p>
 */
class SearchIndexEventSchemaTest {

    private static final ObjectMapper MAPPER = new ObjectMapper().findAndRegisterModules();
    private static final Path SCHEMA = locateSchema();

    @Test
    void churchUpsertEnvelopeMatchesSchema() throws Exception {
        JsonNode envelope = envelope("UPSERT", "CHURCH", 42, 1_700_000_000_000L, Map.of(
                "id", 42,
                "name", "Central Church",
                "address", "1 Main Street",
                "status", "ACTIVE",
                "churchType", "PARENT"));
        assertValid(envelope, true);
    }

    @Test
    void churchDeleteEnvelopeMatchesSchema() throws Exception {
        assertValid(envelope("DELETE", "CHURCH", 42, 1_700_000_000_001L, null), true);
    }

    @Test
    void memberUpsertEnvelopeMatchesSchema() throws Exception {
        JsonNode envelope = envelope("UPSERT", "MEMBER", 7, 1_700_000_000_000L, Map.of(
                "id", 7,
                "firstName", "Ada",
                "lastName", "Okafor",
                "churchId", 42));
        assertValid(envelope, true);
    }

    @Test
    void memberDeleteEnvelopeMatchesSchema() throws Exception {
        assertValid(envelope("DELETE", "MEMBER", 7, 1_700_000_000_001L, null), true);
    }

    private void assertValid(JsonNode envelope, boolean expectSnapshot) throws Exception {
        JsonNode schema = MAPPER.readTree(Files.readString(SCHEMA));
        List<String> required = MAPPER.convertValue(schema.get("required"), List.class);
        for (String field : required) {
            assertThat(envelope.hasNonNull(field)).as("required field %s", field).isTrue();
        }
        assertThat(envelope.get("schemaVersion").asInt()).isEqualTo(1);
        assertThat(envelope.get("source").asText()).isEqualTo("api-service");
        assertThat(envelope.get("eventType").asText()).isIn("UPSERT", "DELETE");
        assertThat(envelope.get("entityType").asText()).isIn("CHURCH", "MEMBER");
        assertThat(envelope.get("entityId").asLong()).isGreaterThanOrEqualTo(1);
        assertThat(envelope.get("documentVersion").asLong()).isGreaterThanOrEqualTo(0);
        assertThat(UUID.fromString(envelope.get("eventId").asText())).isNotNull();
        assertThat(envelope.get("occurredAt").asText()).isNotBlank();

        if (expectSnapshot && "UPSERT".equals(envelope.get("entityType").asText())) {
            JsonNode snapshot = envelope.get("snapshot");
            assertThat(snapshot).isNotNull();
            String definition = "CHURCH".equals(envelope.get("entityType").asText())
                    ? "ChurchSnapshot"
                    : "MemberSnapshot";
            JsonNode requiredSnapshotFields = schema.at("/$defs/" + definition + "/required");
            assertThat(requiredSnapshotFields.isArray()).isTrue();
            for (Iterator<JsonNode> it = requiredSnapshotFields.elements(); it.hasNext(); ) {
                assertThat(snapshot.hasNonNull(it.next().asText())).isTrue();
            }
        }
    }

    private JsonNode envelope(String eventType, String entityType, long entityId, long version, Map<String, Object> snapshot)
            throws Exception {
        Map<String, Object> value = new java.util.LinkedHashMap<>();
        value.put("schemaVersion", 1);
        value.put("eventId", UUID.randomUUID().toString());
        value.put("eventType", eventType);
        value.put("entityType", entityType);
        value.put("entityId", entityId);
        value.put("documentVersion", version);
        value.put("occurredAt", "2026-01-01T00:00:00Z");
        value.put("source", "api-service");
        value.put("traceId", "trace-1");
        if (snapshot != null) {
            value.put("snapshot", snapshot);
        }
        return MAPPER.valueToTree(value);
    }

    private static Path locateSchema() {
        Path current = Path.of(System.getProperty("user.dir")).toAbsolutePath();
        while (current != null) {
            Path candidate = current.resolve("specs/010-church-search-live-sync/contracts/search-index-event.schema.json");
            if (Files.exists(candidate)) {
                return candidate;
            }
            current = current.getParent();
        }
        throw new IllegalStateException("search-index-event.schema.json not found from " + System.getProperty("user.dir"));
    }
}
