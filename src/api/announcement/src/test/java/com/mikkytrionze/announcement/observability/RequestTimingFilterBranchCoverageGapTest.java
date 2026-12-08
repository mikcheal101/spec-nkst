package com.mikkytrionze.announcement.observability;

import static org.assertj.core.api.Assertions.assertThat;

import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

/**
 * T199 - closes the correlation-id resolution branches: an explicit header wins, the MDC
 * value is reused when the header is absent, and a fresh id is generated otherwise.
 */
class RequestTimingFilterBranchCoverageGapTest {

    private final SimpleMeterRegistry registry = new SimpleMeterRegistry();
    private final RequestTimingFilter filter = new RequestTimingFilter(registry);

    @AfterEach
    void clearMdc() {
        MDC.clear();
    }

    @Test
    void explicitHeaderIsPropagated() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/v1/announcements");
        request.addHeader("X-Correlation-ID", "cid-1");
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(request, response, new MockFilterChain());

        assertThat(response.getHeader("X-Correlation-ID")).isEqualTo("cid-1");
        assertThat(MDC.get("correlationId")).isNull();
        assertThat(registry.get("http.server.request.latency").timer().count()).isOne();
    }

    @Test
    void mdcValueIsReusedWhenTheHeaderIsAbsent() throws Exception {
        MDC.put("correlationId", "mdc-1");
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/v1/announcements");
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(request, response, new MockFilterChain());

        assertThat(response.getHeader("X-Correlation-ID")).isEqualTo("mdc-1");
        assertThat(MDC.get("correlationId")).isNull();
    }

    @Test
    void freshIdIsGeneratedWhenHeaderAndMdcAreAbsent() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/v1/announcements");
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(request, response, new MockFilterChain());

        String generated = response.getHeader("X-Correlation-ID");
        assertThat(generated).isNotBlank();
        assertThat(UUID.fromString(generated)).isNotNull();
        assertThat(MDC.get("correlationId")).isNull();
    }

    @Test
    void blankHeaderAndBlankMdcFallBackToAGeneratedId() throws Exception {
        MDC.put("correlationId", "   ");
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/v1/announcements");
        request.addHeader("X-Correlation-ID", "   ");
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(request, response, new MockFilterChain());

        String generated = response.getHeader("X-Correlation-ID");
        assertThat(generated).isNotBlank();
        assertThat(generated).isNotEqualTo("   ");
        assertThat(MDC.get("correlationId")).isNull();
    }
}
