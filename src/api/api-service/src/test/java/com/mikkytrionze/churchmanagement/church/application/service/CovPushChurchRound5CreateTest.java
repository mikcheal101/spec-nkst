package com.mikkytrionze.churchmanagement.church.application.service;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import com.mikkytrionze.churchmanagement.church.api.request.ChurchRequest;
import com.mikkytrionze.churchmanagement.church.domain.model.Church;
import com.mikkytrionze.churchmanagement.church.domain.repository.ChurchRepository;
import com.mikkytrionze.churchmanagement.shared.exception.ConflictException;
import com.mikkytrionze.churchmanagement.shared.security.SecurityUtils;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.slf4j.MDC;

/** Round-5 push: reachable create-path misses in {@link ChurchServiceImpl}. */
@ExtendWith(MockitoExtension.class)
class CovPushChurchRound5CreateTest {

    @Mock private ChurchRepository churchRepository;
    @Mock private SecurityUtils securityUtils;
    @Mock private ChurchCreateAuditService churchCreateAuditService;
    @Mock private ChurchResponseCache churchResponseCache;

    private ChurchServiceImpl service;

    @BeforeEach
    void setUp() {
        MDC.clear();
        service = new ChurchServiceImpl(churchRepository, securityUtils, churchCreateAuditService, churchResponseCache);
    }

    @AfterEach
    void tearDown() {
        MDC.clear();
    }

