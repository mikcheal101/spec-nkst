package com.mikkytrionze.auth.security;

import com.mikkytrionze.auth.user.infrastructure.security.InternalServiceTokenFilter;
import jakarta.servlet.http.HttpServletRequest;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * T5/T134. The internal credential endpoints are reachable only with the shared service token;
 * a blank configured token fails closed and no denial reaches the downstream chain.
 */
class InternalServiceTokenFilterTest {

    private static final String TOKEN = "internal-token-at-least-32-characters-long";

    private static MockHttpServletRequest request(String path) {
        return new MockHttpServletRequest("POST", path);
    }

    private static boolean chainInvoked(InternalServiceTokenFilter filter,
                                        MockHttpServletRequest request,
                                        MockHttpServletResponse response) throws Exception {
        MockFilterChain chain = new MockFilterChain();
        filter.doFilter(request, response, chain);
        return chain.getRequest() != null;
    }

    @Test
    void rejectsMissingBlankAndWrongTokensWithoutReachingTheChain() throws Exception {
        InternalServiceTokenFilter filter = new InternalServiceTokenFilter(TOKEN);
        for (String presented : new String[]{null, "", "   ", "wrong-token", TOKEN + "-suffix"}) {
            MockHttpServletRequest request = request("/internal/v1/credentials/provision");
            if (presented != null) request.addHeader(InternalServiceTokenFilter.HEADER, presented);
            MockHttpServletResponse response = new MockHttpServletResponse();

            assertFalse(chainInvoked(filter, request, response), "denied request must not reach the chain");
            assertEquals(401, response.getStatus());
            assertTrue(response.getContentAsString().contains("AUTH_UNAUTHORIZED"));
        }
    }

    @Test
    void acceptsTheExactConfiguredToken() throws Exception {
        InternalServiceTokenFilter filter = new InternalServiceTokenFilter(TOKEN);
        MockHttpServletRequest request = request("/internal/v1/credentials/relink");
        request.addHeader(InternalServiceTokenFilter.HEADER, TOKEN);
        MockHttpServletResponse response = new MockHttpServletResponse();

        assertTrue(chainInvoked(filter, request, response));
        assertEquals(200, response.getStatus());
    }

    @Test
    void aBlankConfiguredTokenFailsClosedEvenWhenACallerPresentsOne() throws Exception {
        InternalServiceTokenFilter filter = new InternalServiceTokenFilter("");
        MockHttpServletRequest request = request("/internal/v1/credentials/provision");
        request.addHeader(InternalServiceTokenFilter.HEADER, "");
        MockHttpServletResponse response = new MockHttpServletResponse();

        assertFalse(chainInvoked(filter, request, response));
        assertEquals(401, response.getStatus());
    }

    @Test
    void nonInternalPathsAreNotFiltered() throws Exception {
        InternalServiceTokenFilter filter = new InternalServiceTokenFilter(TOKEN);
        MockHttpServletRequest request = request("/api/v1/auth/sign-in");
        MockHttpServletResponse response = new MockHttpServletResponse();

        assertTrue(chainInvoked(filter, request, response));
    }

    @Test
    void encodedOrDuplicatedSeparatorsCannotBypassTheTokenCheck() throws Exception {
        InternalServiceTokenFilter filter = new InternalServiceTokenFilter(TOKEN);
        for (String path : new String[]{
                "/internal//v1/credentials/provision",
                "/internal%2Fv1/credentials/provision",
                "/internal%2fv1/credentials/provision",
                "/internal%5Cv1/credentials/provision",
                "/internal%2E%2E/internal/v1/credentials/provision"}) {
            MockHttpServletRequest request = request(path);
            MockHttpServletResponse response = new MockHttpServletResponse();

            assertFalse(chainInvoked(filter, request, response), "path must be gated: " + path);
            assertEquals(401, response.getStatus(), "path must be gated: " + path);
        }
    }

    @Test
    void gatesWhenTheContainerServletPathIsInternalButTheRawUriLooksPublic() throws Exception {
        InternalServiceTokenFilter filter = new InternalServiceTokenFilter(TOKEN);
        MockHttpServletRequest request = request("/api/v1/public");
        request.setServletPath("/internal/v1/credentials/provision");
        MockHttpServletResponse response = new MockHttpServletResponse();

        assertFalse(chainInvoked(filter, request, response));
        assertEquals(401, response.getStatus());
    }

