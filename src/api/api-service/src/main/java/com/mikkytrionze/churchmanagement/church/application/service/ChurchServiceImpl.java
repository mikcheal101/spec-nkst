package com.mikkytrionze.churchmanagement.church.application.service;

import com.mikkytrionze.churchmanagement.church.application.mapper.ChurchMapper;
import com.mikkytrionze.churchmanagement.church.api.request.ChurchRequest;
import com.mikkytrionze.churchmanagement.church.api.response.ChurchResponse;
import com.mikkytrionze.churchmanagement.church.domain.model.Church;
import com.mikkytrionze.churchmanagement.church.domain.repository.ChurchRepository;
import com.mikkytrionze.churchmanagement.church.domain.service.ChurchService;
import com.mikkytrionze.churchmanagement.shared.exception.ConflictException;
import com.mikkytrionze.churchmanagement.shared.exception.ResourceNotFoundException;
import com.mikkytrionze.churchmanagement.shared.security.SecurityUtils;
import jakarta.transaction.Transactional;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.slf4j.MDC;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

@Slf4j
@Service
@Transactional
@RequiredArgsConstructor
public class ChurchServiceImpl implements ChurchService {

    private final ChurchRepository churchRepository;
    private final SecurityUtils securityUtils;
    private final ChurchCreateAuditService churchCreateAuditService;
    private final ChurchResponseCache churchResponseCache;

    /**
     * Optional so unit tests that construct the service directly remain valid. Production wires
     * the outbox, and an enqueue failure then rolls the mutation back.
     */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.mikkytrionze.churchmanagement.search.application.service.SearchOutboxService searchOutboxService;

    @Override
    @CacheEvict(value = "churches", beforeInvocation = true, allEntries = true)
    public void deleteChurch(Long id) throws ResourceNotFoundException {
        log.info("Deleting church with id: {}", id);
        securityUtils.assertChurchScope(id);
        Church church = getChurchById(id);
        church.setDeleted(true);
        Church saved = churchRepository.save(church);
        enqueueChurchDelete(saved);
    }

    @Override
    public ChurchResponse getChurch(Long id) {
        log.info("Get Church with id: {}", id);
        if (id == null) {
            throw new IllegalArgumentException("Church Id is required!");
        }
        securityUtils.assertChurchScope(id);
        return churchResponseCache.load(id);
    }

    @Override
    @CacheEvict(value = "churches", allEntries = true)
    public ChurchResponse createChurch(ChurchRequest churchRequest) {
        log.info("Creating a church entity with name: {}", churchRequest == null ? null : churchRequest.getName());
        Long requestedParentId = churchRequest == null ? null : churchRequest.getParentChurchId();
        try {
            validateChurchRequest(churchRequest);

            Church parentChurch = null;
            if (requestedParentId != null) {
                parentChurch = churchRepository.findById(requestedParentId)
                        .orElseThrow(() -> new ResourceNotFoundException("Parent church not found: " + requestedParentId));
                if (!securityUtils.isSuperAdmin()
                        && (!securityUtils.hasChurchScope(parentChurch.getId(), true)
                            || !securityUtils.canManageParentForCreate(parentChurch.getId()))) {
                    throw new AccessDeniedException("Church scope denied");
                }
                if (parentChurch.getStatus() != null && !"ACTIVE".equalsIgnoreCase(parentChurch.getStatus())) {
                    throw new IllegalArgumentException("Parent church must be active");
                }
                if (churchRepository.existsDuplicateNameInParent(parentChurch.getId(), churchRequest.getName())) {
                    throw new ConflictException("SUBCHURCH_DUPLICATE", "A sub-church with the same name already exists under the selected parent church.");
                }
            } else {
                if (!securityUtils.isSuperAdmin()) {
                    throw new AccessDeniedException("Only super admins can create parent churches");
                }
                if (churchRepository.existsDuplicateNameInParent(null, churchRequest.getName())) {
                    throw new ConflictException("CHURCH_DUPLICATE", "A church with the same name already exists.");
                }
            }

            Church church = Church.builder()
                    .name(churchRequest.getName().trim().toUpperCase())
                    .address(churchRequest.getAddress())
                    .emailAddress(churchRequest.getEmailAddress())
                    .telNumber(churchRequest.getTelNumber())
                    .status(churchRequest.getStatus() == null ? "ACTIVE" : churchRequest.getStatus().toUpperCase())
                    .churchType(parentChurch == null ? "PARENT" : "SUB_CHURCH")
                    .parentChurch(parentChurch)
                    .build();
            // Flush inside the guarded block so generated unique-key violations are
            // translated here (409 + failure audit) instead of surfacing at commit
            // as UnexpectedRollbackException/500.
            Church savedChurch = churchRepository.saveAndFlush(church);
            enqueueChurchUpsert(savedChurch);
            auditSubChurchCreate(savedChurch.getId(), requestedParentId, "SUCCESS", null);
            return ChurchMapper.toResponse(savedChurch);
        } catch (RuntimeException ex) {
            auditSubChurchCreate(null, requestedParentId, "FAILURE", createFailureReasonCode(ex));
            throw ex;
        }
    }

