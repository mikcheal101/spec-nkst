package com.mikkytrionze.churchmanagement.shared.exception;

/**
 * Raised when an authenticated actor targets their own member/account record with a
 * management mutation. The message is intentionally non-disclosing: it names only the
 * operation, never the record or whether the record exists.
 */
public class SelfTargetNotAllowedException extends RuntimeException {

    public static final String CODE = "SELF_TARGET_FORBIDDEN";

    public SelfTargetNotAllowedException(String operation) {
        super("You cannot perform " + (operation == null || operation.isBlank() ? "this action" : operation)
                + " on your own record");
    }

    public String getCode() {
        return CODE;
    }
}
