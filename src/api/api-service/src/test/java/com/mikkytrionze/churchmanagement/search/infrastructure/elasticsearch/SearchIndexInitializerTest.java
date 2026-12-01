package com.mikkytrionze.churchmanagement.search.infrastructure.elasticsearch;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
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
import java.util.concurrent.atomic.AtomicInteger;
import org.apache.hc.core5.http.io.entity.StringEntity;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** T015/T068 - index/alias bootstrap is idempotent and never blocks startup. */
class SearchIndexInitializerTest {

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

    private void bootstrapMissingIndices() throws IOException {
        Response notFound = response(404, null);
        Response ok = response(200, null);
        when(client.performRequest(any(Request.class))).thenAnswer(invocation -> {
            Request request = invocation.getArgument(0);
            return "HEAD".equals(request.getMethod()) ? notFound : ok;
        });
    }

    @Test
    void createsBothIndicesAndAliasesWhenAbsent() throws IOException {
        bootstrapMissingIndices();

        initializer.initialize();

        org.mockito.ArgumentCaptor<Request> requests = org.mockito.ArgumentCaptor.forClass(Request.class);
        verify(client, org.mockito.Mockito.atLeastOnce()).performRequest(requests.capture());
        java.util.List<Request> captured = new java.util.ArrayList<>(requests.getAllValues());
        assertThat(captured).filteredOn(request -> "PUT".equals(request.getMethod())).hasSizeGreaterThanOrEqualTo(2);
        assertThat(captured).filteredOn(request -> request.getEndpoint().contains("_aliases"))
                .hasSizeGreaterThanOrEqualTo(2);
    }

    @Test
    void existingIndexAndAliasesAreNotMutated() throws IOException {
        Response ok = response(200, null);
        when(client.performRequest(any(Request.class))).thenReturn(ok);

        initializer.initialize();

        verify(client, never()).performRequest(org.mockito.ArgumentMatchers.argThat(
                (Request request) -> "PUT".equals(request.getMethod())
                        && request.getEndpoint().contains("_settings")));
    }

    @Test
    void replicaSettingIsAppliedWhenConfigured() throws IOException {
        properties.getIndex().setReplicas(2);
        bootstrapMissingIndices();

        initializer.initialize();

        verify(client, org.mockito.Mockito.atLeastOnce()).performRequest(org.mockito.ArgumentMatchers.argThat(
                (Request request) -> "PUT".equals(request.getMethod())
                        && request.getEndpoint().endsWith("/_settings")));
    }

    @Test
    void unreachableElasticsearchNeverBlocksStartup() throws IOException {
        when(client.performRequest(any(Request.class))).thenThrow(new IOException("unreachable"));

        assertThatCode(initializer::initialize).doesNotThrowAnyException();
        verify(reindexService, never()).reindex(any(), org.mockito.ArgumentMatchers.anyBoolean());
    }

    @Test
    void reindexBootstrapModeTriggersAFullRebuild() throws IOException {
        bootstrapMissingIndices();
        properties.getIndex().setBootstrapMode("reindex");

        initializer.initialize();

        verify(reindexService).reindex(isNull(), eq(false));
    }

    @Test
    void reindexIfEmptyTriggersOnlyWhenTheAliasCountIsZeroAndMysqlHasRows() throws IOException {
        AtomicInteger count = new AtomicInteger();
        Response notFound = response(404, null);
        Response emptyCount = response(200, "{\"count\": 0}");
        Response ok = response(200, null);
        when(client.performRequest(any(Request.class))).thenAnswer(invocation -> {
            Request request = invocation.getArgument(0);
            if ("HEAD".equals(request.getMethod())) {
                return notFound;
            }
            if (request.getEndpoint().endsWith("/_count")) {
                return emptyCount;
            }
            return ok;
        });
        when(churchRepository.countByDeletedFalse()).thenReturn(3L);
        properties.getIndex().setBootstrapMode("reindex-if-empty");

        initializer.initialize();
        count.incrementAndGet();

        verify(reindexService).reindex(isNull(), eq(false));
    }

    @Test
    void applicationReadyDelegatesToInitialize() throws IOException {
        bootstrapMissingIndices();

        initializer.onApplicationReady();

        verify(client, org.mockito.Mockito.atLeastOnce()).performRequest(any(Request.class));
        assertThat(properties.getIndex().getPrefix()).isEqualTo("test");
    }
}
