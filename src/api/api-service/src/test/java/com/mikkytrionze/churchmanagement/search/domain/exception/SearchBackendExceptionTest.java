package com.mikkytrionze.churchmanagement.search.domain.exception;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

/** Typed backend failure classification used by the circuit breaker. */
class SearchBackendExceptionTest {

    @Test
    void exposesKindStatusAndMessageWithAndWithoutACause() {
        SearchBackendException client = new SearchBackendException(
                SearchBackendException.Kind.CLIENT_ERROR, 400, "bad request");

        assertThat(client.kind()).isEqualTo(SearchBackendException.Kind.CLIENT_ERROR);
        assertThat(client.status()).isEqualTo(400);
        assertThat(client).hasMessage("bad request").hasNoCause();
        assertThat(client.isClientError()).isTrue();

        IllegalStateException cause = new IllegalStateException("root");
        SearchBackendException server = new SearchBackendException(
                SearchBackendException.Kind.SERVER_ERROR, 503, "unavailable", cause);

        assertThat(server.kind()).isEqualTo(SearchBackendException.Kind.SERVER_ERROR);
        assertThat(server.status()).isEqualTo(503);
        assertThat(server).hasMessage("unavailable").hasCause(cause);
        assertThat(server.isClientError()).isFalse();
    }
}
