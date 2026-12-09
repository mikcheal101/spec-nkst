package com.mikkytrionze.churchmanagement.member.support;

import com.mikkytrionze.infrastructure.jwt.JwtUtil;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * T012 shared backend fixture harness for member classification tiers.
 *
 * <p>Builds tier principals per tier for tests. Each principal carries the
 * tier claim, the assigned church scope, optimistic-locking version seed 0,
 * and suspension markers only when {@code suspended} is true.
 */
public final class MemberTierFixtures {

    public static final String GUEST = "GUEST";
    public static final String STANDARD_MEMBER = "STANDARD_MEMBER";
    public static final String VERIFIED_COMMUNICANT = "VERIFIED_COMMUNICANT";
    public static final String NONE = "NONE";

    public static final Set<String> ALL_TIERS =
            Set.of(GUEST, STANDARD_MEMBER, VERIFIED_COMMUNICANT);

    public static final long VERSION_SEED = 0L;

    public static final String AUDIENCE_ALL = "ALL";
    public static final String AUDIENCE_TARGETED = "TARGETED";
    public static final String AUDIENCE_COMMUNICANT_ONLY = "COMMUNICANT_ONLY";

    public static final Set<String> ALL_EVENT_TYPES = Set.of(
            "GUEST_CREATED", "TIER_UPGRADED", "TIER_APPROVED", "TIER_SUSPENDED",
            "TIER_DOWNGRADED", "TIER_REVOKED", "TIER_REINSTATED", "ESCALATION_BLOCKED");

    public static final int DENIAL_STATUS = 403;
    public static final String DENIAL_ERROR = "Forbidden";
    public static final String DENIAL_CODE = "AUTHZ_FORBIDDEN";
    public static final String DENIAL_MESSAGE = "Access denied";

    public static final int VERSION_CONFLICT_STATUS = 409;
    public static final String VERSION_CONFLICT_CODE = "TIER_VERSION_CONFLICT";

    private MemberTierFixtures() {
    }

    /**
     * T092 deterministic uid per principal. Each subject maps to its own
     * stable 6-digit uid so no two test principals share {@code uid=1L} and
     * server-side self checks resolve the intended member row.
     */
    public static long uidFor(String subject) {
        int hash = subject == null ? 0 : subject.hashCode();
        long positive = hash & 0x7fffffffL;
        return 100_000L + (positive % 800_000L);
    }

    public static Map<String, Object> baseClaims(Long churchId, List<String> authorities) {
        Map<String, Object> claims = new HashMap<>();
        claims.put("uid", 1L);
        claims.put("churchId", churchId);
        claims.put("perm_epoch", 0L);
        claims.put("must_change_password", false);
        claims.put("onboarding_required", false);
        claims.put("onboarding_missing", List.of());
        claims.put("cred_state", "ACTIVE");
        claims.put("cred_epoch", 0L);
        claims.put("sec_state_v", 1);
        claims.put("authorities", new ArrayList<>(authorities));
        return claims;
    }

    public static Map<String, Object> claimsForTier(String tier, Long churchId) {
        Map<String, Object> claims = baseClaims(
                churchId, List.of("ROLE_USER", "MEMBERS:VIEW"));
        claims.put("tier", tier);
        claims.put("version", VERSION_SEED);
        return claims;
    }

    public static Map<String, Object> guestClaims(Long churchId) {
        return claimsForTier(GUEST, churchId);
    }

    public static Map<String, Object> standardMemberClaims(Long churchId) {
        return claimsForTier(STANDARD_MEMBER, churchId);
    }

    public static Map<String, Object> verifiedCommunicantClaims(Long churchId) {
        return claimsForTier(VERIFIED_COMMUNICANT, churchId);
    }

    public static Map<String, Object> suspendedClaims(String underlyingTier, Long churchId) {
        Map<String, Object> claims = claimsForTier(underlyingTier, churchId);
        claims.put("suspended", true);
        return claims;
    }

    public static Map<String, Object> clerkClaims(Long churchId) {
        Map<String, Object> claims = baseClaims(
                churchId, List.of("ROLE_CLERK", "MEMBERS:CREATE", "MEMBERS:UPDATE"));
        claims.put("tier", VERIFIED_COMMUNICANT);
        claims.put("version", VERSION_SEED);
        return claims;
    }

    public static Map<String, Object> adminClaims(Long churchId) {
        Map<String, Object> claims = baseClaims(
                churchId, List.of("ROLE_SUPER_ADMIN", "ROLE_ADMIN"));
        claims.put("tier", VERIFIED_COMMUNICANT);
        claims.put("version", VERSION_SEED);
        return claims;
    }

    public static String bearer(JwtUtil jwtUtil, String subject, Map<String, Object> claims) {
        // T092: replace the shared uid=1L with the subject's distinct uid so
        // self-approval and stale-token checks resolve the seeded member row.
        claims.put("uid", uidFor(subject));
        return "Bearer " + jwtUtil.generateToken(subject, 3_600_000L, "access", claims);
    }

    public static String correlationId() {
        return UUID.randomUUID().toString();
    }

    public static String guestCreateBody(String tel, String firstName, String lastName, long churchId) {
        return """
                {"tel":"%s","firstName":"%s","lastName":"%s","churchId":%d}
                """.formatted(tel, firstName, lastName, churchId);
    }

    public static String transitionBody(long targetMemberId, long churchId,
            String operation, long expectedVersion, String evidenceJson) {
        return """
                {"targetMemberId":%d,"churchId":%d,"operation":"%s",\
                "expectedVersion":%d,"evidence":%s}
                """.formatted(targetMemberId, churchId, operation, expectedVersion, evidenceJson);
    }