    @Test
    void gatesTheBareInternalPrefixWithoutATrailingSeparator() throws Exception {
        InternalServiceTokenFilter filter = new InternalServiceTokenFilter(TOKEN);
        MockHttpServletResponse response = new MockHttpServletResponse();

        assertFalse(chainInvoked(filter, request("/internal"), response));
        assertEquals(401, response.getStatus());
    }

    @Test
    void aRequestWithoutAUriIsNotTreatedAsInternal() throws Exception {
        InternalServiceTokenFilter filter = new InternalServiceTokenFilter(TOKEN);
        HttpServletRequest request = mock(HttpServletRequest.class);
        when(request.getServletPath()).thenReturn("");
        when(request.getRequestURI()).thenReturn(null);
        MockFilterChain chain = new MockFilterChain();

        filter.doFilter(request, new MockHttpServletResponse(), chain);

        assertTrue(chain.getRequest() != null);
    }

    @Test
    void denialIsNonDisclosingAndCarriesACorrelationId() throws Exception {
        InternalServiceTokenFilter filter = new InternalServiceTokenFilter(TOKEN);
        MockHttpServletRequest request = request("/internal/v1/credentials/provision");
        request.addHeader("X-Correlation-ID", "corr-123");
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(request, response, new MockFilterChain());

        assertEquals("corr-123", response.getHeader("X-Correlation-ID"));
        String body = response.getContentAsString();
        assertFalse(body.contains(TOKEN), "denial must never echo the expected token");
        assertEquals("Authentication required", new tools.jackson.databind.ObjectMapper()
                .readTree(body).path("message").asText());
    }

    @Test
    void aNullConfiguredTokenFailsClosed() throws Exception {
        InternalServiceTokenFilter filter = new InternalServiceTokenFilter(null);
        MockHttpServletRequest request = request("/internal/v1/credentials/provision");
        request.addHeader(InternalServiceTokenFilter.HEADER, "anything");
        MockHttpServletResponse response = new MockHttpServletResponse();

        assertFalse(chainInvoked(filter, request, response));
        assertEquals(401, response.getStatus());
    }

    @Test
    void denialFallsBackToMdcAndThenGeneratesACorrelationId() throws Exception {
        InternalServiceTokenFilter filter = new InternalServiceTokenFilter(TOKEN);

        MDC.put("correlationId", "corr-mdc");
        try {
            MockHttpServletResponse fromMdc = new MockHttpServletResponse();
            filter.doFilter(request("/internal/v1/credentials/provision"), fromMdc,
                    new MockFilterChain());
            assertEquals("corr-mdc", fromMdc.getHeader("X-Correlation-ID"));
        } finally {
            MDC.remove("correlationId");
        }

        MockHttpServletResponse generated = new MockHttpServletResponse();
        filter.doFilter(request("/internal/v1/credentials/provision"), generated,
                new MockFilterChain());
        assertNotNull(generated.getHeader("X-Correlation-ID"));
        assertTrue(generated.getHeader("X-Correlation-ID").length() >= 32);

        MDC.put("correlationId", "corr-mdc");
        try {
            MockHttpServletRequest blankHeaderRequest = request("/internal/v1/credentials/provision");
            blankHeaderRequest.addHeader("X-Correlation-ID", "   ");
            MockHttpServletResponse blankHeader = new MockHttpServletResponse();
            filter.doFilter(blankHeaderRequest, blankHeader, new MockFilterChain());
            assertEquals("corr-mdc", blankHeader.getHeader("X-Correlation-ID"));
        } finally {
            MDC.remove("correlationId");
        }

        MDC.put("correlationId", "   ");
        try {
            MockHttpServletResponse blankMdc = new MockHttpServletResponse();
            filter.doFilter(request("/internal/v1/credentials/provision"), blankMdc,
                    new MockFilterChain());
            assertTrue(blankMdc.getHeader("X-Correlation-ID").length() >= 32);
        } finally {
            MDC.remove("correlationId");
        }
    }
}
