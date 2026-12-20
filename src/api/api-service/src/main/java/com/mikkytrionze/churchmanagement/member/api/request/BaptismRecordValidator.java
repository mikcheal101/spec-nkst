package com.mikkytrionze.churchmanagement.member.api.request;

import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;

import java.time.LocalDate;
import java.util.Objects;

public class BaptismRecordValidator implements ConstraintValidator<ValidateBaptismRecord, BaptismRequest> {

    @Override
    public boolean isValid(BaptismRequest baptismRequest, ConstraintValidatorContext constraintValidatorContext) {
        if (Objects.isNull(baptismRequest) || Boolean.FALSE.equals(baptismRequest.getIsBaptised())) {
            return true;
        }
        constraintValidatorContext.disableDefaultConstraintViolation();
        boolean valid = true;
        valid &= validateSerialNumber(baptismRequest, constraintValidatorContext);
        valid &= validateDateOfBaptism(baptismRequest, constraintValidatorContext);
        valid &= requireText(baptismRequest.getWorshipCenter(), "worshipCenter",
                "Worship Center is required!", constraintValidatorContext);
        valid &= requireText(baptismRequest.getBibleVerse(), "bibleVerse",
                "Bible Verse is required!", constraintValidatorContext);
        valid &= requireText(baptismRequest.getBaptisedBy(), "baptizedBy",
                "Baptised By is required!", constraintValidatorContext);
        valid &= requireText(baptismRequest.getAddress(), "address",
                "Address is required!", constraintValidatorContext);
        return valid;
    }

    private boolean validateSerialNumber(BaptismRequest request, ConstraintValidatorContext context) {
        if (request.getSerialNumber() == null) {
            addViolation(context, "serialNumber", "Serial Number is required!");
            return false;
        }
        if (request.getSerialNumber() <= 0) {
            addViolation(context, "serialNumber", "Serial Number cannot be less than 1!");
            return false;
        }
        return true;
    }

    private boolean validateDateOfBaptism(BaptismRequest request, ConstraintValidatorContext context) {
        if (request.getDateOfBaptism() == null) {
            addViolation(context, "dateOfBaptism", "Date of baptism is required!");
            return false;
        }
        if (request.getDateOfBaptism().isAfter(LocalDate.now())) {
            addViolation(context, "dateOfBaptism", "Date of baptism cannot be a date in the future");
            return false;
        }
        return true;
    }

    private boolean requireText(String value, String field, String message, ConstraintValidatorContext context) {
        if (!isBlank(value)) {
            return true;
        }
        addViolation(context, field, message);
        return false;
    }

    private boolean isBlank(String value) {
        return Objects.isNull(value) || value.trim().isEmpty() || value.trim().isBlank();
    }

    private void addViolation(
            ConstraintValidatorContext constraintValidatorContext,
            String fieldName,
            String message) {
        constraintValidatorContext
                .buildConstraintViolationWithTemplate(message)
                .addPropertyNode(fieldName)
                .addConstraintViolation();
    }
}
