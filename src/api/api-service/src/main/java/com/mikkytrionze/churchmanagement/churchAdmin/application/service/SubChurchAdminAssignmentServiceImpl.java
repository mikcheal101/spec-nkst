package com.mikkytrionze.churchmanagement.churchAdmin.application.service;

import com.mikkytrionze.churchmanagement.church.domain.model.Church;
import com.mikkytrionze.churchmanagement.church.domain.repository.ChurchRepository;
import com.mikkytrionze.churchmanagement.churchAdmin.api.request.SubChurchAdminAssignmentRequest;
import com.mikkytrionze.churchmanagement.churchAdmin.api.response.SubChurchAdminAssignmentResponse;
import com.mikkytrionze.churchmanagement.churchAdmin.domain.model.SubChurchAdminAssignment;
import com.mikkytrionze.churchmanagement.churchAdmin.domain.repository.SubChurchAdminAssignmentRepository;
import com.mikkytrionze.churchmanagement.churchAdmin.domain.service.SubChurchAdminAssignmentService;
import com.mikkytrionze.churchmanagement.member.domain.model.Member;
import com.mikkytrionze.churchmanagement.member.domain.repository.MemberRepository;
import com.mikkytrionze.churchmanagement.shared.exception.ConflictException;
import com.mikkytrionze.churchmanagement.shared.exception.ResourceNotFoundException;
import com.mikkytrionze.churchmanagement.shared.security.SecurityUtils;
import jakarta.transaction.Transactional;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.slf4j.MDC;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
@Transactional
public class SubChurchAdminAssignmentServiceImpl implements SubChurchAdminAssignmentService {

    private final SubChurchAdminAssignmentRepository assignmentRepository;
    private final ChurchRepository churchRepository;
    private final MemberRepository memberRepository;
    private final SecurityUtils securityUtils;
    private final SubChurchAdminAssignmentAuditService assignmentAuditService;
    private final ChurchAdminEventOutbox churchAdminEventOutbox;

    @Override
    public List<SubChurchAdminAssignmentResponse> list(Long churchId) {
        Church church = getManagedSubChurchTarget(churchId, "LIST");
        assertManageTarget(church, "LIST", null, null);
        return assignmentRepository.findByChurchIdOrderByCreatedAtDesc(churchId).stream().map(this::toResponse).toList();
    }

    @Override
    public SubChurchAdminAssignmentResponse assign(Long churchId, SubChurchAdminAssignmentRequest request) {
        validateRequest(churchId, request, "ASSIGN");
        Church church = getManagedSubChurchTarget(churchId, "ASSIGN");
        assertManageTarget(church, "ASSIGN", null, null);
        Member assignee = resolveAssignee(churchId, request.getAssigneeUserId(), "ASSIGN");
        ensureEligibleAssignee(churchId, assignee, null, "ASSIGN");
        assertAssigneeInCallerScope(churchId, assignee, null, "ASSIGN");
        if (assignmentRepository.existsByChurchIdAndAssigneeUserIdAndStatus(churchId, assignee.getUserId(), SubChurchAdminAssignment.Status.ACTIVE)) {
            audit(churchId, assignee.getUserId(), null, "ASSIGN", "FAILURE", "ASSIGNMENT_DUPLICATE", request.getReason());
            throw new ConflictException("ASSIGNMENT_DUPLICATE", "Administrator assignment already exists for this user and church scope.");
        }
        Long actorUserId = securityUtils.getCurrentUserIdOrNull();
        SubChurchAdminAssignment assignment = SubChurchAdminAssignment.builder()
                .church(church)
                .assigneeUserId(assignee.getUserId())
                .assigneeMemberId(assignee.getId())
                .assignedByUserId(actorUserId)
                .status(SubChurchAdminAssignment.Status.ACTIVE)
                .scopeType("SUB_CHURCH_HIERARCHY")
                .actionType(SubChurchAdminAssignment.ActionType.ASSIGN)
                .reason(request.getReason())
                .correlationId(currentCorrelationId())
                .build();
        try {
            SubChurchAdminAssignment saved = assignmentRepository.saveAndFlush(assignment);
            publishRoleEvent(true, churchId, assignee.getUserId());
            audit(churchId, assignee.getUserId(), saved.getId(), "ASSIGN", "SUCCESS", null, request.getReason());
            return toResponse(saved);
        } catch (DataIntegrityViolationException ex) {
            audit(churchId, assignee.getUserId(), null, "ASSIGN", "FAILURE", "ASSIGNMENT_DUPLICATE", request.getReason());
            throw new ConflictException("ASSIGNMENT_DUPLICATE", "Administrator assignment already exists for this user and church scope.");
        }
    }