    @Test
    void nullRequest_throwsAndAuditsValidationFailure() {
        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class, () -> service.createChurch(null));
        assertEquals("Church request is required", ex.getMessage());
        ChurchCreateAuditService.ChurchCreateAudit audit = capturedAudit();
        assertEquals("FAILURE", audit.outcome());
        assertEquals("VALIDATION_FAILED", audit.reasonCode());
        assertNull(audit.churchId());
        assertNull(audit.parentChurchId());
        verify(churchRepository, never()).saveAndFlush(any(Church.class));
    }

    @Test
    void topLevelDuplicate_throwsChurchDuplicate() {
        ChurchRequest request = ChurchRequest.builder().name("St Mary").address("Addr").build();
        when(securityUtils.isSuperAdmin()).thenReturn(true);
        when(churchRepository.existsDuplicateNameInParent(isNull(), eq("St Mary"))).thenReturn(true);

        ConflictException ex = assertThrows(ConflictException.class, () -> service.createChurch(request));
        assertEquals("CHURCH_DUPLICATE", ex.getCode());
        assertEquals("A church with the same name already exists.", ex.getMessage());
        ChurchCreateAuditService.ChurchCreateAudit audit = capturedAudit();
        assertEquals("FAILURE", audit.outcome());
        assertEquals("CHURCH_DUPLICATE", audit.reasonCode());
        verify(churchRepository, never()).saveAndFlush(any(Church.class));
    }

    @Test
    void explicitStatusIsUppercasedOnSave() {
        ChurchRequest request = ChurchRequest.builder().name("Grace").address("Addr").status("suspended").build();
        when(securityUtils.isSuperAdmin()).thenReturn(true);
        when(churchRepository.saveAndFlush(any(Church.class))).thenAnswer(i -> {
            Church c = i.getArgument(0);
            c.setId(6L);
            return c;
        });

        var response = service.createChurch(request);

        ArgumentCaptor<Church> saved = ArgumentCaptor.forClass(Church.class);
        verify(churchRepository).saveAndFlush(saved.capture());
        assertEquals("SUSPENDED", saved.getValue().getStatus());
        assertEquals("SUSPENDED", response.getStatus());
        assertEquals("SUCCESS", capturedAudit().outcome());
    }

    @Test
    void nullStatusParent_allowsCreate() {
        ChurchRequest request = ChurchRequest.builder().name("Child").address("Addr").parentChurchId(5L).build();
        Church parent = Church.builder().id(5L).name("PARENT").status(null).address("P").build();
        when(securityUtils.isSuperAdmin()).thenReturn(true);
        when(churchRepository.findById(5L)).thenReturn(Optional.of(parent));
        when(churchRepository.saveAndFlush(any(Church.class))).thenAnswer(i -> {
            Church c = i.getArgument(0);
            c.setId(7L);
            return c;
        });

        var response = service.createChurch(request);

        assertEquals(7L, response.getId());
        ChurchCreateAuditService.ChurchCreateAudit audit = capturedAudit();
        assertEquals("SUCCESS", audit.outcome());
        assertEquals(7L, audit.churchId());
        assertEquals(5L, audit.parentChurchId());
    }

    @Test
    void unexpectedFailure_auditsUnexpectedError() {
        ChurchRequest request = ChurchRequest.builder().name("Boom").address("Addr").build();
        when(securityUtils.isSuperAdmin()).thenReturn(true);
        when(churchRepository.saveAndFlush(any(Church.class))).thenThrow(new IllegalStateException("boom"));

        assertThrows(IllegalStateException.class, () -> service.createChurch(request));
        ChurchCreateAuditService.ChurchCreateAudit audit = capturedAudit();
        assertEquals("FAILURE", audit.outcome());
        assertEquals("UNEXPECTED_ERROR", audit.reasonCode());
        assertNull(audit.churchId());
    }

    @Test
    void nullName_throws() {
        ChurchRequest request = ChurchRequest.builder().name(null).address("Addr").build();
        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class, () -> service.createChurch(request));
        assertEquals("Church name is required!", ex.getMessage());
        assertEquals("VALIDATION_FAILED", capturedAudit().reasonCode());
        verify(churchRepository, never()).saveAndFlush(any(Church.class));
    }

    @Test
    void nullAddress_throws() {
        ChurchRequest request = ChurchRequest.builder().name("Grace").address(null).build();
        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class, () -> service.createChurch(request));
        assertEquals("Address is required!", ex.getMessage());
        assertEquals("VALIDATION_FAILED", capturedAudit().reasonCode());
        verify(churchRepository, never()).saveAndFlush(any(Church.class));
    }

    @Test
    void blankAddress_throws() {
        ChurchRequest request = ChurchRequest.builder().name("Grace").address("   ").build();
        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class, () -> service.createChurch(request));
        assertEquals("Address is required!", ex.getMessage());
        assertEquals("VALIDATION_FAILED", capturedAudit().reasonCode());
        verify(churchRepository, never()).saveAndFlush(any(Church.class));
    }

    @Test
    void mdcCorrelationIdPropagatedToAudit() {
        MDC.put("correlationId", "corr-5");
        try {
            stubTopLevelSuccess(6L);
            service.createChurch(ChurchRequest.builder().name("Grace").address("Addr").build());
            assertEquals("corr-5", capturedAudit().correlationId());
        } finally {
            MDC.clear();
        }
    }

    @Test
    void absentMdc_generatesUuidCorrelationId() {
        stubTopLevelSuccess(6L);
        service.createChurch(ChurchRequest.builder().name("Grace").address("Addr").build());
        String correlationId = capturedAudit().correlationId();
        assertNotNull(correlationId);
        assertFalse(correlationId.isBlank());
        assertDoesNotThrow(() -> UUID.fromString(correlationId));
    }

    @Test
    void blankMdc_generatesFreshCorrelationId() {
        MDC.put("correlationId", "   ");
        try {
            stubTopLevelSuccess(6L);
            service.createChurch(ChurchRequest.builder().name("Grace").address("Addr").build());
            String correlationId = capturedAudit().correlationId();
            assertNotEquals("   ", correlationId);
            assertDoesNotThrow(() -> UUID.fromString(correlationId));
        } finally {
            MDC.clear();
        }
    }

    private void stubTopLevelSuccess(long id) {
        when(securityUtils.isSuperAdmin()).thenReturn(true);
        when(churchRepository.saveAndFlush(any(Church.class))).thenAnswer(i -> {
            Church c = i.getArgument(0);
            c.setId(id);
            return c;
        });
    }

    private ChurchCreateAuditService.ChurchCreateAudit capturedAudit() {
        ArgumentCaptor<ChurchCreateAuditService.ChurchCreateAudit> captor =
                ArgumentCaptor.forClass(ChurchCreateAuditService.ChurchCreateAudit.class);
        verify(churchCreateAuditService).record(captor.capture());
        return captor.getValue();
    }
}
