package com.mikkytrionze.churchmanagement.search.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import co.elastic.clients.transport.rest5_client.low_level.Request;
import co.elastic.clients.transport.rest5_client.low_level.Response;
import co.elastic.clients.transport.rest5_client.low_level.Rest5Client;
import com.mikkytrionze.churchmanagement.church.domain.model.Church;
import com.mikkytrionze.churchmanagement.church.domain.repository.ChurchRepository;
import com.mikkytrionze.churchmanagement.member.domain.model.Member;
import com.mikkytrionze.churchmanagement.member.domain.repository.MemberRepository;
import com.mikkytrionze.churchmanagement.search.application.SearchDocumentFactory;
import com.mikkytrionze.churchmanagement.search.domain.model.SearchEntityType;
import com.mikkytrionze.churchmanagement.search.infrastructure.config.SearchProperties;
import com.mikkytrionze.churchmanagement.search.infrastructure.observability.SearchMetrics;
import java.io.IOException;
import java.util.List;
import org.apache.hc.core5.http.io.entity.StringEntity;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.PageRequest;

/** T066/T067 - versioned reindex, dry-run, count verification, and alias swap. */
class SearchReindexServiceTest {

    private Rest5Client client;
    private SearchProperties properties;
    private ChurchRepository churchRepository;
    private MemberRepository memberRepository;
    private SearchReindexService service;

    @BeforeEach
    void setUp() {
        client = mock(Rest5Client.class);
        properties = new SearchProperties();
        properties.getIndex().setPrefix("test");
        churchRepository = mock(ChurchRepository.class);
        memberRepository = mock(MemberRepository.class);
        service = new SearchReindexService(client, properties, churchRepository, memberRepository,
                new SearchDocumentFactory(), mock(com.mikkytrionze.churchmanagement.search.application.SearchRoleFacetResolver.class),
                mock(SearchMetrics.class),
                mock(com.mikkytrionze.churchmanagement.search.infrastructure.persistence.SearchIndexOutboxRepository.class),
                mock(org.springframework.beans.factory.ObjectProvider.class));
    }

    private Response response(int status, String body) {
        Response response = mock(Response.class);
        when(response.getStatusCode()).thenReturn(status);
        if (body != null) {
            when(response.getEntity()).thenReturn(new StringEntity(body));
        }
        return response;
    }

    private void stubChurchIndex() throws IOException {
        Church church = Church.builder().id(1L).name("GRACE").address("1 Way")
                .status("ACTIVE").churchType("PARENT").build();
        when(churchRepository.findByIdGreaterThanOrderByIdAsc(anyLong(), any(PageRequest.class)))
                .thenReturn(List.of(church));
        when(churchRepository.countByDeletedFalse()).thenReturn(1L);
        Response notFound = response(404, null);
        Response bulkOk = response(200, "{\"errors\":false}");
        Response ok = response(200, null);
        when(client.performRequest(any(Request.class))).thenAnswer(invocation -> {
            Request request = invocation.getArgument(0);
            if ("HEAD".equals(request.getMethod())) {
                return notFound;
            }
            if ("/_bulk".equals(request.getEndpoint())) {
                return bulkOk;
            }
            return ok;
        });
    }

    @Test
    void dryRunBuildsTheIndexWithoutSwappingAliases() throws IOException {
        stubChurchIndex();

        var result = service.reindex(List.of(SearchEntityType.CHURCH), true);

        assertThat(result.completed()).isTrue();
        assertThat(result.dryRun()).isTrue();
        assertThat(result.types()).containsExactly("CHURCH");
        assertThat(result.completedAt()).isNotNull();
        verify(client, never()).performRequest(org.mockito.ArgumentMatchers.argThat(
                request -> "_aliases".equals(request.getEndpoint())));
    }

    @Test
    void normalRunSwapsTheAliases() throws IOException {
        stubChurchIndex();

        var result = service.reindex(List.of(SearchEntityType.CHURCH), false);

        assertThat(result.dryRun()).isFalse();
        org.mockito.ArgumentCaptor<Request> requests = org.mockito.ArgumentCaptor.forClass(Request.class);
        verify(client, org.mockito.Mockito.atLeastOnce()).performRequest(requests.capture());
        assertThat(requests.getAllValues()).anySatisfy(request -> {
            assertThat(request.getEndpoint()).isEqualTo("/_aliases");
            // ES rejects a remove action without an index; the atomic swap must
            // detach both aliases with a wildcard and mark the write alias.
            assertThat(entityText(request))
                    .contains("\"remove\":{\"index\":\"*\",\"alias\":\"test-churches-search\"}")
                    .contains("\"remove\":{\"index\":\"*\",\"alias\":\"test-churches-write\"}")
                    .contains("\"is_write_index\":true");
        });
    }

