package com.mikkytrionze.announcement.api.validation;

import com.mikkytrionze.announcement.domain.validation.AnnouncementRolesValidator;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import java.util.List;

/**
 * HTTP-layer delegate for the T029 closed-set role validator.
 * Null/empty inputs pass through so {@code @NotEmpty} owns them.
 */
public class KnownRolesValidator implements ConstraintValidator<KnownRoles, List<String>> {

    @Override
    public boolean isValid(List<String> value, ConstraintValidatorContext context) {
        if (value == null || value.isEmpty()) {
            return true;
        }
        try {
            AnnouncementRolesValidator.validate(value);
            return true;
        } catch (IllegalArgumentException ex) {
            context.disableDefaultConstraintViolation();
            String message = ex.getMessage() == null ? "Unknown role" : ex.getMessage();
            context.buildConstraintViolationWithTemplate(message).addConstraintViolation();
            return false;
        }
    }
}