    @Override
    public SubChurchAdminAssignmentResponse change(Long churchId, Long assignmentId, SubChurchAdminAssignmentRequest request) {
        validateRequest(churchId, request, "REASSIGN");
        Church church = getManagedSubChurchTarget(churchId, "REASSIGN");
        assertManageTarget(church, "REASSIGN", null, assignmentId);
        SubChurchAdminAssignment existing = assignmentRepository.findByIdAndChurchId(assignmentId, churchId)
                .orElseThrow(() -> failure(churchId, null, assignmentId, "REASSIGN", "ASSIGNMENT_NOT_FOUND",
                        new ResourceNotFoundException("Assignment not found: " + assignmentId)));
        if (existing.getStatus() != SubChurchAdminAssignment.Status.ACTIVE) {
            throw failure(churchId, existing.getAssigneeUserId(), assignmentId, "REASSIGN", "ASSIGNMENT_NOT_ACTIVE",
                    new ConflictException("ASSIGNMENT_NOT_ACTIVE", "Only active assignments can be changed."));
        }
        Member newAssignee = resolveAssignee(churchId, request.getAssigneeUserId(), "REASSIGN");
        ensureEligibleAssignee(churchId, newAssignee, assignmentId, "REASSIGN");
        assertAssigneeInCallerScope(churchId, newAssignee, assignmentId, "REASSIGN");
        if (newAssignee.getUserId().equals(existing.getAssigneeUserId())) {
            audit(churchId, newAssignee.getUserId(), existing.getId(), "REASSIGN", "FAILURE", "ASSIGNMENT_DUPLICATE", request.getReason());
            throw new ConflictException("ASSIGNMENT_DUPLICATE", "Administrator assignment already exists for this user and church scope.");
        }
        if (assignmentRepository.existsByChurchIdAndAssigneeUserIdAndStatus(churchId, newAssignee.getUserId(), SubChurchAdminAssignment.Status.ACTIVE)) {
            audit(churchId, newAssignee.getUserId(), existing.getId(), "REASSIGN", "FAILURE", "ASSIGNMENT_DUPLICATE", request.getReason());
            throw new ConflictException("ASSIGNMENT_DUPLICATE", "Administrator assignment already exists for this user and church scope.");
        }
        try {
            existing.setStatus(SubChurchAdminAssignment.Status.SUPERSEDED);
            existing.setActionType(SubChurchAdminAssignment.ActionType.REASSIGN);
            existing.setRemovedAt(Instant.now());
            assignmentRepository.saveAndFlush(existing);
            publishRoleEvent(false, churchId, existing.getAssigneeUserId());

            SubChurchAdminAssignment replacement = SubChurchAdminAssignment.builder()
                    .church(church)
                    .assigneeUserId(newAssignee.getUserId())
                    .assigneeMemberId(newAssignee.getId())
                    .assignedByUserId(securityUtils.getCurrentUserIdOrNull())
                    .status(SubChurchAdminAssignment.Status.ACTIVE)
                    .scopeType("SUB_CHURCH_HIERARCHY")
                    .actionType(SubChurchAdminAssignment.ActionType.REASSIGN)
                    .reason(request.getReason())
                    .correlationId(currentCorrelationId())
                    .build();
            SubChurchAdminAssignment saved = assignmentRepository.saveAndFlush(replacement);
            publishRoleEvent(true, churchId, newAssignee.getUserId());
            audit(churchId, newAssignee.getUserId(), saved.getId(), "REASSIGN", "SUCCESS", null, request.getReason());
            return toResponse(saved);
        } catch (DataIntegrityViolationException ex) {
            audit(churchId, newAssignee.getUserId(), existing.getId(), "REASSIGN", "FAILURE", "ASSIGNMENT_DUPLICATE", request.getReason());
            throw new ConflictException("ASSIGNMENT_DUPLICATE", "Administrator assignment already exists for this user and church scope.");
        }
    }