    private String createFailureReasonCode(RuntimeException ex) {
        if (ex instanceof ConflictException conflict) return conflict.getCode();
        if (ex instanceof AccessDeniedException) return "AUTHZ_FORBIDDEN";
        if (ex instanceof ResourceNotFoundException) return "PARENT_NOT_FOUND";
        if (ex instanceof DataIntegrityViolationException) return "CONFLICT";
        if (ex instanceof IllegalArgumentException) return "VALIDATION_FAILED";
        return "UNEXPECTED_ERROR";
    }

    @Override
    @Transactional
    @CacheEvict(value = "churches", allEntries = true)
    public ChurchResponse updateChurch(Long id, ChurchRequest churchRequest) throws DataIntegrityViolationException {
        log.info("Updating a church with id: {}", id);
        validateChurchRequest(churchRequest);
        securityUtils.assertChurchScope(id);

        Church existingChurch = getChurchById(id);
        Long existingParentId = existingChurch.getParentChurch() != null ? existingChurch.getParentChurch().getId() : null;
        Long requestedParentId = churchRequest.getParentChurchId();
        boolean superAdmin = securityUtils.isSuperAdmin();
        if (requestedParentId == null && !superAdmin) {
            // Omitted/null parent on a non-super-admin update means "leave the current parent alone".
            // Only a super admin may explicitly clear a parent by sending null.
            requestedParentId = existingParentId;
        }
        boolean requestingParentChurchChange = !Objects.equals(requestedParentId, existingParentId);
        if (requestingParentChurchChange && !superAdmin) {
            throw new AccessDeniedException("Only super admins can re-parent churches");
        }

        final Long parentIdForLookup = requestedParentId;
        Church targetParent = existingChurch.getParentChurch();
        if (requestingParentChurchChange) {
            targetParent = parentIdForLookup == null ? null : churchRepository.findById(parentIdForLookup)
                    .orElseThrow(() -> new ResourceNotFoundException("Parent church not found: " + parentIdForLookup));
            if (targetParent != null && targetParent.getStatus() != null && !"ACTIVE".equalsIgnoreCase(targetParent.getStatus())) {
                throw new IllegalArgumentException("Parent church must be active");
            }
            existingChurch.setParentChurch(targetParent);
        }

        boolean duplicate = targetParent == null
                ? churchRepository.existsDuplicateNameInParentExcludingId(null, churchRequest.getName(), id)
                : churchRepository.existsDuplicateNameInParentExcludingId(targetParent.getId(), churchRequest.getName(), id);
        if (duplicate) {
            throw new ConflictException(targetParent == null ? "CHURCH_DUPLICATE" : "SUBCHURCH_DUPLICATE",
                    targetParent == null ? "A church with the same name already exists." : "A sub-church with the same name already exists under the selected parent church.");
        }

        existingChurch.setName(churchRequest.getName().trim().toUpperCase());
        existingChurch.setAddress(churchRequest.getAddress());
        existingChurch.setEmailAddress(churchRequest.getEmailAddress());
        existingChurch.setTelNumber(churchRequest.getTelNumber());
        if (churchRequest.getStatus() != null) {
            String next = churchRequest.getStatus().toUpperCase();
            String current = existingChurch.getStatus() == null ? "ACTIVE" : existingChurch.getStatus().toUpperCase();
            if (!isAllowedTransition(current, next)) throw new IllegalArgumentException("Invalid church status transition: " + current + " -> " + next);
            existingChurch.setStatus(next);
            if (!"ACTIVE".equals(next)) {
                existingChurch.getSubChurches().forEach(sc -> { if (isAllowedTransition(sc.getStatus() == null ? "ACTIVE" : sc.getStatus().toUpperCase(), next)) sc.setStatus(next); });
            }
        }
        existingChurch.setChurchType(existingChurch.getParentChurch() == null ? "PARENT" : "SUB_CHURCH");

        Church updatedChurch = churchRepository.save(existingChurch);
        enqueueChurchUpsert(updatedChurch);
        return ChurchMapper.toResponse(updatedChurch);
    }

    @Override
    public Page<ChurchResponse> getChurches(Pageable pageable) {
        log.info("Fetching all the churches with pagination: {}", pageable);
        if (securityUtils.isSuperAdmin()) {
            return churchRepository.findAll(pageable).map(ChurchMapper::toResponse);
        }
        Set<Long> scopedIds = securityUtils.getScopedChurchIds();
        if (scopedIds.isEmpty()) {
            return new PageImpl<>(List.of(), pageable, 0);
        }
        return churchRepository.findByIdIn(scopedIds, pageable).map(ChurchMapper::toResponse);
    }

