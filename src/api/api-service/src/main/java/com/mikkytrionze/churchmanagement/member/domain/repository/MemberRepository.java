package com.mikkytrionze.churchmanagement.member.domain.repository;

import com.mikkytrionze.churchmanagement.church.domain.model.Church;
import com.mikkytrionze.churchmanagement.member.domain.model.Member;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

@Repository
public interface MemberRepository extends JpaRepository<Member, Long> {
    Page<Member> findAllByChurchId(Long churchId, Pageable pageable);

    /** Loads the owning church eagerly for outbox dispatches without an ambient session. */
    @EntityGraph(attributePaths = "church")
    Optional<Member> findWithChurchById(Long id);

    /** Batch variant used by search result hydration. */
    @EntityGraph(attributePaths = "church")
    List<Member> findAllWithChurchByIdIn(Collection<Long> ids);

    /**
     * T120 (SC-004): UNSCOPED keyset scan. The only production caller is the search
     * reindex job (sibling-owned), which hydrates documents for every church and relies
     * on query-time church scoping at read time, not on this scan. Must never back a
     * user-facing list.
     */
    @EntityGraph(attributePaths = "church")
    List<Member> findByIdGreaterThanOrderByIdAsc(Long id, Pageable pageable);

    /**
     * T120 (019-member-mobile-onboarding, SC-004): UNSCOPED baptised list. No church
     * predicate is applied here; the only production caller is the super-admin branch of
     * {@code MemberServiceImpl#getAllMembers}, which is unrestricted by definition. Every
     * non-super-admin list path must use one of the {@code ...ChurchId...} variants below.
     */
    @Query("SELECT m FROM Member m WHERE m.isBaptised = :baptised")
    Page<Member> findAllByIsBaptised(@Param("baptised") boolean baptised, Pageable pageable);

    @Query("SELECT m FROM Member m WHERE m.church.id IN :churchIds")
    Page<Member> findAllByChurchIdIn(@Param("churchIds") Collection<Long> churchIds, Pageable pageable);

    @Query("""
            SELECT m FROM Member m
            WHERE m.church.id IN :churchIds
              AND (:excludeMemberId IS NULL OR m.id <> :excludeMemberId)
            """)
    Page<Member> findAllByChurchIdInExcluding(@Param("churchIds") Collection<Long> churchIds,
                                              @Param("excludeMemberId") Long excludeMemberId,
                                              Pageable pageable);

    @Query("SELECT m FROM Member m WHERE m.church.id IN :churchIds AND m.isBaptised = :baptised")
    Page<Member> findAllByChurchIdInAndIsBaptised(@Param("churchIds") Collection<Long> churchIds,
                                                  @Param("baptised") boolean baptised,
                                                  Pageable pageable);

    @Query("""
            SELECT m FROM Member m
            WHERE m.church.id IN :churchIds
              AND m.isBaptised = :baptised
              AND (:excludeMemberId IS NULL OR m.id <> :excludeMemberId)
            """)
    Page<Member> findAllByChurchIdInAndIsBaptisedExcluding(@Param("churchIds") Collection<Long> churchIds,
                                                           @Param("baptised") boolean baptised,
                                                           @Param("excludeMemberId") Long excludeMemberId,
                                                           Pageable pageable);

    @Query("""
            SELECT m FROM Member m
            WHERE m.church.id = :churchId
              AND (:excludeMemberId IS NULL OR m.id <> :excludeMemberId)
            """)
    Page<Member> findAllByChurchIdExcluding(@Param("churchId") Long churchId,
                                            @Param("excludeMemberId") Long excludeMemberId,
                                            Pageable pageable);

    @Query("""
            SELECT m FROM Member m
            WHERE m.church.id = :churchId
              AND m.isBaptised = :baptised
              AND (:excludeMemberId IS NULL OR m.id <> :excludeMemberId)
            """)
    Page<Member> findAllByChurchIdAndIsBaptisedExcluding(@Param("churchId") Long churchId,
                                                         @Param("baptised") boolean baptised,
                                                         @Param("excludeMemberId") Long excludeMemberId,
                                                         Pageable pageable);