    @Override
    public void remove(Long churchId, Long assignmentId) {
        Church church = getManagedSubChurchTarget(churchId, "REMOVE");
        assertManageTarget(church, "REMOVE", null, assignmentId);
        SubChurchAdminAssignment existing = assignmentRepository.findByIdAndChurchId(assignmentId, churchId)
                .orElseThrow(() -> failure(churchId, null, assignmentId, "REMOVE", "ASSIGNMENT_NOT_FOUND",
                        new ResourceNotFoundException("Assignment not found: " + assignmentId)));
        if (existing.getStatus() != SubChurchAdminAssignment.Status.ACTIVE) {
            throw failure(churchId, existing.getAssigneeUserId(), assignmentId, "REMOVE", "ASSIGNMENT_NOT_ACTIVE",
                    new ConflictException("ASSIGNMENT_NOT_ACTIVE", "Only active assignments can be removed."));
        }
        existing.setStatus(SubChurchAdminAssignment.Status.REMOVED);
        existing.setActionType(SubChurchAdminAssignment.ActionType.REMOVE);
        existing.setRemovedAt(Instant.now());
        assignmentRepository.save(existing);
        publishRoleEvent(false, churchId, existing.getAssigneeUserId());
        audit(churchId, existing.getAssigneeUserId(), existing.getId(), "REMOVE", "SUCCESS", null, existing.getReason());
    }

    private Church getManagedSubChurchTarget(Long churchId, String action) {
        Church church = churchRepository.findById(churchId)
                .orElseThrow(() -> failure(churchId, null, null, action, "TARGET_NOT_FOUND",
                        new ResourceNotFoundException("Church not found with id: " + churchId)));
        if (church.getParentChurch() == null) {
            throw failure(churchId, null, null, action, "AUTHZ_FORBIDDEN",
                    new AccessDeniedException("Managed parent church cannot be assigned through this feature"));
        }
        if (church.getStatus() != null && !"ACTIVE".equalsIgnoreCase(church.getStatus())) {
            throw failure(churchId, null, null, action, "TARGET_INACTIVE",
                    new IllegalArgumentException("Target church must be active"));
        }
        return church;
    }

    private void assertManageTarget(Church church, String action, Long assigneeUserId, Long assignmentId) {
        try {
            securityUtils.assertCanManageSubChurchTarget(church.getId());
        } catch (AccessDeniedException ex) {
            throw failure(church.getId(), assigneeUserId, assignmentId, action, "AUTHZ_FORBIDDEN", ex);
        }
    }

    private Member resolveAssignee(Long churchId, Long assigneeUserId, String action) {
        if (assigneeUserId == null) {
            throw failure(churchId, null, null, action, "VALIDATION_FAILED",
                    new IllegalArgumentException("assigneeUserId is required"));
        }
        return memberRepository.findByUserId(assigneeUserId)
                .orElseThrow(() -> failure(churchId, assigneeUserId, null, action, "ASSIGNEE_NOT_FOUND",
                        new ResourceNotFoundException("Eligible assignee not found for userId: " + assigneeUserId)));
    }

    private void ensureEligibleAssignee(Long churchId, Member assignee, Long assignmentId, String action) {
        if (assignee == null || assignee.getUserId() == null) {
            throw failure(churchId, assignee == null ? null : assignee.getUserId(), assignmentId, action,
                    "ASSIGNEE_INELIGIBLE",
                    new IllegalArgumentException("Assignee must be an existing eligible user/member with a linked userId"));
        }
        if (assignee.isDeleted()) {
            throw failure(churchId, assignee.getUserId(), assignmentId, action, "ASSIGNEE_INELIGIBLE",
                    new IllegalArgumentException("Assignee is not eligible for assignment"));
        }
        Church target = churchRepository.findById(churchId).orElse(null);
        if (!isWithinTargetSubtree(assignee.getChurch(), target)) {
            throw failure(churchId, assignee.getUserId(), assignmentId, action, "AUTHZ_FORBIDDEN",
                    new AccessDeniedException("Assignee is outside the target church scope"));
        }
    }

    // Self-assignment is denied: no policy permits it. Caller scope is
    // re-checked for the assignee church. Runs before any write.
    private void assertAssigneeInCallerScope(Long churchId, Member assignee,
            Long assignmentId, String action) {
        Long actorUserId = securityUtils.getCurrentUserIdOrNull();
        if (actorUserId != null && actorUserId.equals(assignee.getUserId())) {
            throw failure(churchId, assignee.getUserId(), assignmentId, action,
                    "AUTHZ_FORBIDDEN",
                    new AccessDeniedException("Self-assignment is not allowed"));
        }
        Long assigneeChurchId =
                assignee.getChurch() == null ? null : assignee.getChurch().getId();
        if (!securityUtils.hasChurchScope(assigneeChurchId, true)) {
            throw failure(churchId, assignee.getUserId(), assignmentId, action,
                    "AUTHZ_FORBIDDEN",
                    new AccessDeniedException("Assignee is outside the caller scope"));
        }
    }

