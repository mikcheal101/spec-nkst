package com.mikkytrionze.churchmanagement.churchAdmin.domain.repository;

import com.mikkytrionze.churchmanagement.churchAdmin.domain.model.SubChurchAdminAssignmentAudit;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface SubChurchAdminAssignmentAuditRepository extends JpaRepository<SubChurchAdminAssignmentAudit, Long> {
    Page<SubChurchAdminAssignmentAudit> findByChurchIdOrderByCreatedAtDesc(Long churchId, Pageable pageable);
}
