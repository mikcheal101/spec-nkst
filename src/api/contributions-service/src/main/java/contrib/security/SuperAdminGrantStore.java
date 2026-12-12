package contrib.security;

import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Stores, checks, and revokes super-admin grants (FR-004).
 *
 * <p>Storage is in-memory via a concurrent set. To switch to JPA, implement
 * {@link GrantRepository} with a Spring Data grant-record repository, inject it
 * here, and delegate each method to it; the public contract stays unchanged.</p>
 *
 * <p>Granting requires independent authority: the issuer must already hold a
 * grant and must differ from the subject. Self-grant and self-elevation are
 * rejected. Revocation removes the grant immediately and is idempotent.</p>
 */
@Component
public class SuperAdminGrantStore {

    /**
     * Repository injection point for the JPA switch.
     *
     * <p>A JPA-backed implementation persists one grant record per subject and
     * replaces the in-memory set without changing callers.</p>
     */
    public interface GrantRepository {

        /** Persists a grant for the normalized subject. */
        void saveGrant(String subject);

        /** Removes the grant for the normalized subject when present. */
        void deleteGrant(String subject);

        /** Checks whether a grant exists for the normalized subject. */
        boolean grantExists(String subject);
    }

    private final Set<String> grants = ConcurrentHashMap.newKeySet();

    /**
     * Creates the store, seeding bootstrap grants from configuration.
     *
     * @param seedAdmins bootstrap subjects, may be null or blank
     */
    public SuperAdminGrantStore(
            @Value("#{'${contrib.super-admin.seed:}'.split(',')}") Set<String> seedAdmins) {
        if (seedAdmins == null) {
            return;
        }
        for (String seed : seedAdmins) {
            if (!isBlank(seed)) {
                grants.add(seed.trim());
            }
        }
    }

    /**
     * Fail-closed denial for unauthorized grant operations.
     *
     * <p>The message stays fixed so replies carry no secrets.</p>
     */
    public static final class GrantDeniedException extends RuntimeException {

        private static final String FIXED_MESSAGE = "access denied: super-admin grant required";

        /** Creates the denial with the fixed safe message. */
        public GrantDeniedException() {
            super(FIXED_MESSAGE);
        }

        /**
         * Returns the HTTP status code for this denial.
         *
         * @return 403 for every grant denial
         */
        public int statusCode() {
            return 403;
        }
    }

    /**
     * Stores a super-admin grant for the subject.
     *
     * @param subject the subject receiving the grant, never blank
     * @param issuer the already-authorized issuer, never blank and never the subject
     * @throws GrantDeniedException on blank input, self-grant, or unauthorized issuer
     */
    public void grant(String subject, String issuer) {
        if (isBlank(subject) || isBlank(issuer)) {
            throw new GrantDeniedException();
        }
        String normalizedSubject = subject.trim();
        String normalizedIssuer = issuer.trim();
        if (normalizedSubject.equals(normalizedIssuer)) {
            throw new GrantDeniedException();
        }
        if (!grants.contains(normalizedIssuer)) {
            throw new GrantDeniedException();
        }
        grants.add(normalizedSubject);
    }

    /**
     * Checks whether the subject holds a super-admin grant.
     *
     * @param subject the subject to check, may be null
     * @return true only when a grant is stored for the subject
     */
    public boolean isSuperAdmin(String subject) {
        if (isBlank(subject)) {
            return false;
        }
        return grants.contains(subject.trim());
    }

    /**
     * Removes the super-admin grant immediately.
     *
     * <p>Idempotent: revoking an absent or blank subject is a no-op.</p>
     *
     * @param subject the subject to revoke, may be null
     */
    public void revoke(String subject) {
        if (isBlank(subject)) {
            return;
        }
        grants.remove(subject.trim());
    }

    /**
     * Checks for null, empty, or whitespace-only text.
     *
     * @param value the text to check, may be null
     * @return true when the text carries no visible character
     */
    private static boolean isBlank(String value) {
        return value == null || value.trim().isEmpty();
    }
}
