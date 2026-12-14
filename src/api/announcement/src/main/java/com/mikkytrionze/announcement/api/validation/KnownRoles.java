package com.mikkytrionze.announcement.api.validation;

import jakarta.validation.Constraint;
import jakarta.validation.Payload;
import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Rejects unknown announcement role targets at the HTTP layer.
 * Delegates to the T029 closed-set validator so mocked-service
 * tests still yield 400/422 with zero service call and zero audit row.
 */
@Documented
@Constraint(validatedBy = KnownRolesValidator.class)
@Target({ElementType.FIELD, ElementType.PARAMETER})
@Retention(RetentionPolicy.RUNTIME)
public @interface KnownRoles {

    String message() default "Unknown role";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};
}
