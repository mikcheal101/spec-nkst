package com.mikkytrionze.churchmanagement.member.api.request;

import jakarta.validation.Constraint;
import jakarta.validation.Payload;
import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;


@Documented
@Target({ElementType.TYPE})
@Retention(RetentionPolicy.RUNTIME)
@Constraint(validatedBy = BaptismRecordValidator.class)
public @interface ValidateBaptismRecord {
    String message() default "Baptism details are required when a member is marked as baptised.";
    Class<?>[] groups() default {};
    Class<? extends Payload>[] payload() default {};
}
