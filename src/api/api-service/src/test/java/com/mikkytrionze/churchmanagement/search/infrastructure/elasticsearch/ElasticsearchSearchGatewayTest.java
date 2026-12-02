package com.mikkytrionze.churchmanagement.search.infrastructure.elasticsearch;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import co.elastic.clients.transport.rest5_client.low_level.Request;
import co.elastic.clients.transport.rest5_client.low_level.Response;
import co.elastic.clients.transport.rest5_client.low_level.Rest5Client;
import com.mikkytrionze.churchmanagement.search.domain.exception.SearchBackendException;
import com.mikkytrionze.churchmanagement.search.domain.model.SearchDocument;
import com.mikkytrionze.churchmanagement.search.domain.model.SearchEntityType;
import com.mikkytrionze.churchmanagement.search.domain.model.SearchGroup;
import com.mikkytrionze.churchmanagement.search.domain.model.SearchQuery;
import com.mikkytrionze.churchmanagement.search.infrastructure.config.SearchProperties;
import java.io.IOException;
import java.util.Map;
import java.util.Set;
import org.apache.hc.core5.http.io.entity.StringEntity;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.test.util.ReflectionTestUtils;

/** T053 - Elasticsearch adapter request/response and failure semantics. */
class ElasticsearchSearchGatewayTest {

    private Rest5Client client;
    private SearchProperties properties;
    private ElasticsearchSearchGateway gateway;

    @BeforeEach
    void setUp() {
        client = mock(Rest5Client.class);
        properties = new SearchProperties();
        properties.getIndex().setPrefix("test");
        properties.getElasticsearch().setRefreshWaitTimeoutMs(1500);
        gateway = new ElasticsearchSearchGateway(client, properties,
                new ChurchSearchQueryBuilder(), new MemberSearchQueryBuilder());
        ReflectionTestUtils.setField(gateway, "objectMapper",
                new com.fasterxml.jackson.databind.ObjectMapper().findAndRegisterModules());
    }

    private SearchQuery query(int limit, int page) {
        return new SearchQuery("grace", "grace", "grace",
                Set.of(SearchEntityType.CHURCH, SearchEntityType.MEMBER), limit, page, false);
    }

    private Response response(int status, String body) {
        Response response = mock(Response.class);
        when(response.getStatusCode()).thenReturn(status);
        if (body != null) {
            when(response.getEntity()).thenReturn(new StringEntity(body));
        }
        return response;
    }

    private void stub(int status, String body) throws IOException {
        Response response = response(status, body);
        when(client.performRequest(any(Request.class))).thenReturn(response);
    }

    @Test
    void searchParsesHitsAndTracksMorePages() throws IOException {
        stub(200, """
                {"hits":{"total":{"value":12},"hits":[{"_id":"10"},{"_id":"11"},{"_id":"not-a-number"}]}}
                """);

        SearchGroup group = gateway.searchType(query(2, 0), SearchEntityType.CHURCH, Set.of(1L), false);

        assertThat(group.total()).isEqualTo(12);
        assertThat(group.hasMore()).isTrue();
        assertThat(group.results()).extracting(result -> result.id()).containsExactly(10L, 11L);
        assertThat(group.results().get(0).title()).isNull();

        ArgumentCaptor<Request> request = ArgumentCaptor.forClass(Request.class);
        verify(client).performRequest(request.capture());
        assertThat(request.getValue().getEndpoint()).isEqualTo("/test-churches-search/_search");
        assertThat(request.getValue().getMethod()).isEqualTo("POST");
    }

    @Test
    void memberSearchUsesTheMemberAlias() throws IOException {
        stub(200,
                "{\"hits\":{\"total\":{\"value\":0},\"hits\":[]}}");

        SearchGroup group = gateway.searchType(query(5, 1), SearchEntityType.MEMBER, Set.of(), true);

        assertThat(group.label()).isEqualTo("People");
        assertThat(group.results()).isEmpty();

        ArgumentCaptor<Request> request = ArgumentCaptor.forClass(Request.class);
        verify(client).performRequest(request.capture());
        assertThat(request.getValue().getEndpoint()).isEqualTo("/test-members-search/_search");
    }

    @Test
    void nonSuccessSearchStatusFails() throws IOException {
        stub(503, "{}");

        assertThatThrownBy(() -> gateway.searchType(query(5, 0), SearchEntityType.CHURCH, Set.of(), true))
                .isInstanceOf(SearchBackendException.class)
                .hasMessageContaining("503");
    }

    @Test
    void ioFailureOnSearchIsWrapped() throws IOException {
        when(client.performRequest(any(Request.class))).thenThrow(new IOException("boom"));

        assertThatThrownBy(() -> gateway.searchType(query(5, 0), SearchEntityType.CHURCH, Set.of(), true))
                .isInstanceOf(SearchBackendException.class)
                .hasMessageContaining("Elasticsearch search failed");
    }

