package com.mikkytrionze.auth.security;

import com.mikkytrionze.auth.common.application.exception.ApiException;
import com.mikkytrionze.auth.common.application.exception.GlobalExceptionHandler;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

/**
 * T136 (FR-121): auth profile 409 exact signals carry
 * {@code details.conflictingField}. Pins the service mapping
 * ({@code PHONE_ALREADY_EXISTS}→phone, {@code EMAIL_ALREADY_EXISTS}→email),
 * the handler safety net ({@code PHONE_CONFLICT}→phone,
 * {@code EMAIL_CONFLICT}→email even when thrown without details), and that
 * {@code MEMBER_*} codes pass through untouched.
 */
class GlobalExceptionHandlerConflictTest {

    @Test
    void phoneAlreadyExists_carriesPhoneField() {
        ApiException ex = new ApiException(HttpStatus.CONFLICT, "PHONE_ALREADY_EXISTS",
                "The phone number is not available", Map.of("conflictingField", "phone"));
        assertEquals("phone", GlobalExceptionHandler.conflictDetails(ex).get("conflictingField"));
    }

    @Test
    void emailAlreadyExists_carriesEmailField() {
        ApiException ex = new ApiException(HttpStatus.CONFLICT, "EMAIL_ALREADY_EXISTS",
                "The email address is not available", Map.of("conflictingField", "email"));
        assertEquals("email", GlobalExceptionHandler.conflictDetails(ex).get("conflictingField"));
    }

    @Test
    void barePhoneConflict_isEnrichedToPhone() {
        ApiException ex = new ApiException(HttpStatus.CONFLICT, "PHONE_CONFLICT",
                "phone already exists");
        assertEquals("phone", GlobalExceptionHandler.conflictDetails(ex).get("conflictingField"));
    }

    @Test
    void bareEmailConflict_isEnrichedToEmail() {
        ApiException ex = new ApiException(HttpStatus.CONFLICT, "EMAIL_CONFLICT",
                "email already exists");
        assertEquals("email", GlobalExceptionHandler.conflictDetails(ex).get("conflictingField"));
    }

    @Test
    void existingConflictingField_isNeverOverwritten() {
        ApiException ex = new ApiException(HttpStatus.CONFLICT, "PHONE_CONFLICT",
                "phone already exists", Map.of("conflictingField", "phone", "other", "kept"));
        Map<String, Object> details = GlobalExceptionHandler.conflictDetails(ex);
        assertEquals("phone", details.get("conflictingField"));
        assertEquals("kept", details.get("other"));
    }

    @Test
    void memberCodes_passThroughUntouched() {
        ApiException phone = new ApiException(HttpStatus.CONFLICT, "MEMBER_PHONE_CONFLICT",
                "member phone conflict");
        assertNull(GlobalExceptionHandler.conflictDetails(phone));
        ApiException email = new ApiException(HttpStatus.CONFLICT, "MEMBER_EMAIL_CONFLICT",
                "member email conflict", Map.of("other", "kept"));
        assertEquals(Map.of("other", "kept"), GlobalExceptionHandler.conflictDetails(email));
    }

    @Test
    void nonConflictCodes_passThroughUntouched() {
        ApiException ex = new ApiException(HttpStatus.UNAUTHORIZED, "INVALID_CREDENTIALS",
                "Invalid credentials");
        assertNull(GlobalExceptionHandler.conflictDetails(ex));
    }
}
