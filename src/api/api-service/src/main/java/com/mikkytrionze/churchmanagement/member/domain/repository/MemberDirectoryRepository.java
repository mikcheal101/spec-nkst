package com.mikkytrionze.churchmanagement.member.domain.repository;

import com.mikkytrionze.churchmanagement.member.domain.model.Member;

import java.util.Collection;
import java.util.Optional;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.NoRepositoryBean;
import org.springframework.data.repository.query.Param;

/** Paged list reads: unscoped super-admin variants plus church-scoped variants. */
@NoRepositoryBean
public interface MemberDirectoryRepository {

    Page<Member> findAllByChurchId(Long churchId, Pageable pageable);

    /** Unscoped baptised list for the super-admin branch only. */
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
            @Param("excludeMemberId") Long excludeMemberId, Pageable pageable);

    @Query("SELECT m FROM Member m WHERE m.church.id IN :churchIds AND m.isBaptised = :baptised")
    Page<Member> findAllByChurchIdInAndIsBaptised(@Param("churchIds") Collection<Long> churchIds,
            @Param("baptised") boolean baptised, Pageable pageable);

    @Query("""
            SELECT m FROM Member m
            WHERE m.church.id IN :churchIds
              AND m.isBaptised = :baptised
              AND (:excludeMemberId IS NULL OR m.id <> :excludeMemberId)
            """)
    Page<Member> findAllByChurchIdInAndIsBaptisedExcluding(@Param("churchIds") Collection<Long> churchIds,
            @Param("baptised") boolean baptised, @Param("excludeMemberId") Long excludeMemberId,
            Pageable pageable);

    @Query("""
            SELECT m FROM Member m
            WHERE m.church.id = :churchId
              AND (:excludeMemberId IS NULL OR m.id <> :excludeMemberId)
            """)
    Page<Member> findAllByChurchIdExcluding(@Param("churchId") Long churchId,
            @Param("excludeMemberId") Long excludeMemberId, Pageable pageable);

    @Query("""
            SELECT m FROM Member m
            WHERE m.church.id = :churchId
              AND m.isBaptised = :baptised
              AND (:excludeMemberId IS NULL OR m.id <> :excludeMemberId)
            """)
    Page<Member> findAllByChurchIdAndIsBaptisedExcluding(@Param("churchId") Long churchId,
            @Param("baptised") boolean baptised, @Param("excludeMemberId") Long excludeMemberId,
            Pageable pageable);

    @Query("SELECT m FROM Member m WHERE m.church.id = :churchId AND m.isBaptised = :baptised")
    Page<Member> findAllByChurchIdAndIsBaptised(@Param("churchId") Long churchId,
            @Param("baptised") boolean baptised, Pageable pageable);

    @Query("SELECT m FROM Member m WHERE m.church.id = :churchId AND m.userType = 'CHURCH_ADMIN'")
    Page<Member> findAllByChurchIdAndUserTypeChurchAdmin(@Param("churchId") Long churchId,
            Pageable pageable);

    Optional<Member> findByChurchIdAndIsAdminTrue(Long churchId);

    long countByChurchIdIn(Collection<Long> churchIds);
}
