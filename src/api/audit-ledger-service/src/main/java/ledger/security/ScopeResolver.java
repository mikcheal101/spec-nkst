package ledger.security;

import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Set;

/**
 * Derives the church scope from the verified caller identity.
 *
 * <p>All methods are pure and static. This class keeps no state
 * and caches no authentication data. Every read resolves the
 * scope again from the verified principal.</p>
 *
 * <p>Denial is fail-closed. A missing, ambiguous, or unverified
 * scope throws {@link ScopeDeniedException}. Callers map that
 * exception to HTTP 403 with a fixed error body.</p>
 */
public final class ScopeResolver {

    private ScopeResolver() {
    }

    /**
     * Verified caller identity produced server-side by authentication.
     *
     * @param subject   the authenticated subject identifier, never blank
     * @param churchIds the verified church subtree for scoped reads
     * @param verified  true only when authentication fully verified the caller
     */
    public record VerifiedCaller(String subject, Set<String> churchIds, boolean verified) {

        /**
         * Validates the record shape without deciding access.
         */
        public VerifiedCaller {
            churchIds = churchIds == null ? Set.of() : Set.copyOf(churchIds);
        }
    }

    /**
     * Fail-closed denial for unresolved church scope.
     *
     * <p>The message stays fixed so error replies carry no secrets.</p>
     */
    public static final class ScopeDeniedException extends RuntimeException {

        private static final String FIXED_MESSAGE = "access denied: unresolved church scope";

        /**
         * Creates the denial with the fixed safe message.
         */
        public ScopeDeniedException() {
            super(FIXED_MESSAGE);
        }

        /**
         * Returns the HTTP status code for this denial.
         *
         * @return 403 for every scope denial
         */
        public int statusCode() {
            return 403;
        }
    }

    /**
     * Resolves the single church scope for the verified caller.
     *
     * @param caller the verified caller, never null in valid flows
     * @return the single verified church identifier
     * @throws ScopeDeniedException when scope is missing, ambiguous, or unverified
     */
    public static String resolveChurchScope(VerifiedCaller caller) {
        if (caller == null || !caller.verified()) {
            throw new ScopeDeniedException();
        }
        Set<String> churches = normalizedChurches(caller.churchIds());
        if (churches.size() != 1) {
            throw new ScopeDeniedException();
        }
        return churches.iterator().next();
    }

    /**
     * Resolves the verified church subtree for the verified caller.
     *
     * @param caller the verified caller, never null in valid flows
     * @return the normalized verified church identifiers, never empty
     * @throws ScopeDeniedException when scope is missing, blank, or unverified
     */
    public static Set<String> resolveChurchSubtree(VerifiedCaller caller) {
        if (caller == null || !caller.verified()) {
            throw new ScopeDeniedException();
        }
        Set<String> churches = normalizedChurches(caller.churchIds());
        if (churches.isEmpty()) {
            throw new ScopeDeniedException();
        }
        return churches;
    }

    /**
     * Resolves the caller scope and requires it to match the request.
     *
     * @param caller the verified caller, never null in valid flows
     * @param requestedChurchId the church identifier from the read request
     * @return the matched church identifier
     * @throws ScopeDeniedException when scope is missing, ambiguous, unverified, or mismatched
     */
    public static String requireScopeMatch(VerifiedCaller caller, String requestedChurchId) {
        String scope = resolveChurchScope(caller);
        if (isBlank(requestedChurchId) || !scope.equals(requestedChurchId.trim())) {
            throw new ScopeDeniedException();
        }
        return scope;
    }

    /**
     * Builds an immutable copy of the verified church set without blanks.
     *
     * @param churchIds the raw verified church set, may be null
     * @return the normalized church set, never null
     */
    static Set<String> normalizedChurches(Set<String> churchIds) {
        if (churchIds == null || churchIds.isEmpty()) {
            return Collections.emptySet();
        }
        Set<String> result = new LinkedHashSet<>();
        for (String churchId : churchIds) {
            if (!isBlank(churchId)) {
                result.add(churchId.trim());
            }
        }
        return Collections.unmodifiableSet(result);
    }

    /**
     * Checks for null, empty, or whitespace-only text.
     *
     * @param value the text to check, may be null
     * @return true when the text carries no visible character
     */
    static boolean isBlank(String value) {
        return value == null || value.trim().isEmpty();
    }
}
