package com.mikkytrionze.churchmanagement.shared.exception;

/**
 * Raised when an authenticated actor tries to assign, change, or remove a deacon/elder
 * role on their own user record. The message names only the attempted operation.
 */
public class SelfRoleChangeNotAllowedException extends RuntimeException {

    public static final String CODE = "SELF_ROLE_CHANGE_FORBIDDEN";

    public SelfRoleChangeNotAllowedException(String operation) {
        super("You cannot change your own role for " + (operation == null || operation.isBlank()
                ? "this operation" : operation));
    }

    public String getCode() {
        return CODE;
    }
}
