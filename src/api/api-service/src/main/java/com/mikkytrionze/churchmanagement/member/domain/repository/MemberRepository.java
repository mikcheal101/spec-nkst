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

    /** Keyset-paginated projection used by the reindex job; church is fetched for documents. */
    @EntityGraph(attributePaths = "church")
    List<Member> findByIdGreaterThanOrderByIdAsc(Long id, Pageable pageable);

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

    @Query("SELECT m.church.id FROM Member m WHERE m.tel = :identifier OR m.emailAddress = :identifier")
    Optional<Long> findChurchIdByIdentifier(@Param("identifier") String identifier);

    @Query("SELECT m.church FROM Member m WHERE m.tel = :identifier OR m.emailAddress = :identifier")
    Optional<Church> findChurchByIdentifier(@Param("identifier") String identifier);

    @Query("SELECT m FROM Member m WHERE m.tel = :identifier OR m.emailAddress = :identifier")
    Optional<Member> findByIdentifier(@Param("identifier") String identifier);

    Optional<Member> findByUserId(Long userId);

    /**
     * T147: committed, non-deleted members whose credential link is still missing after the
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

    @Query("SELECT m FROM Member m WHERE m.tel = :tel")
    Optional<Member> findByTel(@Param("tel") String tel);

    @Query("SELECT CASE WHEN COUNT(m) > 0 THEN true ELSE false END FROM Member m WHERE m.tel = :tel")
    boolean existsByTel(@Param("tel") String tel);

    @Query("SELECT CASE WHEN COUNT(m) > 0 THEN true ELSE false END FROM Member m WHERE m.tel = :tel AND m.id <> :id")
    boolean existsByTelAndIdNot(@Param("tel") String tel, @Param("id") Long id);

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
