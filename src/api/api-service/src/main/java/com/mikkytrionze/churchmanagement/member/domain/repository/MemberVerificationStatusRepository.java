package com.mikkytrionze.churchmanagement.member.domain.repository;

import com.mikkytrionze.churchmanagement.member.domain.model.MemberVerificationStatus;
import java.time.LocalDateTime;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

/**
 * Church-scoped verification queue reads.
 *
 * <p>Scope ({@code m.church.id = :churchId}) stays in the JPQL WHERE clause so
 * the database pages the already-scoped set; page contents and totals never
 * include other churches. Scope joins via {@code Member} because this table
 * holds no {@code church_id} column.
 */
@Repository
public interface MemberVerificationStatusRepository
        extends JpaRepository<MemberVerificationStatus, Long> {

    @Query("""
            SELECT s FROM MemberVerificationStatus s JOIN Member m ON m.id = s.memberId
            WHERE m.church.id = :churchId
            """)
    Page<MemberVerificationStatus> findQueueByChurchId(
            @Param("churchId") Long churchId, Pageable pageable);

    @Query("""
            SELECT s FROM MemberVerificationStatus s JOIN Member m ON m.id = s.memberId
            WHERE m.church.id = :churchId
              AND (:state IS NULL OR s.status = :state)
              AND (:from IS NULL OR s.effectiveAt >= :from)
              AND (:to IS NULL OR s.effectiveAt <= :to)
            """)
    Page<MemberVerificationStatus> findQueueByChurchIdAndFilters(
            @Param("churchId") Long churchId,
            @Param("state") String state,
            @Param("from") LocalDateTime from,
            @Param("to") LocalDateTime to,
            Pageable pageable);
}