    /**
     * T091 idempotent DB seed so tier ITs reach domain logic. Inserts church
     * rows (1, 2) plus one member row per transition target with the tier,
     * version, suspension, and uid linkage each test expects. Plain SQL
     * inserts are used because {@code memberRepository.save} with preset IDs
     * fails with {@code StaleObjectStateException}. Guarded by existence
     * checks so repeated {@code @BeforeEach} calls stay idempotent.
     */
    public static void seedTierData(JdbcTemplate jdbc) {
        seedChurch(jdbc, 1L, "Tier Chapel One", "1 Tier Way");
        seedChurch(jdbc, 2L, "Tier Chapel Two", "2 Tier Way");
        for (Object[] row : TIER_SEEDS) {
            seedMember(jdbc, (Long) row[0], (String) row[1], (Long) row[2],
                    (Boolean) row[3], (Long) row[4], (String) row[5]);
        }
        // Actor scopes live in the database, never in token claims: the clerk
        // principals that must reach domain logic hold a real scope row for
        // church 1. Cross-church clerk-b is deliberately left unscoped so the
        // cross-church denial keeps proving fail-closed.
        seedScope(jdbc, 91001L, uidFor("clerk-a"), 1L);
        seedScope(jdbc, 91002L, uidFor("clerk-self"), 1L);
    }

    // id, tier, version, suspended, churchId, userSubject (nullable).
    private static final Object[][] TIER_SEEDS = {
            {1001L, GUEST, 0L, false, 1L, null},
            {1002L, GUEST, 0L, false, 1L, null},
            {1003L, GUEST, 0L, false, 1L, null},
            {1004L, GUEST, 0L, false, 1L, null},
            {2001L, STANDARD_MEMBER, 1L, false, 1L, null},
            {2002L, STANDARD_MEMBER, 1L, false, 1L, null},
            {2003L, STANDARD_MEMBER, 1L, false, 1L, null},
            {2004L, STANDARD_MEMBER, 1L, false, 1L, null},
            {3001L, STANDARD_MEMBER, 1L, false, 1L, "clerk-self"},
            // Clerk actor identity: hasChurchScope requires a member row with
            // the principal's uid, so clerk-a holds a real member row plus a
            // real scope row (seeded below) instead of the removed token claim.
            {3501L, STANDARD_MEMBER, 1L, false, 1L, "clerk-a"},
            {3002L, STANDARD_MEMBER, 1L, false, 1L, null},
            {3003L, STANDARD_MEMBER, 1L, false, 1L, null},
            {4001L, VERIFIED_COMMUNICANT, 2L, false, 1L, null},
            {4002L, VERIFIED_COMMUNICANT, 2L, false, 1L, null},
            {4003L, STANDARD_MEMBER, 2L, false, 1L, null},
            {5001L, VERIFIED_COMMUNICANT, 2L, false, 1L, "member-5001"},
            {5002L, VERIFIED_COMMUNICANT, 2L, false, 1L, "member-5002"},
            {5003L, VERIFIED_COMMUNICANT, 2L, false, 1L, "member-5003"},
            {6001L, GUEST, 0L, false, 1L, null},
            {7001L, GUEST, 0L, false, 1L, null},
            {7002L, STANDARD_MEMBER, 1L, false, 1L, null},
            {7003L, VERIFIED_COMMUNICANT, 2L, false, 1L, null},
            {7004L, VERIFIED_COMMUNICANT, 2L, false, 1L, null},
            {7005L, STANDARD_MEMBER, 2L, false, 1L, null},
            {8001L, STANDARD_MEMBER, 1L, false, 1L, null},
            {8002L, STANDARD_MEMBER, 1L, false, 1L, "member-8002"},
            {9001L, VERIFIED_COMMUNICANT, 2L, false, 1L, null},
    };

    private static void seedChurch(JdbcTemplate jdbc, long id, String name, String address) {
        Long count = jdbc.queryForObject(
                "SELECT COUNT(*) FROM churches WHERE id = ?", Long.class, id);
        if (count != null && count > 0) {
            return;
        }
        jdbc.update("INSERT INTO churches (id, name, address, status, church_type, deleted)"
                + " VALUES (?, ?, ?, 'ACTIVE', 'PARENT', FALSE)", id, name, address);
    }

    private static void seedScope(JdbcTemplate jdbc, long id, long userId, long churchId) {
        Long count = jdbc.queryForObject(
                "SELECT COUNT(*) FROM user_church_scopes WHERE user_id = ? AND church_id = ?",
                Long.class, userId, churchId);
        if (count != null && count > 0) {
            return;
        }
        // Explicit id: raw SQL bypasses the identity_seq generator, and the
        // local H2 schema requires a non-null id on insert.
        jdbc.update("INSERT INTO user_church_scopes (id, user_id, church_id)"
                + " VALUES (?, ?, ?)", id, userId, churchId);
    }

    private static void seedMember(JdbcTemplate jdbc, long id, String tier, long version,
            boolean suspended, long churchId, String userSubject) {
        Long count = jdbc.queryForObject(
                "SELECT COUNT(*) FROM members WHERE id = ?", Long.class, id);
        if (count != null && count > 0) {
            return;
        }
        Long userId = userSubject == null ? null : uidFor(userSubject);
        jdbc.update("INSERT INTO members (id, tel, first_name, last_name, gender, church_id,"
                + " tier, tier_version, suspended, revoked, is_baptised, is_admin, user_id, deleted)"
                + " VALUES (?, ?, 'Tier', 'Seed', 'MALE', ?, ?, ?, ?, FALSE, FALSE, FALSE, ?, FALSE)",
                id, "+234700" + id, churchId, tier, version, suspended, userId);
    }
}
