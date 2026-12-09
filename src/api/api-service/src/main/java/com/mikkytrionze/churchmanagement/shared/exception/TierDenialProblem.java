package com.mikkytrionze.churchmanagement.shared.exception;

import org.springframework.security.access.AccessDeniedException;

/**
 * Identical tier denial. Every tier guard throws this for a denied existing
 * resource and for a nonexistent protected resource. The handler renders the
 * exact denial body from the guard-errors contract: status 403, error
 * Forbidden, code AUTHZ_FORBIDDEN, message Access denied. No tier, member,
 * or church data ever leaves in the body.
 */
public class TierDenialProblem extends AccessDeniedException {

    public static final String CODE = "AUTHZ_FORBIDDEN";
    public static final String MESSAGE = "Access denied";

    public TierDenialProblem() {
        super(MESSAGE);
    }
}
