package com.mikkytrionze.auth.common.infrastructure.redis;

/**
 * Single-definition Redis key namespaces for auth flows (HYG-US3-MAG-024).
 * Writers and readers must reference these constants so a namespace rename cannot
 * strand keys. Key shapes (prefix plus identifier) are unchanged.
 */
public final class RedisKeyNamespaces {

    private RedisKeyNamespaces() {
    }

    /** Step-up session keys: {@code stepup:{token}}. */
    public static final String STEP_UP_PREFIX = "stepup:";

    /** Credential-reset rate-limit keys: {@code credential-reset:{actor}:{target}}. */
    public static final String CREDENTIAL_RESET_PREFIX = "credential-reset:";

    /** Token blacklist keys: {@code blacklist:{jti}}. */
    public static final String BLACKLIST_PREFIX = "blacklist:";
}
