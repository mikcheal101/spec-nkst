package com.mikkytrionze.churchmanagement.member.application.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.TimeZone;
import org.junit.jupiter.api.Test;

/**
 * ASD-STE100: effectiveNow must use the UTC clock so stored effective_at
 * values share the same base as the UTC-normalised queue filter bounds,
 * regardless of the server default zone.
 */
class MemberVerificationJsonEffectiveNowZoneTest {

    @Test
    void effectiveNowIsZoneIndependent() {
        TimeZone original = TimeZone.getDefault();
        try {
            TimeZone.setDefault(TimeZone.getTimeZone("Pacific/Kiritimati"));
            LocalDateTime plusFourteen = MemberVerificationJson.effectiveNow();
            assertEquals(0, plusFourteen.getNano(), "truncated to whole seconds");

            TimeZone.setDefault(TimeZone.getTimeZone("America/New_York"));
            LocalDateTime eastern = MemberVerificationJson.effectiveNow();
            assertEquals(0, eastern.getNano(), "truncated to whole seconds");

            Duration drift =
                    Duration.between(plusFourteen.toInstant(ZoneOffset.UTC),
                            eastern.toInstant(ZoneOffset.UTC)).abs();
            assertTrue(drift.getSeconds() < 30,
                    () -> "zone-independent instant expected, drift=" + drift);

            Duration fromUtcNow = Duration.between(
                    eastern.toInstant(ZoneOffset.UTC),
                    OffsetDateTime.now(ZoneOffset.UTC).toInstant()).abs();
            assertTrue(fromUtcNow.getSeconds() < 30,
                    () -> "effectiveNow must track the UTC clock, drift=" + fromUtcNow);
        } finally {
            TimeZone.setDefault(original);
        }
    }
}