    @Test
    void upsertSendsExternalVersionAndTreatsConflictAsStaleNoOp() throws IOException {
        stub(409, null);

        gateway.upsert(new SearchDocument(SearchEntityType.CHURCH, 7L, Map.of("name", "GRACE"), 42L));

        ArgumentCaptor<Request> request = ArgumentCaptor.forClass(Request.class);
        verify(client).performRequest(request.capture());
        assertThat(request.getValue().getEndpoint())
                .contains("/test-churches-write/_doc/7")
                .contains("version=42")
                .contains("version_type=external_gte")
                .contains("refresh=wait_for")
                .contains("timeout=1500ms");
    }

    @Test
    void upsertFailureAndIOExceptionAreWrapped() throws IOException {
        stub(500, null);
        assertThatThrownBy(() -> gateway.upsert(new SearchDocument(SearchEntityType.CHURCH, 7L, Map.of(), 1L)))
                .isInstanceOf(SearchBackendException.class)
                .hasMessageContaining("500");

        when(client.performRequest(any(Request.class))).thenThrow(new IOException("boom"));
        assertThatThrownBy(() -> gateway.upsert(new SearchDocument(SearchEntityType.CHURCH, 7L, Map.of(), 1L)))
                .isInstanceOf(SearchBackendException.class)
                .hasMessageContaining("upsert failed");
    }

    @Test
    void forceDeleteToleratesAMissingStaleDocument() throws IOException {
        Response conflict = mock(Response.class);
        when(conflict.getStatusCode()).thenReturn(409);
        Response missing = mock(Response.class);
        when(missing.getStatusCode()).thenReturn(404);
        when(client.performRequest(any(Request.class))).thenReturn(conflict, missing);

        gateway.delete(SearchEntityType.CHURCH, 4L, 1L);

        verify(client, org.mockito.Mockito.times(2)).performRequest(any(Request.class));
    }

    @Test
    void forceDeleteFailureIsSurfaced() throws IOException {
        Response conflict = mock(Response.class);
        when(conflict.getStatusCode()).thenReturn(409);
        Response broken = mock(Response.class);
        when(broken.getStatusCode()).thenReturn(500);
        when(client.performRequest(any(Request.class))).thenReturn(conflict, broken);

        assertThatThrownBy(() -> gateway.delete(SearchEntityType.CHURCH, 5L, 1L))
                .isInstanceOf(SearchBackendException.class)
                .hasMessageContaining("force delete failed");
    }

    @Test
    void clientErrorDeleteIsNotClassifiedAsAServerOutage() throws IOException {
        stub(400, null);

        assertThatThrownBy(() -> gateway.delete(SearchEntityType.CHURCH, 6L, 1L))
                .isInstanceOf(SearchBackendException.class)
                .satisfies(exception -> assertThat(((SearchBackendException) exception).kind())
                        .isEqualTo(SearchBackendException.Kind.CLIENT_ERROR));
    }

    @Test
    void deleteTreatsNotFoundAsIdempotentAndWrapsFailures() throws IOException {
        stub(404, null);
        gateway.delete(SearchEntityType.MEMBER, 3L, 9L);

        stub(500, null);
        assertThatThrownBy(() -> gateway.delete(SearchEntityType.MEMBER, 3L, 9L))
                .isInstanceOf(SearchBackendException.class)
                .hasMessageContaining("delete failed");

        when(client.performRequest(any(Request.class))).thenThrow(new IOException("boom"));
        assertThatThrownBy(() -> gateway.delete(SearchEntityType.MEMBER, 3L, 9L))
                .isInstanceOf(SearchBackendException.class)
                .hasMessageContaining("delete failed");
    }

    @Test
    void deleteOnVersionConflictForcesRemovalOfTheStaleDocument() throws IOException {
        Response conflict = mock(Response.class);
        when(conflict.getStatusCode()).thenReturn(409);
        Response deleted = mock(Response.class);
        when(deleted.getStatusCode()).thenReturn(200);
        when(client.performRequest(any(Request.class))).thenReturn(conflict, deleted);

        gateway.delete(SearchEntityType.CHURCH, 3L, 9L);

        ArgumentCaptor<Request> requests = ArgumentCaptor.forClass(Request.class);
        verify(client, org.mockito.Mockito.times(2)).performRequest(requests.capture());
        assertThat(requests.getAllValues().get(1).getEndpoint())
                .contains("/test-churches-write/_doc/3")
                .doesNotContain("version=");
    }

    @Test
    void availabilityUsesTheClusterHealthProbe() throws IOException {
        stub(200, null);
        assertThat(gateway.isAvailable()).isTrue();

        stub(503, null);
        assertThat(gateway.isAvailable()).isFalse();

        when(client.performRequest(any(Request.class))).thenThrow(new IOException("boom"));
        assertThat(gateway.isAvailable()).isFalse();
    }
}