    @Query("SELECT m FROM Member m WHERE m.church.id = :churchId AND m.isBaptised = :baptised")
    Page<Member> findAllByChurchIdAndIsBaptised(@Param("churchId") Long churchId,
                                                @Param("baptised") boolean baptised,
                                                Pageable pageable);

    @Query("SELECT m FROM Member m WHERE m.church.id = :churchId AND m.userType = 'CHURCH_ADMIN'")
    Page<Member> findAllByChurchIdAndUserTypeChurchAdmin(@Param("churchId") Long churchId, Pageable pageable);

    Optional<Member> findByChurchIdAndIsAdminTrue(Long churchId);

    /**
     * T120 (SC-004): UNSCOPED self-identity resolution. Resolves the caller from the
     * verified principal identifier (tel or email); this answers "who am I", never a
     * cross-church disclosure. Every data read built on the result still scope-checks
     * the resolved member church before returning rows.
     */
    @Query("SELECT m.church.id FROM Member m WHERE m.tel = :identifier OR m.emailAddress = :identifier")
    Optional<Long> findChurchIdByIdentifier(@Param("identifier") String identifier);

    /**
     * T120 (SC-004): UNSCOPED self-identity resolution, see {@link #findChurchIdByIdentifier}.
     * The only production caller is the gRPC church lookup, which first validates the JWT
     * and resolves the token owner's own church (sibling-owned caller documents its scope).
     */
    @Query("SELECT m.church FROM Member m WHERE m.tel = :identifier OR m.emailAddress = :identifier")
    Optional<Church> findChurchByIdentifier(@Param("identifier") String identifier);

    /**
     * T120 (SC-004): UNSCOPED self-identity resolution, see {@link #findChurchIdByIdentifier}.
     * Callers are {@code SecurityUtils#getCurrentMemberOrNull} and
     * {@code SecurityUtils#getLoggedInUser} (the caller's own row), plus the uid fallback
     * {@link #findByUserId} below.
     */
    @Query("SELECT m FROM Member m WHERE m.tel = :identifier OR m.emailAddress = :identifier")
    Optional<Member> findByIdentifier(@Param("identifier") String identifier);

    Optional<Member> findByUserId(Long userId);

    /**
     * T120 (SC-004): UNSCOPED reconciliation scan. The only production caller is the
     * member credential-reconciliation job (sibling-owned), which processes unlinked
     * rows older than the delivery window across all churches. The job publishes no
     * member data outward; any future user-facing caller must add a church predicate.
     *
     * <p>T147: committed, non-deleted members whose credential link is still missing after the
     * allowed event-delivery window. Bounded by the caller's pageable; never includes linked rows.
     */
    @Query("""
            SELECT m FROM Member m
            WHERE m.deleted = false
              AND m.userId IS NULL
              AND m.createdAt IS NOT NULL
              AND m.createdAt < :cutoff
            ORDER BY m.id ASC
            """)
    List<Member> findUnlinkedCreatedBefore(@Param("cutoff") LocalDateTime cutoff, Pageable pageable);

    /**
     * T120 (SC-004): UNSCOPED name/contact search. The only production callers are the
     * super-admin branch of {@code MemberServiceImpl#searchMembers} and the unrestricted
     * branch of {@code MemberMySqlSearchQuery#search} (reached only with the super-admin
     * scope from {@code SearchPermissionResolver}). Scoped callers must use the
     * {@code searchByChurchId...} variants below.
     */
    @Query("""
            SELECT m FROM Member m
            WHERE m.deleted = false
              AND (LOWER(CONCAT(m.firstName, ' ', COALESCE(m.middleName, ''), ' ', m.lastName)) LIKE LOWER(CONCAT('%', :query, '%'))
                OR LOWER(m.firstName) LIKE LOWER(CONCAT('%', :query, '%'))
                OR LOWER(m.lastName) LIKE LOWER(CONCAT('%', :query, '%'))
                OR LOWER(m.middleName) LIKE LOWER(CONCAT('%', :query, '%'))
                OR LOWER(m.tel) LIKE LOWER(CONCAT('%', :query, '%'))
                OR LOWER(m.emailAddress) LIKE LOWER(CONCAT('%', :query, '%')))
            """)
    Page<Member> searchAll(@Param("query") String query, Pageable pageable);