    private boolean isWithinTargetSubtree(Church memberChurch, Church target) {
        if (memberChurch == null || memberChurch.getId() == null || target == null || target.getId() == null) {
            return false;
        }
        Long currentId = memberChurch.getId();
        Set<Long> seen = new HashSet<>();
        while (currentId != null && seen.add(currentId)) {
            if (currentId.equals(target.getId())) {
                return true;
            }
            Church current = currentId.equals(target.getId())
                    ? target
                    : churchRepository.findById(currentId).orElse(null);
            if (current == null || current.getParentChurch() == null) {
                return false;
            }
            currentId = current.getParentChurch().getId();
        }
        return false;
    }

    private void validateRequest(Long churchId, SubChurchAdminAssignmentRequest request, String action) {
        if (request == null || request.getAssigneeUserId() == null) {
            throw failure(churchId, null, null, action, "VALIDATION_FAILED",
                    new IllegalArgumentException("assigneeUserId is required"));
        }
    }

    /**
     * Records a denied/invalid attempt in its own transaction (audit service uses REQUIRES_NEW)
     * and rethrows the original failure. Callers that already emitted an audit (duplicates)
     * do not use this helper, so each failed attempt produces exactly one audit row.
     */
    private <E extends RuntimeException> E failure(Long churchId, Long assigneeUserId, Long assignmentId,
                                                   String action, String reasonCode, E ex) {
        try {
            audit(churchId, assigneeUserId, assignmentId, action, "FAILURE", reasonCode, ex.getMessage());
        } catch (RuntimeException auditFailure) {
            log.warn("Failed recording assignment failure audit ({}): {}", reasonCode, auditFailure.getMessage());
        }
        return ex;
    }

    private void publishRoleEvent(boolean activate, Long churchId, Long assigneeUserId) {
        if (assigneeUserId == null) return;
        // Enqueue participates in the caller's transaction: failure fails the mutation.
        Long outboxId = churchAdminEventOutbox.enqueueChurchAdminUpdated(activate, churchId, assigneeUserId);
        if (outboxId == null) {
            throw new IllegalStateException("Role event outbox did not return an id");
        }
        // Kafka dispatch must never precede commit. A failed after-commit dispatch leaves
        // the row PENDING and the scheduled outbox dispatcher retries it.
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    churchAdminEventOutbox.dispatch(outboxId);
                }
            });
        } else {
            churchAdminEventOutbox.dispatch(outboxId);
        }
    }

    private void audit(Long churchId, Long assigneeUserId, Long assignmentId, String action, String outcome, String reasonCode, String reason) {
        SubChurchAdminAssignmentAuditService.AssignmentAudit audit =
                new SubChurchAdminAssignmentAuditService.AssignmentAudit(
                        churchId, assigneeUserId, assignmentId, action, outcome, reasonCode, reason,
                        securityUtils.getCurrentUserIdOrNull(), currentCorrelationId());
        if ("SUCCESS".equals(outcome)) {
            assignmentAuditService.recordSuccess(audit);
        } else {
            assignmentAuditService.recordFailure(audit);
        }
    }

    private String currentCorrelationId() {
        String correlationId = MDC.get("correlationId");
        return correlationId == null || correlationId.isBlank() ? UUID.randomUUID().toString() : correlationId;
    }

    private SubChurchAdminAssignmentResponse toResponse(SubChurchAdminAssignment assignment) {
        return SubChurchAdminAssignmentResponse.builder()
                .assignmentId(assignment.getId())
                .churchId(assignment.getChurch().getId())
                .assigneeUserId(assignment.getAssigneeUserId())
                .assigneeMemberId(assignment.getAssigneeMemberId())
                .status(assignment.getStatus().name())
                .scopeType(assignment.getScopeType())
                .scopeIncludesDescendants(true)
                .assignedBy(assignment.getAssignedByUserId())
                .createdAt(assignment.getCreatedAt() == null ? null : assignment.getCreatedAt().atZone(java.time.ZoneId.systemDefault()).toInstant())
                .updatedAt(assignment.getUpdatedAt() == null ? null : assignment.getUpdatedAt().atZone(java.time.ZoneId.systemDefault()).toInstant())
                .removedAt(assignment.getRemovedAt())
                .build();
    }
}