    private String entityText(Request request) {
        try {
            var entity = request.getEntity();
            return entity == null ? "" : new String(entity.getContent().readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
        } catch (IOException exception) {
            throw new IllegalStateException(exception);
        }
    }

    @Test
    void repeatReindexAllocatesTheNextPhysicalVersion() throws IOException {
        Church church = Church.builder().id(1L).name("GRACE").address("1 Way")
                .status("ACTIVE").churchType("PARENT").build();
        when(churchRepository.findByIdGreaterThanOrderByIdAsc(anyLong(), any(PageRequest.class)))
                .thenReturn(List.of(church));
        when(churchRepository.countByDeletedFalse()).thenReturn(1L);
        Response notFound = response(404, null);
        Response cat = response(200, "[{\"index\":\"test-churches-v2\"}]");
        Response bulkOk = response(200, "{\"errors\":false}");
        Response ok = response(200, null);
        when(client.performRequest(any(Request.class))).thenAnswer(invocation -> {
            Request request = invocation.getArgument(0);
            if ("HEAD".equals(request.getMethod())) {
                return notFound;
            }
            if (request.getEndpoint().startsWith("/_cat/indices/")) {
                return cat;
            }
            if ("/_bulk".equals(request.getEndpoint())) {
                return bulkOk;
            }
            return ok;
        });

        service.reindex(List.of(SearchEntityType.CHURCH), false);

        org.mockito.ArgumentCaptor<Request> requests = org.mockito.ArgumentCaptor.forClass(Request.class);
        verify(client, org.mockito.Mockito.atLeastOnce()).performRequest(requests.capture());
        assertThat(requests.getAllValues()).anySatisfy(request -> {
            if ("/_aliases".equals(request.getEndpoint())) {
                assertThat(entityText(request)).contains("test-churches-v3");
            }
        });
    }

    @Test
    void countMismatchAbortsTheReindex() throws IOException {
        stubChurchIndex();
        when(churchRepository.countByDeletedFalse()).thenReturn(2L);

        assertThatThrownBy(() -> service.reindex(List.of(SearchEntityType.CHURCH), true))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("count mismatch");
    }

    @Test
    void bulkItemErrorsAbortTheReindex() throws IOException {
        stubChurchIndex();
        Response notFound = response(404, null);
        Response bulkError = response(200, "{\"errors\":true}");
        Response ok = response(200, null);
        when(client.performRequest(any(Request.class))).thenAnswer(invocation -> {
            Request request = invocation.getArgument(0);
            if ("HEAD".equals(request.getMethod())) {
                return notFound;
            }
            if ("/_bulk".equals(request.getEndpoint())) {
                return bulkError;
            }
            return ok;
        });

        assertThatThrownBy(() -> service.reindex(List.of(SearchEntityType.CHURCH), true))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("Reindex failed");
    }

    @Test
    void memberReindexUsesTheMemberRepository() throws IOException {
        when(memberRepository.findByIdGreaterThanOrderByIdAsc(anyLong(), any(PageRequest.class)))
                .thenReturn(List.of(Member.builder().id(2L).firstName("Ada").build()));
        when(memberRepository.count()).thenReturn(1L);
        Response notFound = response(404, null);
        Response bulkOk = response(200, "{\"errors\":false}");
        Response ok = response(200, null);
        when(client.performRequest(any(Request.class))).thenAnswer(invocation -> {
            Request request = invocation.getArgument(0);
            if ("HEAD".equals(request.getMethod())) {
                return notFound;
            }
            if ("/_bulk".equals(request.getEndpoint())) {
                return bulkOk;
            }
            return ok;
        });

        var result = service.reindex(List.of(SearchEntityType.MEMBER), true);

        assertThat(result.types()).containsExactly("MEMBER");
        verify(memberRepository).findByIdGreaterThanOrderByIdAsc(anyLong(), any(PageRequest.class));
    }

    @Test
    void missingTypesDefaultToAllRegisteredTypes() throws IOException {
        Church church = Church.builder().id(1L).name("GRACE").build();
        Member member = Member.builder().id(2L).firstName("Ada").build();
        when(churchRepository.findByIdGreaterThanOrderByIdAsc(anyLong(), any(PageRequest.class)))
                .thenReturn(List.of(church));
        when(memberRepository.findByIdGreaterThanOrderByIdAsc(anyLong(), any(PageRequest.class)))
                .thenReturn(List.of(member));
        when(churchRepository.countByDeletedFalse()).thenReturn(1L);
        when(memberRepository.count()).thenReturn(1L);
        Response notFound = response(404, null);
        Response bulkOk = response(200, "{\"errors\":false}");
        Response ok = response(200, null);
        when(client.performRequest(any(Request.class))).thenAnswer(invocation -> {
            Request request = invocation.getArgument(0);
            if ("HEAD".equals(request.getMethod())) {
                return notFound;
            }
            if ("/_bulk".equals(request.getEndpoint())) {
                return bulkOk;
            }
            return ok;
        });

        var result = service.reindex(null, true);

        assertThat(result.types()).containsExactly("CHURCH", "MEMBER");
    }

    @Test
    void ioFailureIsWrappedAndRunningFlagIsReset() throws IOException {
        stubChurchIndex();
        when(client.performRequest(any(Request.class))).thenThrow(new IOException("down"));

        assertThatThrownBy(() -> service.reindex(List.of(SearchEntityType.CHURCH), true))
                .isInstanceOf(IllegalStateException.class);
        assertThat(service.isRunning()).isFalse();
    }

    @Test
    void concurrentReindexIsRejected() {
        org.springframework.test.util.ReflectionTestUtils.setField(service, "running",
                new java.util.concurrent.atomic.AtomicBoolean(true));

        assertThatThrownBy(() -> service.reindex(List.of(SearchEntityType.CHURCH), true))
                .isInstanceOf(com.mikkytrionze.churchmanagement.search.domain.exception.SearchException.class)
                .hasMessageContaining("already running");
    }
}
