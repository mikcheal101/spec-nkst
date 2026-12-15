package com.mikkytrionze.churchmanagement.member.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.mikkytrionze.churchmanagement.shared.exception.BadRequestException;
import java.time.LocalDateTime;
import org.junit.jupiter.api.Test;

/**
 * ASD-STE100 M6 (red-first): queue date bounds must filter by instant, not
 * wall time.
 *
 * <p>An {@code OffsetDateTime} bound carrying a non-UTC offset must be
 * normalised to UTC before it reaches the JPQL {@code effectiveAt}
 * comparison; taking {@code .toLocalDateTime()} drops the offset and shifts
 * the window by hours.
 */
class MemberVerificationQueueBoundTest {

    @Test
    void positiveOffsetBoundNormalisesToUtcInstant() {
        LocalDateTime bound = MemberVerificationRequestCoercion.toQueueBound(
                "2026-05-01T12:00:00+05:00", "from");

        assertThat(bound)
                .as("a +05:00 noon bound is 07:00 UTC by instant, not noon wall time")
                .isEqualTo(LocalDateTime.of(2026, 5, 1, 7, 0, 0));
    }

    @Test
    void negativeOffsetBoundNormalisesToUtcInstant() {
        LocalDateTime bound = MemberVerificationRequestCoercion.toQueueBound(
                "2026-05-01T07:00:00-04:00", "from");

        assertThat(bound)
                .as("a -04:00 07:00 bound is 11:00 UTC by instant")
                .isEqualTo(LocalDateTime.of(2026, 5, 1, 11, 0, 0));
    }

    @Test
    void zuluBoundIsUnchanged() {
        LocalDateTime bound = MemberVerificationRequestCoercion.toQueueBound(
                "2026-05-01T12:00:00Z", "to");

        assertThat(bound)
                .as("contract date format stays identical: UTC input maps to the same wall time")
                .isEqualTo(LocalDateTime.of(2026, 5, 1, 12, 0, 0));
    }

    @Test
    void blankBoundStaysNull() {
        assertThat(MemberVerificationRequestCoercion.toQueueBound(null, "from")).isNull();
        assertThat(MemberVerificationRequestCoercion.toQueueBound("  ", "to")).isNull();
    }

    @Test
    void malformedBoundFailsContract400() {
        assertThatThrownBy(() -> MemberVerificationRequestCoercion.toQueueBound(
                        "not-a-date", "from"))
                .as("contract unchanged: malformed bound is still a 400, never 500")
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("Invalid from filter");
    }
}
