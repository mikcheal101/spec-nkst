package com.mikkytrionze.auth.security;

import com.mikkytrionze.auth.user.infrastructure.security.InternalServiceTokenFilter;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

/**
 * Branch-gap cover for {@link InternalServiceTokenFilter}: encoded separators or a malformed
 * escape in an otherwise public-looking URI must fail closed instead of bypassing the gate.
 */
class InternalServiceTokenFilterBranchCoverageGapTest {

    private static final String TOKEN = "internal-token-at-least-32-characters-long";

    private static int statusAfterFilter(String uri) throws Exception {
        InternalServiceTokenFilter filter = new InternalServiceTokenFilter(TOKEN);
        MockHttpServletRequest request = new MockHttpServletRequest("POST", uri);
        MockHttpServletResponse response = new MockHttpServletResponse();
        MockFilterChain chain = new MockFilterChain();

        filter.doFilter(request, response, chain);

        assertNull(chain.getRequest(), "gated request must not reach the chain: " + uri);
        return response.getStatus();
    }

    @Test
    void publicUriWithAnEncodedSlashIsGated() throws Exception {
        assertEquals(401, statusAfterFilter("/api%2Fv1/public"));
    }

    @Test
    void publicUriWithAnEncodedBackslashIsGated() throws Exception {
        assertEquals(401, statusAfterFilter("/api%5Cv1/public"));
    }

    @Test
    void publicUriWithAnEncodedDotIsGated() throws Exception {
        assertEquals(401, statusAfterFilter("/api/v1%2Epublic"));
    }

    @Test
    void malformedEscapeSequenceIsGatedFailClosed() throws Exception {
        assertEquals(401, statusAfterFilter("/api/v1/%"));
    }
}
