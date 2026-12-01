package com.mikkytrionze.churchmanagement.search.infrastructure.elasticsearch;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import co.elastic.clients.transport.rest5_client.low_level.Request;
import co.elastic.clients.transport.rest5_client.low_level.Response;
import co.elastic.clients.transport.rest5_client.low_level.Rest5Client;
import com.mikkytrionze.churchmanagement.church.domain.repository.ChurchRepository;
import com.mikkytrionze.churchmanagement.search.application.service.SearchReindexService;
import com.mikkytrionze.churchmanagement.search.infrastructure.config.SearchProperties;
import java.io.IOException;
import org.apache.hc.core5.http.io.entity.StringEntity;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** T015/T068 - alias, bootstrap-mode, and failure branches. */
class SearchIndexInitializerBranchesTest {

    private Rest5Client client;
    private SearchProperties properties;
    private ChurchRepository churchRepository;
    private SearchReindexService reindexService;
    private SearchIndexInitializer initializer;

    @BeforeEach
    void setUp() {
        client = mock(Rest5Client.class);
        properties = new SearchProperties();
        properties.getIndex().setPrefix("test");
        churchRepository = mock(ChurchRepository.class);
        reindexService = mock(SearchReindexService.class);
        initializer = new SearchIndexInitializer(client, properties, churchRepository, reindexService);
    }

    private Response response(int status, String body) {
        Response response = mock(Response.class);
        when(response.getStatusCode()).thenReturn(status);
        if (body != null) {
            when(response.getEntity()).thenReturn(new StringEntity(body));
        }
        return response;
    }

    @Test
    void createIndexFailureIsSwallowed() throws IOException {
        Response notFound = response(404, null);
        Response failure = response(500, null);
        when(client.performRequest(any(Request.class))).thenAnswer(invocation -> {
            Request request = invocation.getArgument(0);
            if ("HEAD".equals(request.getMethod())) {
                return notFound;
            }
            return failure;
        });

        assertThatCode(initializer::initialize).doesNotThrowAnyException();
    }

    @Test
    void oneMissingAliasIsAddedWhileTheExistingOneIsKept() throws IOException {
        Response indexExists = response(200, null);
        Response aliasExists = response(200, null);
        Response aliasMissing = response(404, null);
        Response ok = response(200, null);
        java.util.List<Request> seen = new java.util.ArrayList<>();
        when(client.performRequest(any(Request.class))).thenAnswer(invocation -> {
            Request request = invocation.getArgument(0);
            seen.add(request);
            if ("HEAD".equals(request.getMethod())) {
                if (request.getEndpoint().startsWith("/_alias/")) {
                    return request.getEndpoint().endsWith("-search") ? aliasExists : aliasMissing;
                }
                return indexExists;
            }
            return ok;
        });

        initializer.initialize();

        org.assertj.core.api.Assertions.assertThat(seen)
                .filteredOn(request -> "POST".equals(request.getMethod())
                        && "/_aliases".equals(request.getEndpoint()))
                .isNotEmpty();
    }

    @Test
    void aliasCreationFailureIsSwallowed() throws IOException {
        Response notFound = response(404, null);
        Response ok = response(200, null);
        Response failure = response(500, null);
        when(client.performRequest(any(Request.class))).thenAnswer(invocation -> {
            Request request = invocation.getArgument(0);
            if ("HEAD".equals(request.getMethod())) {
                return notFound;
            }
            if ("/_aliases".equals(request.getEndpoint())) {
                return failure;
            }
            return ok;
        });

        assertThatCode(initializer::initialize).doesNotThrowAnyException();
    }

    @Test
    void nullBootstrapModeDoesNothing() throws IOException {
        Response ok = response(200, null);
        when(client.performRequest(any(Request.class))).thenReturn(ok);
        properties.getIndex().setBootstrapMode(null);

        initializer.initialize();

        verify(reindexService, never()).reindex(any(), org.mockito.ArgumentMatchers.anyBoolean());
    }

    @Test
    void reindexIfEmptySkipsNonZeroCounts() throws IOException {
        Response notFound = response(404, null);
        Response ok = response(200, null);
        Response nonZero = response(200, "{\"count\": 5}");
        when(client.performRequest(any(Request.class))).thenAnswer(invocation -> {
            Request request = invocation.getArgument(0);
            if ("HEAD".equals(request.getMethod())) {
                return notFound;
            }
            if (request.getEndpoint().endsWith("/_count")) {
                return nonZero;
            }
            return ok;
        });
        properties.getIndex().setBootstrapMode("reindex-if-empty");
        when(churchRepository.countByDeletedFalse()).thenReturn(5L);

        initializer.initialize();

        verify(reindexService, never()).reindex(any(), org.mockito.ArgumentMatchers.anyBoolean());
    }

    @Test
    void reindexIfEmptySkipsWhenTheCountCallFailsOrTheAliasIsUnreachable() throws IOException {
        Response notFound = response(404, null);
        Response ok = response(200, null);
        Response failure = response(500, null);
        when(client.performRequest(any(Request.class))).thenAnswer(invocation -> {
            Request request = invocation.getArgument(0);
            if ("HEAD".equals(request.getMethod())) {
                return notFound;
            }
            if (request.getEndpoint().endsWith("/_count")) {
                return failure;
            }
            return ok;
        });
        properties.getIndex().setBootstrapMode("reindex-if-empty");
        when(churchRepository.countByDeletedFalse()).thenReturn(5L);

        initializer.initialize();

        verify(reindexService, never()).reindex(any(), org.mockito.ArgumentMatchers.anyBoolean());
    }

    @Test
    void reindexIfEmptySkipsWhenMysqlIsEmpty() throws IOException {
        Response notFound = response(404, null);
        Response ok = response(200, null);
        Response empty = response(200, "{\"count\": 0}");
        when(client.performRequest(any(Request.class))).thenAnswer(invocation -> {
            Request request = invocation.getArgument(0);
            if ("HEAD".equals(request.getMethod())) {
                return notFound;
            }
            if (request.getEndpoint().endsWith("/_count")) {
                return empty;
            }
            return ok;
        });
        properties.getIndex().setBootstrapMode("reindex-if-empty");
        when(churchRepository.countByDeletedFalse()).thenReturn(0L);

        initializer.initialize();

        verify(reindexService, never()).reindex(any(), org.mockito.ArgumentMatchers.anyBoolean());
    }
}
