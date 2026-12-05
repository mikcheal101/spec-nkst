package com.mikkytrionze.churchmanagement.deacon.domain.repository;

import com.mikkytrionze.churchmanagement.deacon.domain.model.Deacon;
import com.mikkytrionze.churchmanagement.member.domain.model.Member;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

@Repository
public interface DeaconRepository extends JpaRepository<Deacon, Long> {

    Optional<Deacon> findByIdAndChurchId(Long id, Long churchId);

    @Query("SELECT d.member.id FROM Deacon d WHERE d.member.id IN :memberIds")
    List<Long> findMemberIdsByMemberIdIn(@Param("memberIds") Collection<Long> memberIds);

    // Scope is always the member's current church. The Deacon row keeps a church copy for
    // historical reporting, but that copy can drift after a member move; it must never be the
    // authority for authorization.
    @Query("SELECT d.member FROM Deacon d WHERE d.member.church.id = :id")
    Page<Member> findAllByChurchId(@Param("id") Long id, Pageable pageable);

    @Query("SELECT d.member FROM Deacon d WHERE d.member.church.id IN :churchIds")
    Page<Member> findAllByChurchIdIn(@Param("churchIds") Collection<Long> churchIds, Pageable pageable);

    @Query("SELECT d FROM Deacon d WHERE d.member.id = :memberId")
    Optional<Deacon> findByMemberId(@Param("memberId") Long memberId);

    @Query("SELECT d.member FROM Deacon d WHERE d.member.church.id IN :churchIds AND d.member.id = :memberId")
    Optional<Member> findByChurchIdIn(@Param("churchIds") Collection<Long> churchIds,
                                      @Param("memberId") Long memberId);

    @Query("SELECT d.member FROM Deacon d WHERE d.member.church.id = :churchId AND d.member.id = :id")
    Optional<Member> findByChurchId(@Param("churchId") Long churchId, @Param("id") Long id);

    @Query("SELECT m FROM Member m " +
            "WHERE m.church.id = :churchId " +
            "AND (" +
            "  LOWER(m.firstName) LIKE LOWER(CONCAT('%', :query, '%')) OR " +
            "  LOWER(m.lastName) LIKE LOWER(CONCAT('%', :query, '%')) OR " +
            "  LOWER(m.middleName) LIKE LOWER(CONCAT('%', :query, '%')) OR " +
            "  LOWER(m.tel) LIKE LOWER(CONCAT('%', :query, '%'))" +
            ") " +
            "AND m.id NOT IN (SELECT d.member.id FROM Deacon d)")
    Page<Member> searchEligibleMembers(
            @Param("churchId") Long churchId,
            @Param("query") String query,
            Pageable pageable);

    @Query("SELECT m FROM Member m " +
            "WHERE m.church.id IN :churchIds " +
            "AND (" +
            "  LOWER(m.firstName) LIKE LOWER(CONCAT('%', :query, '%')) OR " +
            "  LOWER(m.lastName) LIKE LOWER(CONCAT('%', :query, '%')) OR " +
            "  LOWER(m.middleName) LIKE LOWER(CONCAT('%', :query, '%')) OR " +
            "  LOWER(m.tel) LIKE LOWER(CONCAT('%', :query, '%'))" +
            ") " +
            "AND m.id NOT IN (SELECT d.member.id FROM Deacon d)")
    Page<Member> searchEligibleMembersInScope(
            @Param("churchIds") Collection<Long> churchIds,
            @Param("query") String query,
            Pageable pageable);

    /**
     * Super-admin variant. The global search must apply the same role exclusion as the scoped
     * variant, otherwise a current deacon is offered as "prospective" and promotion fails.
     */
    @Query("SELECT m FROM Member m " +
            "WHERE m.deleted = false " +
            "AND (" +
            "  LOWER(m.firstName) LIKE LOWER(CONCAT('%', :query, '%')) OR " +
            "  LOWER(m.lastName) LIKE LOWER(CONCAT('%', :query, '%')) OR " +
            "  LOWER(m.middleName) LIKE LOWER(CONCAT('%', :query, '%')) OR " +
            "  LOWER(m.tel) LIKE LOWER(CONCAT('%', :query, '%'))" +
            ") " +
            "AND m.id NOT IN (SELECT d.member.id FROM Deacon d)")
    Page<Member> searchEligibleMembersGlobal(@Param("query") String query, Pageable pageable);
}
