package com.mikkytrionze.announcement.domain.validation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.LocalDateTime;
import java.time.ZoneId;
import org.junit.jupiter.api.Test;

/**
 * T199 - expiry normalization: zoneless stays wall time, zoned converts to the
 * church operating zone, and every unparsable shape fails closed.
 */
class AnnouncementExpiryNormalizerBranchTest {

    @Test
    void nullValuesAndZonesAreRejected() {
        assertThatThrownBy(() -> AnnouncementExpiryNormalizer.normalize((LocalDateTime) null))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("required");
        assertThatThrownBy(() -> AnnouncementExpiryNormalizer.normalize((String) null))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> AnnouncementExpiryNormalizer.normalize("2026-12-23T01:31", null))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("zone");
        assertThatThrownBy(() -> AnnouncementExpiryNormalizer.normalize("   "))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void zonelessValueStaysInTheChurchZone() {
        LocalDateTime value = LocalDateTime.of(2026, 12, 23, 1, 31);

        assertThat(AnnouncementExpiryNormalizer.normalize(value))
                .isEqualTo(value);
        assertThat(AnnouncementExpiryNormalizer.normalize("2026-12-23T01:31"))
                .isEqualTo(value);
        assertThat(AnnouncementExpiryNormalizer.normalize(value, ZoneId.of("UTC")))
                .isEqualTo(value);
    }

    @Test
    void offsetValueKeepsItsInstant() {
        assertThat(AnnouncementExpiryNormalizer.normalize("2026-12-23T01:31:00+01:00"))
                .isEqualTo(LocalDateTime.of(2026, 12, 23, 1, 31));
    }

    @Test
    void zonedValueIsConvertedToTheChurchZone() {
        assertThat(AnnouncementExpiryNormalizer.normalize("2026-12-23T01:31:00+01:00[Europe/Paris]"))
                .isEqualTo(LocalDateTime.of(2026, 12, 23, 1, 31));
    }

    @Test
    void unparsableValueFailsClosed() {
        assertThatThrownBy(() -> AnnouncementExpiryNormalizer.normalize("not-a-date"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("not parsable");
    }
}