    /**
     * T120 (SC-004): UNSCOPED baptised search, same caller contract as {@link #searchAll}.
     */
    @Query("""
            SELECT m FROM Member m
            WHERE m.deleted = false
              AND m.isBaptised = :baptised
              AND (LOWER(CONCAT(m.firstName, ' ', COALESCE(m.middleName, ''), ' ', m.lastName)) LIKE LOWER(CONCAT('%', :query, '%'))
                OR LOWER(m.firstName) LIKE LOWER(CONCAT('%', :query, '%'))
                OR LOWER(m.lastName) LIKE LOWER(CONCAT('%', :query, '%'))
                OR LOWER(m.middleName) LIKE LOWER(CONCAT('%', :query, '%'))
                OR LOWER(m.tel) LIKE LOWER(CONCAT('%', :query, '%'))
                OR LOWER(m.emailAddress) LIKE LOWER(CONCAT('%', :query, '%')))
            """)
    Page<Member> searchAllByIsBaptised(@Param("query") String query,
                                       @Param("baptised") boolean baptised,
                                       Pageable pageable);

    @Query("""
            SELECT m FROM Member m
            WHERE m.church.id IN :churchIds
              AND m.deleted = false
              AND (LOWER(CONCAT(m.firstName, ' ', COALESCE(m.middleName, ''), ' ', m.lastName)) LIKE LOWER(CONCAT('%', :query, '%'))
                OR LOWER(m.firstName) LIKE LOWER(CONCAT('%', :query, '%'))
                OR LOWER(m.lastName) LIKE LOWER(CONCAT('%', :query, '%'))
                OR LOWER(m.middleName) LIKE LOWER(CONCAT('%', :query, '%'))
                OR LOWER(m.tel) LIKE LOWER(CONCAT('%', :query, '%'))
                OR LOWER(m.emailAddress) LIKE LOWER(CONCAT('%', :query, '%')))
            """)
    Page<Member> searchByChurchIdIn(@Param("churchIds") Collection<Long> churchIds,
                                    @Param("query") String query,
                                    Pageable pageable);

    @Query("""
            SELECT m FROM Member m
            WHERE m.church.id IN :churchIds
              AND m.deleted = false
              AND m.isBaptised = :baptised
              AND (LOWER(CONCAT(m.firstName, ' ', COALESCE(m.middleName, ''), ' ', m.lastName)) LIKE LOWER(CONCAT('%', :query, '%'))
                OR LOWER(m.firstName) LIKE LOWER(CONCAT('%', :query, '%'))
                OR LOWER(m.lastName) LIKE LOWER(CONCAT('%', :query, '%'))
                OR LOWER(m.middleName) LIKE LOWER(CONCAT('%', :query, '%'))
                OR LOWER(m.tel) LIKE LOWER(CONCAT('%', :query, '%'))
                OR LOWER(m.emailAddress) LIKE LOWER(CONCAT('%', :query, '%')))
            """)
    Page<Member> searchByChurchIdInAndIsBaptised(@Param("churchIds") Collection<Long> churchIds,
                                                 @Param("query") String query,
                                                 @Param("baptised") boolean baptised,
                                                 Pageable pageable);

