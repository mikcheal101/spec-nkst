package com.mikkytrionze.churchmanagement.churchAdmin.application.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.mikkytrionze.churchmanagement.churchAdmin.domain.model.SubChurchAdminAssignmentAudit;
import com.mikkytrionze.churchmanagement.churchAdmin.domain.repository.SubChurchAdminAssignmentAuditRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@ExtendWith(MockitoExtension.class)
class SubChurchAdminAssignmentAuditServiceTest {

    @Mock
    private SubChurchAdminAssignmentAuditRepository repository;

    private final ObjectMapper objectMapper = new ObjectMapper();

    private SubChurchAdminAssignmentAuditService service;

    @BeforeEach
    void setUp() {
        service = new SubChurchAdminAssignmentAuditService(repository);
    }

    @Test
    void recordFailureUsesRequiresNewAndSerializesReasonWithObjectMapperIncludingEscapes() throws Exception {
        when(repository.save(any(SubChurchAdminAssignmentAudit.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        service.recordFailure(new SubChurchAdminAssignmentAuditService.AssignmentAudit(
                2L, 100L, 5L, "ASSIGN", "FAILURE", "ASSIGNEE_INELIGIBLE",
                "reason \"quoted\"\nsecond line", 1L, "corr-1"));

        ArgumentCaptor<SubChurchAdminAssignmentAudit> captor =
                ArgumentCaptor.forClass(SubChurchAdminAssignmentAudit.class);
        verify(repository).save(captor.capture());
        SubChurchAdminAssignmentAudit saved = captor.getValue();
        JsonNode details = objectMapper.readTree(saved.getDetails());
        assertEquals("reason \"quoted\"\nsecond line", details.get("reason").asText());
        assertEquals(1, details.size());
        assertEquals("ASSIGNEE_INELIGIBLE", saved.getReasonCode());
        assertEquals("FAILURE", saved.getOutcome());
        assertEquals("corr-1", saved.getCorrelationId());
    }

    @Test
    void recordSuccessUsesRequiredAndSerializesNullReasonAsJsonNull() throws Exception {
        when(repository.save(any(SubChurchAdminAssignmentAudit.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        service.recordSuccess(new SubChurchAdminAssignmentAuditService.AssignmentAudit(
                2L, 100L, 5L, "REMOVE", "SUCCESS", null, null, 1L, "corr-2"));

        ArgumentCaptor<SubChurchAdminAssignmentAudit> captor =
                ArgumentCaptor.forClass(SubChurchAdminAssignmentAudit.class);
        verify(repository).save(captor.capture());
        JsonNode details = objectMapper.readTree(captor.getValue().getDetails());
        assertTrue(details.get("reason").isNull());
        assertEquals(1, details.size());
    }

    @Test
    void auditMethodsUseDistinctTransactionPropagation() throws Exception {
        Transactional success = SubChurchAdminAssignmentAuditService.class
                .getMethod("recordSuccess", SubChurchAdminAssignmentAuditService.AssignmentAudit.class)
                .getAnnotation(Transactional.class);
        Transactional failure = SubChurchAdminAssignmentAuditService.class
                .getMethod("recordFailure", SubChurchAdminAssignmentAuditService.AssignmentAudit.class)
                .getAnnotation(Transactional.class);

        assertNotNull(success);
        assertNotNull(failure);
        assertEquals(Propagation.REQUIRED, success.propagation());
        assertEquals(Propagation.REQUIRES_NEW, failure.propagation());
    }
}
