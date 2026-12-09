package com.mikkytrionze.churchmanagement.member.domain.repository;

import com.mikkytrionze.churchmanagement.member.domain.model.Member;

import java.util.Collection;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.NoRepositoryBean;
import org.springframework.data.repository.query.Param;

/** Name/contact searches: unscoped super-admin variants plus church-scoped variants. */
@NoRepositoryBean
public interface MemberSearchRepository {

    /** Unscoped search for the super-admin branch only. */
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

    /** Unscoped baptised search, same caller contract as {@link #searchAll}. */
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
            @Param("baptised") boolean baptised, Pageable pageable);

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
            @Param("query") String query, Pageable pageable);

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
            @Param("query") String query, @Param("baptised") boolean baptised, Pageable pageable);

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
            @Param("query") String query, @Param("excludeMemberId") Long excludeMemberId,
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
            @Param("query") String query, @Param("baptised") boolean baptised,
            @Param("excludeMemberId") Long excludeMemberId, Pageable pageable);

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
            @Param("query") String query, @Param("excludeMemberId") Long excludeMemberId,
            Pageable pageable);

    @Query("SELECT m FROM Member m WHERE m.church.id = :churchId AND " +
        "(" +
            "LOWER(m.firstName) LIKE LOWER(CONCAT('%', :query, '%')) OR " +
            "LOWER(m.lastName) LIKE LOWER(CONCAT('%', :query, '%')) OR " +
            "LOWER(m.middleName) LIKE LOWER(CONCAT('%', :query, '%')) OR " +
            "LOWER(m.tel) LIKE LOWER(CONCAT('%', :query, '%'))" +
        ")")
    Page<Member> findByChurchIdAndName(@Param("churchId") Long churchId,
            @Param("query") String query, Pageable pageable);

    @Query("SELECT m FROM Member m WHERE m.church.id = :churchId AND " +
        "(:baptised IS NULL OR m.isBaptised = :baptised) AND " +
        "(" +
            "LOWER(m.firstName) LIKE LOWER(CONCAT('%', :query, '%')) OR " +
            "LOWER(m.lastName) LIKE LOWER(CONCAT('%', :query, '%')) OR " +
            "LOWER(m.middleName) LIKE LOWER(CONCAT('%', :query, '%')) OR " +
            "LOWER(m.tel) LIKE LOWER(CONCAT('%', :query, '%'))" +
        ")")
    Page<Member> findByChurchIdAndNameAndIsBaptised(@Param("churchId") Long churchId,
            @Param("query") String query, @Param("baptised") Boolean baptised, Pageable pageable);
}
