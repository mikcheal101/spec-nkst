package com.mikkytrionze.churchmanagement.shared.exception;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

/**
 * Covers the tier validation failure shape: 400 code with the detail message.
 */
class TierValidationExceptionBranchTest {

    @Test
    void carriesCodeAndMessage() {
        TierValidationException failure = new TierValidationException("A reason is required");

        assertThat(failure.getMessage()).isEqualTo("A reason is required");
        assertThat(TierValidationException.CODE).isEqualTo("VALIDATION_ERROR");
    }
}