    @Override
    public Page<ChurchResponse> getChurches(Pageable pageable, String search) {
        String term = search == null ? null : search.trim();
        if (term != null && !term.isEmpty() && term.codePointCount(0, term.length()) > 100) {
            throw new com.mikkytrionze.churchmanagement.shared.exception.BadRequestException(
                    "Search term must be 100 characters or fewer");
        }
        Pageable effective = pageable.getSort().isSorted()
                ? pageable
                : org.springframework.data.domain.PageRequest.of(
                        pageable.getPageNumber(),
                        pageable.getPageSize(),
                        org.springframework.data.domain.Sort.by(
                                org.springframework.data.domain.Sort.Order.asc("name"),
                                org.springframework.data.domain.Sort.Order.asc("id")));
        if (term == null || term.isEmpty()) {
            return getChurches(effective);
        }
        log.info("Searching churches with a term of {} code points", term.codePointCount(0, term.length()));
        if (securityUtils.isSuperAdmin()) {
            return churchRepository.searchAll(term, effective).map(ChurchMapper::toResponse);
        }
        Set<Long> scopedIds = securityUtils.getScopedChurchIds();
        if (scopedIds.isEmpty()) {
            return new PageImpl<>(List.of(), effective, 0);
        }
        return churchRepository.searchByIdIn(scopedIds, term, effective).map(ChurchMapper::toResponse);
    }

    @Override
    public Page<ChurchResponse> getSubChurches(Long id, Pageable pageable) {
        log.info("Fetching all the sub churches for church with id: {},  with pagination: {}", id, pageable);
        securityUtils.assertChurchScope(id);
        Page<Church> churchPage = churchRepository.findByParentChurchId(id, pageable);
        return churchPage.map(ChurchMapper::toResponse);
    }

    @Override
    public Church findChurchById(Long id) {
        return churchRepository.findById(id).orElse(null);
    }

    private Church getChurchById(Long id) throws IllegalArgumentException {
        if (id == null) {
            throw new IllegalArgumentException("Church Id is required!");
        }
        return churchRepository.findById(id).orElseThrow(
                () -> new ResourceNotFoundException(Church.class.getName(), id));
    }

    private void enqueueChurchUpsert(Church church) {
        if (searchOutboxService != null) {
            searchOutboxService.enqueueUpsert(
                    com.mikkytrionze.churchmanagement.search.domain.model.SearchEntityType.CHURCH,
                    church.getId(),
                    churchVersion(church),
                    MDC.get("correlationId"));
        }
    }

    private void enqueueChurchDelete(Church church) {
        if (searchOutboxService != null) {
            searchOutboxService.enqueueDelete(
                    com.mikkytrionze.churchmanagement.search.domain.model.SearchEntityType.CHURCH,
                    church.getId(),
                    churchVersion(church),
                    MDC.get("correlationId"));
        }
    }

    private long churchVersion(Church church) {
        java.time.LocalDateTime timestamp = church.getUpdatedAt() != null
                ? church.getUpdatedAt()
                : church.getCreatedAt();
        return timestamp == null
                ? System.currentTimeMillis()
                : timestamp.toInstant(java.time.ZoneOffset.UTC).toEpochMilli();
    }

    private void validateChurchRequest(ChurchRequest request) {
        if (request == null) throw new IllegalArgumentException("Church request is required");
        if (request.getName() == null || request.getName().trim().isEmpty()) throw new IllegalArgumentException("Church name is required!");
        if (request.getAddress() == null || request.getAddress().trim().isEmpty()) throw new IllegalArgumentException("Address is required!");
    }

    private boolean isAllowedTransition(String current, String next) {
        if (current.equals(next)) return true;
        return switch (current) {
            case "ACTIVE" -> java.util.Set.of("SUSPENDED", "INACTIVE", "ARCHIVED").contains(next);
            case "SUSPENDED" -> java.util.Set.of("ACTIVE", "INACTIVE", "ARCHIVED").contains(next);
            case "INACTIVE" -> java.util.Set.of("ACTIVE", "ARCHIVED").contains(next);
            case "ARCHIVED" -> false;
            default -> false;
        };
    }

    private void auditSubChurchCreate(Long churchId, Long parentChurchId, String outcome, String reasonCode) {
        String correlationId = MDC.get("correlationId");
        if (correlationId == null || correlationId.isBlank()) correlationId = UUID.randomUUID().toString();
        churchCreateAuditService.record(new ChurchCreateAuditService.ChurchCreateAudit(
                churchId, parentChurchId, outcome, reasonCode, securityUtils.getCurrentUserIdOrNull(), correlationId));
    }
}
