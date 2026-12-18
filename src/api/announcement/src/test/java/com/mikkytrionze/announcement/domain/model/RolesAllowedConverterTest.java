package com.mikkytrionze.announcement.domain.model;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * T199 - the roles converter round-trips lists, keeps nulls, and falls back to
 * comma parsing for legacy non-JSON text.
 */
class RolesAllowedConverterTest {

    private final Announcement.RolesAllowedConverter converter =
            new Announcement.RolesAllowedConverter();

    @Test
    void nullStaysNullInBothDirections() {
        assertThat(converter.convertToDatabaseColumn(null)).isNull();
        assertThat(converter.convertToEntityAttribute(null)).isNull();
    }

    @Test
    void listRoundTripsThroughJson() {
        String stored = converter.convertToDatabaseColumn(List.of("ROLE_ADMIN", "DEACON"));

        assertThat(stored).isEqualTo("[\"ROLE_ADMIN\",\"DEACON\"]");
        assertThat(converter.convertToEntityAttribute(stored))
                .containsExactly("ROLE_ADMIN", "DEACON");
    }

    @Test
    void blankTextIsAnEmptyList() {
        assertThat(converter.convertToEntityAttribute("   ")).isEmpty();
    }

    @Test
    void legacyCommaTextStillParses() {
        assertThat(converter.convertToEntityAttribute("ADMIN, DEACON ,"))
                .containsExactly("ADMIN", "DEACON");
    }
}