    @Query("""
            SELECT m FROM Member m
            WHERE m.church.id IN :churchIds
              AND m.deleted = false
              AND (:excludeMemberId IS NULL OR m.id <> :excludeMemberId)
              AND (LOWER(CONCAT(m.firstName, ' ', COALESCE(m.middleName, ''), ' ', m.lastName)) LIKE LOWER(CONCAT('%', :query, '%'))
                OR LOWER(m.firstName) LIKE LOWER(CONCAT('%', :query, '%'))
                OR LOWER(m.lastName) LIKE LOWER(CONCAT('%', :query, '%'))
                OR LOWER(m.middleName) LIKE LOWER(CONCAT('%', :query, '%'))
                OR LOWER(m.tel) LIKE LOWER(CONCAT('%', :query, '%'))
                OR LOWER(m.emailAddress) LIKE LOWER(CONCAT('%', :query, '%')))
            """)
    Page<Member> searchByChurchIdInExcluding(@Param("churchIds") Collection<Long> churchIds,
                                             @Param("query") String query,
                                             @Param("excludeMemberId") Long excludeMemberId,
                                             Pageable pageable);

    @Query("""
            SELECT m FROM Member m
            WHERE m.church.id IN :churchIds
              AND m.deleted = false
              AND m.isBaptised = :baptised
              AND (:excludeMemberId IS NULL OR m.id <> :excludeMemberId)
              AND (LOWER(CONCAT(m.firstName, ' ', COALESCE(m.middleName, ''), ' ', m.lastName)) LIKE LOWER(CONCAT('%', :query, '%'))
                OR LOWER(m.firstName) LIKE LOWER(CONCAT('%', :query, '%'))
                OR LOWER(m.lastName) LIKE LOWER(CONCAT('%', :query, '%'))
                OR LOWER(m.middleName) LIKE LOWER(CONCAT('%', :query, '%'))
                OR LOWER(m.tel) LIKE LOWER(CONCAT('%', :query, '%'))
                OR LOWER(m.emailAddress) LIKE LOWER(CONCAT('%', :query, '%')))
            """)
    Page<Member> searchByChurchIdInAndIsBaptisedExcluding(@Param("churchIds") Collection<Long> churchIds,
                                                          @Param("query") String query,
                                                          @Param("baptised") boolean baptised,
                                                          @Param("excludeMemberId") Long excludeMemberId,
                                                          Pageable pageable);

    @Query("""
            SELECT m FROM Member m
            WHERE m.church.id = :churchId
              AND m.deleted = false
              AND (:excludeMemberId IS NULL OR m.id <> :excludeMemberId)
              AND (LOWER(CONCAT(m.firstName, ' ', COALESCE(m.middleName, ''), ' ', m.lastName)) LIKE LOWER(CONCAT('%', :query, '%'))
                OR LOWER(m.firstName) LIKE LOWER(CONCAT('%', :query, '%'))
                OR LOWER(m.lastName) LIKE LOWER(CONCAT('%', :query, '%'))
                OR LOWER(m.middleName) LIKE LOWER(CONCAT('%', :query, '%'))
                OR LOWER(m.tel) LIKE LOWER(CONCAT('%', :query, '%'))
                OR LOWER(m.emailAddress) LIKE LOWER(CONCAT('%', :query, '%')))
            """)
    Page<Member> searchByChurchIdExcluding(@Param("churchId") Long churchId,
                                           @Param("query") String query,
                                           @Param("excludeMemberId") Long excludeMemberId,
                                           Pageable pageable);

    long countByChurchIdIn(Collection<Long> churchIds);

    /**
     * T120 (SC-004): UNSCOPED literal-tel lookup. No church predicate; has no production
     * caller today. Any future caller must scope the result to the caller's church before
     * returning it, or resolve only the caller's own row like {@link #findByIdentifier}.
     */
    @Query("SELECT m FROM Member m WHERE m.tel = :tel")
    Optional<Member> findByTel(@Param("tel") String tel);

