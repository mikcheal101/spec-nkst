package com.mikkytrionze.churchmanagement.churchAdmin.domain.repository;

import com.mikkytrionze.churchmanagement.churchAdmin.domain.model.SubChurchAdminAssignment;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface SubChurchAdminAssignmentRepository extends JpaRepository<SubChurchAdminAssignment, Long> {
    List<SubChurchAdminAssignment> findByChurchIdOrderByCreatedAtDesc(Long churchId);
    Optional<SubChurchAdminAssignment> findByIdAndChurchId(Long id, Long churchId);
    Optional<SubChurchAdminAssignment> findByChurchIdAndAssigneeUserIdAndStatus(Long churchId, Long assigneeUserId, SubChurchAdminAssignment.Status status);
    boolean existsByChurchIdAndAssigneeUserIdAndStatus(Long churchId, Long assigneeUserId, SubChurchAdminAssignment.Status status);
    List<SubChurchAdminAssignment> findByAssigneeUserIdAndStatus(Long assigneeUserId, SubChurchAdminAssignment.Status status);
}
