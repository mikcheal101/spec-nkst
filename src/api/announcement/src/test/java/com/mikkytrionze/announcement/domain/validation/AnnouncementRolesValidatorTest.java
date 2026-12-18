package com.mikkytrionze.announcement.domain.validation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * T199 - role targeting rejects missing, null, blank and unknown roles and
 * canonicalizes the accepted ones.
 */
class AnnouncementRolesValidatorTest {

    @Test
    void missingRolesAreRejected() {
        assertThatThrownBy(() -> AnnouncementRolesValidator.validate(null))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> AnnouncementRolesValidator.validate(List.of()))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void nullAndBlankEntriesAreRejected() {
        assertThatThrownBy(() -> AnnouncementRolesValidator.validate(Arrays.asList((String) null)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("null");
        assertThatThrownBy(() -> AnnouncementRolesValidator.validate(List.of("   ")))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("blank");
    }

    @Test
    void unknownRoleIsRejected() {
        assertThatThrownBy(() -> AnnouncementRolesValidator.validate(List.of("NOT_A_ROLE")))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Unknown role");
    }

    @Test
    void knownRolesAreCanonicalized() {
        assertThat(AnnouncementRolesValidator.validate(List.of("role_admin", " DEACON ")))
                .containsExactly("ADMIN", "DEACON");
    }
}
