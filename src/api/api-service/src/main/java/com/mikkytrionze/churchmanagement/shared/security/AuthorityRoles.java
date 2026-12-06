package com.mikkytrionze.churchmanagement.shared.security;

/**
 * Single definition of the role-authority spellings shared by the permission evaluator
 * and the security utility (HYG-US3-MAG-005). Authority spellings are fixed domain facts;
 * one constant per spelling prevents single-site drift.
 */
public final class AuthorityRoles {

    private AuthorityRoles() {}

    public static final String ROLE_SUPER_ADMIN = "ROLE_SUPER_ADMIN";
    public static final String SUPER_ADMIN = "SUPER_ADMIN";
    public static final String ROLE_CHURCH_ADMIN = "ROLE_CHURCH_ADMIN";
    public static final String CHURCH_ADMIN = "CHURCH_ADMIN";
}
