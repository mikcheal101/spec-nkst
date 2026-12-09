package com.mikkytrionze.churchmanagement.shared.audit;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import java.time.Instant;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.slf4j.MDC;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import com.mikkytrionze.churchmanagement.church.application.service.GrpcChurchService;
import com.mikkytrionze.churchmanagement.shared.config.GrpcConfig;
import com.mikkytrionze.churchmanagement.shared.observability.RequestTimingFilter;
import com.mikkytrionze.churchmanagement.shared.outbox.OutboxLeaseSupport;
import com.mikkytrionze.churchmanagement.shared.outbox.OutboxLeaseSupport.ClaimById;
import com.mikkytrionze.churchmanagement.shared.outbox.OutboxLeaseSupport.FinalizeClaim;
import com.mikkytrionze.churchmanagement.shared.outbox.OutboxLeaseSupport.MarkClaimed;
import com.mikkytrionze.churchmanagement.shared.web.CorrelationIdFilter;

import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import jakarta.servlet.http.HttpServletRequest;

/**
 * T081 round-5: reachable misses across the small shared infra files —
 * {@link RoleAssignmentProvenanceService} blank fallbacks,
 * {@link RequestTimingFilter} correlation fallbacks,
 * {@link CorrelationIdFilter} blank-header regeneration,
 * {@link GrpcConfig} stop-without-start, and
 * {@link OutboxLeaseSupport} claim/finalize sides.
 */
class CovPushSharedRound5InfraTest {

    @AfterEach
    void tearDown() {
        MDC.clear();
    }

    private static MockHttpServletRequest timedRequest() {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/v1/members");
        request.setRequestURI("/api/v1/members");
        return request;
    }

    @Test
    void recordAssignedPinsFallbacks() {
        AuditLogRepository repository = mock(AuditLogRepository.class);
        RoleAssignmentProvenanceService service = new RoleAssignmentProvenanceService(repository);
        MDC.put("correlationId", "  ");

        service.recordAssigned(9L, "   ", 3L);

        ArgumentCaptor<AuditLogEntity> captor = ArgumentCaptor.forClass(AuditLogEntity.class);
        verify(repository).save(captor.capture());
        assertEquals(RoleAssignmentProvenanceService.ACTION, captor.getValue().getAction());
        assertEquals("3", captor.getValue().getResourceId());
        assertEquals("unknown", captor.getValue().getActorUsername());
        assertFalse(captor.getValue().getCorrelationId().isBlank());
    }

    @Test
    void recordAssignedIgnoresNullTarget() {
        AuditLogRepository repository = mock(AuditLogRepository.class);
        RoleAssignmentProvenanceService service = new RoleAssignmentProvenanceService(repository);

        service.recordAssigned(9L, "op", null);

        verifyNoInteractions(repository);
    }

    @Test
    void searchBlankFiltersBecomeNull() {
        AuditLogRepository repository = mock(AuditLogRepository.class);
        when(repository.search(any(), any(), any(), any(), any(), any())).thenReturn(Page.empty());
        RoleAssignmentProvenanceService service = new RoleAssignmentProvenanceService(repository);

        service.search("  ", 1L, null, "", Pageable.unpaged());

        verify(repository).search(isNull(), eq(1L), isNull(), isNull(), isNull(),
                eq(Pageable.unpaged()));
    }

    @Test
    void timingCorrelationFallbacks() throws Exception {
        SimpleMeterRegistry registry = new SimpleMeterRegistry();
        RequestTimingFilter filter = new RequestTimingFilter(registry);

        MockHttpServletRequest headered = timedRequest();
        headered.addHeader("X-Correlation-ID", "caller-9");
        MockHttpServletResponse headeredResponse = new MockHttpServletResponse();
        filter.doFilter(headered, headeredResponse, (req, res) -> {
        });
        assertEquals("caller-9", headeredResponse.getHeader("X-Correlation-ID"));
        assertNull(MDC.get("correlationId"));

        MDC.put("correlationId", "mdc-9");
        MockHttpServletResponse mdcResponse = new MockHttpServletResponse();
        filter.doFilter(timedRequest(), mdcResponse, (req, res) -> {
        });
        assertEquals("mdc-9", mdcResponse.getHeader("X-Correlation-ID"));
        assertNull(MDC.get("correlationId"));

        MDC.clear();
        MockHttpServletResponse generatedResponse = new MockHttpServletResponse();
        filter.doFilter(timedRequest(), generatedResponse, (req, res) -> {
        });
        assertFalse(generatedResponse.getHeader("X-Correlation-ID").isBlank());
        assertNull(MDC.get("correlationId"));

        assertEquals(3L, registry.get("http.server.request.latency").timer().count());
    }

