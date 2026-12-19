package com.mikkytrionze.announcement.api.request;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDateTime;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;

/**
 * T199 - the lenient expiry deserializer accepts every documented shape and
 * returns null for blank or unparsable input, on both request classes.
 */
class LenientLocalDateTimeTest {

    private final ObjectMapper mapper = new ObjectMapper();

    private LocalDateTime create(String json) {
        return mapper.readValue("{\"expiresAt\":" + json + "}", CreateAnnouncementRequest.class)
                .getExpiresAt();
    }

    private LocalDateTime update(String json) {
        return mapper.readValue("{\"expiresAt\":" + json + "}", UpdateAnnouncementRequest.class)
                .getExpiresAt();
    }

    private void assertEveryShape(java.util.function.Function<String, LocalDateTime> read) {
        assertThat(read.apply("\"2026-12-23T01:31\"")).isEqualTo(LocalDateTime.of(2026, 12, 23, 1, 31));
        assertThat(read.apply("\"2026-12-23T01:31:00+01:00\""))
                .isEqualTo(LocalDateTime.of(2026, 12, 23, 1, 31));
        assertThat(read.apply("\"2026-12-23 01:31:00\""))
                .isEqualTo(LocalDateTime.of(2026, 12, 23, 1, 31));
        assertThat(read.apply("\"1766453460\"")).isEqualTo(LocalDateTime.of(2025, 12, 23, 1, 31));
        assertThat(read.apply("\"1766453460000\"")).isEqualTo(LocalDateTime.of(2025, 12, 23, 1, 31));
        assertThat(read.apply("null")).isNull();
        assertThat(read.apply("\"\"")).isNull();
        assertThat(read.apply("\"   \"")).isNull();
        assertThat(read.apply("\"nope\"")).isNull();
    }

    @Test
    void createRequestAcceptsEveryShape() {
        assertEveryShape(this::create);
    }

    @Test
    void updateRequestAcceptsEveryShape() {
        assertEveryShape(this::update);
    }
}