    /**
     * T120 (SC-004): literal-tel existence check used as one leg of the admin-create
     * pre-check. New rows store the canonical digits in {@code tel}, so this agrees with
     * {@link #existsByCanonicalTel}; the canonical column is authoritative for legacy rows.
     */
    @Query("SELECT CASE WHEN COUNT(m) > 0 THEN true ELSE false END FROM Member m WHERE m.tel = :tel")
    boolean existsByTel(@Param("tel") String tel);

    /**
     * T118 (FR-121): canonical-tel existence check excluding the caller's own row. Backs
     * the {@code ProfileServiceImpl} contact pre-check so formatting variants
     * (spaces, dashes, leading plus) cannot bypass the literal {@code tel} comparison.
     */
    boolean existsByCanonicalTelAndIdNot(String canonicalTel, Long id);

    /**
     * T118 (FR-121): canonical-email existence check excluding the caller's own row.
     * Case-insensitive by construction: the canonical column stores trim plus lower-case.
     */
    boolean existsByCanonicalEmailAndIdNot(String canonicalEmail, Long id);

    /**
     * T119 (FR-121): canonical-email existence check for the admin-create path. One email
     * may exist only once globally; the database unique on {@code canonical_email}
     * arbitrates the residual race (mapped to {@code MEMBER_EMAIL_CONFLICT}).
     */
    boolean existsByCanonicalEmail(String canonicalEmail);

    /**
     * T118 (FR-121): canonical-tel existence check for the admin-create path, mirroring
     * {@link #existsByCanonicalEmail} for legacy rows whose literal {@code tel} predates
     * canonical storage.
     */
    boolean existsByCanonicalTel(String canonicalTel);

    @Query("SELECT CASE WHEN COUNT(m) > 0 THEN true ELSE false END FROM Member m WHERE m.tel = :tel AND m.id <> :id")
    boolean existsByTelAndIdNot(@Param("tel") String tel, @Param("id") Long id);

    /**
     * T118 (FR-121): literal case-insensitive email check excluding the caller's own row.
     * Kept for the legacy literal comparison; the canonical
     * {@link #existsByCanonicalEmailAndIdNot} check is authoritative for conflict
     * attribution because it also normalises surrounding whitespace.
     */
    @Query("SELECT CASE WHEN COUNT(m) > 0 THEN true ELSE false END FROM Member m WHERE LOWER(m.emailAddress) = LOWER(:emailAddress) AND m.id <> :id")
    boolean existsByEmailAddressAndIdNot(@Param("emailAddress") String emailAddress, @Param("id") Long id);

    @Query("SELECT m FROM Member m WHERE m.church.id = :churchId AND " +
        "(" +
            "LOWER(m.firstName) LIKE LOWER(CONCAT('%', :query, '%')) OR " +
            "LOWER(m.lastName) LIKE LOWER(CONCAT('%', :query, '%')) OR " +
            "LOWER(m.middleName) LIKE LOWER(CONCAT('%', :query, '%')) OR " +
            "LOWER(m.tel) LIKE LOWER(CONCAT('%', :query, '%'))" +
        ")")
    Page<Member> findByChurchIdAndName(@Param("churchId") Long churchId,
                                       @Param("query") String query,
                                       Pageable pageable);

    @Query("SELECT m FROM Member m WHERE m.church.id = :churchId AND " +
        "(:baptised IS NULL OR m.isBaptised = :baptised) AND " +
        "(" +
            "LOWER(m.firstName) LIKE LOWER(CONCAT('%', :query, '%')) OR " +
            "LOWER(m.lastName) LIKE LOWER(CONCAT('%', :query, '%')) OR " +
            "LOWER(m.middleName) LIKE LOWER(CONCAT('%', :query, '%')) OR " +
            "LOWER(m.tel) LIKE LOWER(CONCAT('%', :query, '%'))" +
        ")")
    Page<Member> findByChurchIdAndNameAndIsBaptised(@Param("churchId") Long churchId,
                                                    @Param("query") String query,
                                                    @Param("baptised") Boolean baptised,
                                                    Pageable pageable);

}