    @Test
    void timingBlankInputsRegenerate() throws Exception {
        RequestTimingFilter filter = new RequestTimingFilter(new SimpleMeterRegistry());
        MockHttpServletRequest request = timedRequest();
        request.addHeader("X-Correlation-ID", "   ");
        MDC.put("correlationId", "  ");
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(request, response, (req, res) -> {
        });

        assertFalse(response.getHeader("X-Correlation-ID").isBlank());
        assertNull(MDC.get("correlationId"));
    }

    @Test
    void correlationBlankHeaderRegenerates() throws Exception {
        CorrelationIdFilter filter = new CorrelationIdFilter();
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/v1/members");
        request.addHeader("X-Correlation-ID", "   ");
        MockHttpServletResponse response = new MockHttpServletResponse();
        MockFilterChain chain = new MockFilterChain();

        filter.doFilter(request, response, chain);

        String echoed = response.getHeader(CorrelationIdFilter.HEADER);
        assertNotNull(echoed);
        assertFalse(echoed.isBlank());
        assertEquals(echoed, ((HttpServletRequest) chain.getRequest())
                .getHeader(CorrelationIdFilter.HEADER));
        assertNull(MDC.get(CorrelationIdFilter.MDC_KEY));
    }

    @Test
    void grpcStopWithoutStartIsNoop() {
        GrpcConfig config = new GrpcConfig(mock(GrpcChurchService.class));

        assertDoesNotThrow(config::stopServer);
    }

    @Test
    @SuppressWarnings("unchecked")
    void claimNullAndContestedReturnNull() {
        Instant now = Instant.now();
        ClaimById<String> claimer = mock(ClaimById.class);
        MarkClaimed<String> marker = mock(MarkClaimed.class);

        assertNull(OutboxLeaseSupport.<String, String>claim(1L, now, now, "w", id -> null,
                claimer, marker, 3, "PENDING", "IN_PROGRESS"));
        verifyNoInteractions(claimer, marker);

        when(claimer.claim(eq(1L), any(), eq("w"), any(), eq(3), eq("PENDING"), eq("IN_PROGRESS")))
                .thenReturn(0);
        assertNull(OutboxLeaseSupport.<String, String>claim(1L, now, now, "w", id -> "row",
                claimer, marker, 3, "PENDING", "IN_PROGRESS"));
        verify(marker, never()).mark(any(), any(), any());
    }

    @Test
    @SuppressWarnings("unchecked")
    void claimSuccessAndFinalizeBothSides() {
        Instant now = Instant.now();
        ClaimById<String> claimer = mock(ClaimById.class);
        MarkClaimed<String> marker = mock(MarkClaimed.class);
        when(claimer.claim(eq(1L), any(), eq("w"), any(), eq(3), eq("PENDING"), eq("IN_PROGRESS")))
                .thenReturn(1);

        assertEquals("row", OutboxLeaseSupport.<String, String>claim(1L, now, now, "w",
                id -> "row", claimer, marker, 3, "PENDING", "IN_PROGRESS"));
        verify(marker).mark(eq("row"), eq(now), eq("w"));

        FinalizeClaim<String> finalizer = mock(FinalizeClaim.class);
        when(finalizer.finalize(eq(1L), eq("w"), eq("DONE"), eq(1), isNull(), any(),
                eq("IN_PROGRESS"))).thenReturn(1).thenReturn(0);
        assertTrue(OutboxLeaseSupport.<String, String>finalize(1L, "w", "DONE", 1, null, now,
                finalizer, "IN_PROGRESS"));
        assertFalse(OutboxLeaseSupport.<String, String>finalize(1L, "w", "DONE", 1, null, now,
                finalizer, "IN_PROGRESS"));
    }
}
