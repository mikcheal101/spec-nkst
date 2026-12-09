package com.mikkytrionze.churchmanagement.member.domain.repository;

import com.mikkytrionze.churchmanagement.church.domain.model.Church;
import com.mikkytrionze.churchmanagement.member.domain.model.Member;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.NoRepositoryBean;
import org.springframework.data.repository.query.Param;

import jakarta.persistence.LockModeType;

/** Identity lookups, lock loads, and canonical-contact existence checks. */
@NoRepositoryBean
public interface MemberLookupRepository {

    /** Loads the owning church eagerly for outbox dispatches without an ambient session. */
    @EntityGraph(attributePaths = "church")
    Optional<Member> findWithChurchById(Long id);

    /** Row-locked load for tier transitions; serializes concurrent writers. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT m FROM Member m WHERE m.id = :id")
    Optional<Member> findByIdForUpdate(@Param("id") Long id);

    /** Batch variant used by search result hydration. */
    @EntityGraph(attributePaths = "church")
    List<Member> findAllWithChurchByIdIn(Collection<Long> ids);

    /** Unscoped keyset scan for the search reindex job only; never user-facing. */
    @EntityGraph(attributePaths = "church")
    List<Member> findByIdGreaterThanOrderByIdAsc(Long id, Pageable pageable);

    /** Unscoped self-identity resolution: answers "who am I", never cross-church disclosure. */
    @Query("SELECT m.church.id FROM Member m WHERE m.tel = :identifier OR m.emailAddress = :identifier")
    Optional<Long> findChurchIdByIdentifier(@Param("identifier") String identifier);

    /** Unscoped self-identity resolution for the validated-JWT gRPC church lookup. */
    @Query("SELECT m.church FROM Member m WHERE m.tel = :identifier OR m.emailAddress = :identifier")
    Optional<Church> findChurchByIdentifier(@Param("identifier") String identifier);

    /** Unscoped self-identity resolution for the caller's own row. */
    @Query("SELECT m FROM Member m WHERE m.tel = :identifier OR m.emailAddress = :identifier")
    Optional<Member> findByIdentifier(@Param("identifier") String identifier);

    Optional<Member> findByUserId(Long userId);

    /** Unscoped reconciliation scan for the credential-reconciliation job only. */
    @Query("""
            SELECT m FROM Member m
            WHERE m.deleted = false
              AND m.userId IS NULL
              AND m.createdAt IS NOT NULL
              AND m.createdAt < :cutoff
            ORDER BY m.id ASC
            """)
    List<Member> findUnlinkedCreatedBefore(@Param("cutoff") LocalDateTime cutoff, Pageable pageable);

    /** Unscoped literal-tel lookup; future callers must scope the result first. */
    @Query("SELECT m FROM Member m WHERE m.tel = :tel")
    Optional<Member> findByTel(@Param("tel") String tel);

    /** Literal-tel existence check; backstop for legacy rows with null canonical columns. */
    @Query("SELECT CASE WHEN COUNT(m) > 0 THEN true ELSE false END FROM Member m WHERE m.tel = :tel")
    boolean existsByTel(@Param("tel") String tel);

    /** Canonical-tel check excluding the caller's own row (profile contact pre-check). */
    boolean existsByCanonicalTelAndIdNot(String canonicalTel, Long id);

    /** Canonical-email check excluding the caller's own row (canonical is lower-cased). */
    boolean existsByCanonicalEmailAndIdNot(String canonicalEmail, Long id);

    /** Canonical-email check for the admin-create path; the DB unique arbitrates races. */
    boolean existsByCanonicalEmail(String canonicalEmail);

    /** Canonical-tel check for the admin-create path, mirroring the email leg. */
    boolean existsByCanonicalTel(String canonicalTel);

    @Query("SELECT CASE WHEN COUNT(m) > 0 THEN true ELSE false END FROM Member m WHERE m.tel = :tel AND m.id <> :id")
    boolean existsByTelAndIdNot(@Param("tel") String tel, @Param("id") Long id);

    /** Literal case-insensitive email check excluding the caller's own row. */
    @Query("SELECT CASE WHEN COUNT(m) > 0 THEN true ELSE false END FROM Member m WHERE LOWER(m.emailAddress) = LOWER(:emailAddress) AND m.id <> :id")
    boolean existsByEmailAddressAndIdNot(@Param("emailAddress") String emailAddress, @Param("id") Long id);
}
