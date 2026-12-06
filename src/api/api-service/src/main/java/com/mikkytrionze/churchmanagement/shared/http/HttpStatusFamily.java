package com.mikkytrionze.churchmanagement.shared.http;

/**
 * Single definition of the HTTP success-family arithmetic shared by the credential
 * provisioning and identity directory clients (HYG-US3-MAG-007).
 */
public final class HttpStatusFamily {

    private HttpStatusFamily() {}

    public static final int DIVISOR = 100;

    public static final int SUCCESS = 2;
}
