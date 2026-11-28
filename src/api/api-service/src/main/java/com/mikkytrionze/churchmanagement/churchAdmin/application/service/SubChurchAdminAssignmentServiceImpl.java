package com.mikkytrionze.churchmanagement.churchAdmin.application.service;

import com.mikkytrionze.churchAdmin.application.dto.ChurchAdminUpdatedEvent;
import com.mikkytrionze.churchmanagement.church.domain.model.Church;
import com.mikkytrionze.churchmanagement.church.domain.repository.ChurchRepository;
import com.mikkytrionze.churchmanagement.churchAdmin.api.request.SubChurchAdminAssignmentRequest;
import com.mikkytrionze.churchmanagement.churchAdmin.api.response.SubChurchAdminAssignmentResponse;
import com.mikkytrionze.churchmanagement.churchAdmin.domain.gateway.ChurchAdminEventPublisher;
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

import java.time.Instant;
import java.util.List;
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
    private final ChurchAdminEventPublisher churchAdminEventPublisher;

    @Override
    public List<SubChurchAdminAssignmentResponse> list(Long churchId) {
        Church church = getManagedSubChurchTarget(churchId);
        securityUtils.assertCanManageSubChurchTarget(church.getId());
        return assignmentRepository.findByChurchIdOrderByCreatedAtDesc(churchId).stream().map(this::toResponse).toList();
    }

    @Override
    public SubChurchAdminAssignmentResponse assign(Long churchId, SubChurchAdminAssignmentRequest request) {
        validateRequest(request);
        Church church = getManagedSubChurchTarget(churchId);
        securityUtils.assertCanManageSubChurchTarget(church.getId());
        Member assignee = resolveAssignee(request.getAssigneeUserId());
        ensureEligibleAssignee(assignee);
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
        validateRequest(request);
        Church church = getManagedSubChurchTarget(churchId);
        securityUtils.assertCanManageSubChurchTarget(church.getId());
        SubChurchAdminAssignment existing = assignmentRepository.findByIdAndChurchId(assignmentId, churchId)
                .orElseThrow(() -> new ResourceNotFoundException("Assignment not found: " + assignmentId));
        if (existing.getStatus() != SubChurchAdminAssignment.Status.ACTIVE) {
            throw new ConflictException("ASSIGNMENT_NOT_ACTIVE", "Only active assignments can be changed.");
        }
        Member newAssignee = resolveAssignee(request.getAssigneeUserId());
        ensureEligibleAssignee(newAssignee);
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
        Church church = getManagedSubChurchTarget(churchId);
        securityUtils.assertCanManageSubChurchTarget(church.getId());
        SubChurchAdminAssignment existing = assignmentRepository.findByIdAndChurchId(assignmentId, churchId)
                .orElseThrow(() -> new ResourceNotFoundException("Assignment not found: " + assignmentId));
        if (existing.getStatus() != SubChurchAdminAssignment.Status.ACTIVE) {
            throw new ConflictException("ASSIGNMENT_NOT_ACTIVE", "Only active assignments can be removed.");
        }
        existing.setStatus(SubChurchAdminAssignment.Status.REMOVED);
        existing.setActionType(SubChurchAdminAssignment.ActionType.REMOVE);
        existing.setRemovedAt(Instant.now());
        assignmentRepository.save(existing);
        publishRoleEvent(false, churchId, existing.getAssigneeUserId());
        audit(churchId, existing.getAssigneeUserId(), existing.getId(), "REMOVE", "SUCCESS", null, existing.getReason());
    }

    private Church getManagedSubChurchTarget(Long churchId) {
        Church church = churchRepository.findById(churchId)
                .orElseThrow(() -> new ResourceNotFoundException("Church not found with id: " + churchId));
        if (church.getParentChurch() == null) {
            throw new AccessDeniedException("Managed parent church cannot be assigned through this feature");
        }
        if (church.getStatus() != null && !"ACTIVE".equalsIgnoreCase(church.getStatus())) {
            throw new IllegalArgumentException("Target church must be active");
        }
        return church;
    }

    private Member resolveAssignee(Long assigneeUserId) {
        if (assigneeUserId == null) throw new IllegalArgumentException("assigneeUserId is required");
        return memberRepository.findByUserId(assigneeUserId)
                .orElseThrow(() -> new ResourceNotFoundException("Eligible assignee not found for userId: " + assigneeUserId));
    }

    private void ensureEligibleAssignee(Member assignee) {
        if (assignee == null || assignee.getUserId() == null) {
            throw new IllegalArgumentException("Assignee must be an existing eligible user/member with a linked userId");
        }
        if (assignee.isDeleted()) {
            throw new IllegalArgumentException("Assignee is not eligible for assignment");
        }
    }

    private void validateRequest(SubChurchAdminAssignmentRequest request) {
        if (request == null || request.getAssigneeUserId() == null) {
            throw new IllegalArgumentException("assigneeUserId is required");
        }
    }

    private void publishRoleEvent(boolean activate, Long churchId, Long assigneeUserId) {
        try {
            if (assigneeUserId == null) return;
            churchAdminEventPublisher.publishChurchAdminUpdated(ChurchAdminUpdatedEvent.builder()
                    .activate(activate)
                    .churchId(churchId)
                    .memberId(assigneeUserId)
                    .build());
        } catch (Exception e) {
            log.warn("Failed publishing church admin event: {}", e.getMessage());
        }
    }

    private void audit(Long churchId, Long assigneeUserId, Long assignmentId, String action, String outcome, String reasonCode, String reason) {
        assignmentAuditService.record(new SubChurchAdminAssignmentAuditService.AssignmentAudit(
                churchId, assigneeUserId, assignmentId, action, outcome, reasonCode, reason,
                securityUtils.getCurrentUserIdOrNull(), currentCorrelationId()));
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
