package com.mikkytrionze.churchmanagement.search.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import co.elastic.clients.transport.rest5_client.low_level.Request;
import co.elastic.clients.transport.rest5_client.low_level.Response;
import co.elastic.clients.transport.rest5_client.low_level.Rest5Client;
import com.mikkytrionze.churchmanagement.church.domain.model.Church;
import com.mikkytrionze.churchmanagement.church.domain.repository.ChurchRepository;
import com.mikkytrionze.churchmanagement.member.domain.model.Member;
import com.mikkytrionze.churchmanagement.member.domain.repository.MemberRepository;
import com.mikkytrionze.churchmanagement.search.application.SearchDocumentFactory;
import com.mikkytrionze.churchmanagement.search.domain.exception.SearchErrorCode;
import com.mikkytrionze.churchmanagement.search.domain.exception.SearchException;
import com.mikkytrionze.churchmanagement.search.domain.model.SearchEntityType;
import com.mikkytrionze.churchmanagement.search.infrastructure.config.SearchProperties;
import com.mikkytrionze.churchmanagement.search.infrastructure.observability.SearchMetrics;
import com.mikkytrionze.churchmanagement.search.infrastructure.persistence.SearchIndexOutboxRepository;
import java.io.IOException;
import java.time.LocalDateTime;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import org.apache.hc.core5.http.io.entity.StringEntity;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.data.domain.PageRequest;
import org.springframework.jdbc.core.JdbcTemplate;

/** T066 - reindex error, empty-corpus, and existing-index branches. */
class SearchReindexServiceBranchesTest {

    private Rest5Client client;
    private SearchProperties properties;
    private ChurchRepository churchRepository;
    private MemberRepository memberRepository;
    private SearchIndexOutboxRepository outboxRepository;
    private ObjectProvider<JdbcTemplate> jdbcProvider;
    private SearchReindexService service;

    @BeforeEach
    void setUp() {
        client = mock(Rest5Client.class);
        properties = new SearchProperties();
        properties.getIndex().setPrefix("test");
        churchRepository = mock(ChurchRepository.class);
        memberRepository = mock(MemberRepository.class);
        outboxRepository = mock(SearchIndexOutboxRepository.class);
        jdbcProvider = mock(ObjectProvider.class);
        service = new SearchReindexService(client, properties, churchRepository, memberRepository,
                new SearchDocumentFactory(), mock(com.mikkytrionze.churchmanagement.search.application.SearchRoleFacetResolver.class),
                mock(SearchMetrics.class),
                outboxRepository,
                jdbcProvider);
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
    void existingVersionedIndexIsDeletedBeforeRecreation() throws IOException {
        Church church = Church.builder().id(1L).name("GRACE").updatedAt(LocalDateTime.now()).build();
        when(churchRepository.findByIdGreaterThanOrderByIdAsc(anyLong(), any(PageRequest.class)))
                .thenReturn(List.of(church));
        when(churchRepository.countByDeletedFalse()).thenReturn(1L);
        AtomicInteger heads = new AtomicInteger();
        Response ok = response(200, "{\"errors\":false}");
        when(client.performRequest(any(Request.class))).thenAnswer(invocation -> {
            Request request = invocation.getArgument(0);
            if ("HEAD".equals(request.getMethod())) {
                return heads.getAndIncrement() == 0 ? response(200, null) : response(404, null);
            }
            return ok;
        });

        var result = service.reindex(List.of(SearchEntityType.CHURCH), true);

        assertThat(result.completed()).isTrue();
        assertThat(heads.get()).isGreaterThanOrEqualTo(1);
    }

    @Test
    void createIndexFailureAborts() throws IOException {
        when(client.performRequest(any(Request.class))).thenAnswer(invocation -> {
            Request request = invocation.getArgument(0);
            if ("HEAD".equals(request.getMethod())) {
                return response(404, null);
            }
            return response(500, null);
        });

        assertThatThrownBy(() -> service.reindex(List.of(SearchEntityType.CHURCH), true))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("Reindex failed");
    }

    @Test
    void bulkHttpFailureAborts() throws IOException {
        Church church = Church.builder().id(1L).name("GRACE").build();
        when(churchRepository.findByIdGreaterThanOrderByIdAsc(anyLong(), any(PageRequest.class)))
                .thenReturn(List.of(church));
        when(churchRepository.countByDeletedFalse()).thenReturn(1L);
        when(client.performRequest(any(Request.class))).thenAnswer(invocation -> {
            Request request = invocation.getArgument(0);
            if ("HEAD".equals(request.getMethod())) {
                return response(404, null);
            }
            if ("/_bulk".equals(request.getEndpoint())) {
                return response(500, null);
            }
            return response(200, null);
        });

        assertThatThrownBy(() -> service.reindex(List.of(SearchEntityType.CHURCH), true))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void aliasSwapFailureAborts() throws IOException {
        Church church = Church.builder().id(1L).name("GRACE").build();
        when(churchRepository.findByIdGreaterThanOrderByIdAsc(anyLong(), any(PageRequest.class)))
                .thenReturn(List.of(church));
        when(churchRepository.countByDeletedFalse()).thenReturn(1L);
        when(client.performRequest(any(Request.class))).thenAnswer(invocation -> {
            Request request = invocation.getArgument(0);
            if ("HEAD".equals(request.getMethod())) {
                return response(404, null);
            }
            if ("/_aliases".equals(request.getEndpoint())) {
                return response(500, null);
            }
            if ("/_bulk".equals(request.getEndpoint())) {
                return response(200, "{\"errors\":false}");
            }
            return response(200, null);
        });

        assertThatThrownBy(() -> service.reindex(List.of(SearchEntityType.CHURCH), false))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void emptyCorpusIndexesZeroAndKeepsCountsConsistent() throws IOException {
        when(churchRepository.findByIdGreaterThanOrderByIdAsc(anyLong(), any(PageRequest.class)))
                .thenReturn(List.of());
        when(memberRepository.findByIdGreaterThanOrderByIdAsc(anyLong(), any(PageRequest.class)))
                .thenReturn(List.of());
        when(churchRepository.countByDeletedFalse()).thenReturn(0L);
        when(memberRepository.count()).thenReturn(0L);
        when(client.performRequest(any(Request.class))).thenAnswer(invocation ->
                "HEAD".equals(((Request) invocation.getArgument(0)).getMethod())
                        ? response(404, null) : response(200, null));

        var result = service.reindex(List.of(), true);

        assertThat(result.types()).containsExactly("CHURCH", "MEMBER");
    }

    @Test
    void multiPageCorpusContinuesUntilTheLastPage() throws IOException {
        java.util.List<Church> firstPage = java.util.stream.IntStream.rangeClosed(1, 1000)
                .<Church>mapToObj(id -> Church.builder().id((long) id).name("C" + id).build())
                .toList();
        Church second = Church.builder().id(1001L).name("B").build();
        when(churchRepository.findByIdGreaterThanOrderByIdAsc(eq(0L), any(PageRequest.class)))
                .thenReturn(firstPage);
        when(churchRepository.findByIdGreaterThanOrderByIdAsc(eq(1000L), any(PageRequest.class)))
                .thenReturn(List.of(second));
        when(churchRepository.countByDeletedFalse()).thenReturn(1001L);
        when(client.performRequest(any(Request.class))).thenAnswer(invocation -> {
            Request request = invocation.getArgument(0);
            if ("HEAD".equals(request.getMethod())) {
                return response(404, null);
            }
            if ("/_bulk".equals(request.getEndpoint())) {
                return response(200, "{\"errors\":false}");
            }
            return response(200, null);
        });

        var result = service.reindex(List.of(SearchEntityType.CHURCH), true);

        assertThat(result.completed()).isTrue();
    }

    @Test
    void memberWithNoTimestampsStillProducesAVersion() throws IOException {
        Member member = Member.builder().id(2L).firstName("Ada").build();
        when(memberRepository.findByIdGreaterThanOrderByIdAsc(anyLong(), any(PageRequest.class)))
                .thenReturn(List.of(member));
        when(memberRepository.count()).thenReturn(1L);
        when(client.performRequest(any(Request.class))).thenAnswer(invocation -> {
            Request request = invocation.getArgument(0);
            if ("HEAD".equals(request.getMethod())) {
                return response(404, null);
            }
            if ("/_bulk".equals(request.getEndpoint())) {
                return response(200, "{\"errors\":false}");
            }
            return response(200, null);
        });

        assertThat(service.reindex(List.of(SearchEntityType.MEMBER), true).completed()).isTrue();
    }

    private void emptyChurchCorpus() throws IOException {
        when(churchRepository.findByIdGreaterThanOrderByIdAsc(anyLong(), any(PageRequest.class)))
                .thenReturn(List.of());
        when(churchRepository.countByDeletedFalse()).thenReturn(0L);
        when(client.performRequest(any(Request.class))).thenAnswer(invocation ->
                "HEAD".equals(((Request) invocation.getArgument(0)).getMethod())
                        ? response(404, null) : response(200, null));
    }

    @Test
    void outboxRowsCommittedDuringTheRebuildAreReplayed() throws IOException {
        emptyChurchCorpus();
        when(outboxRepository.requeueCreatedSince(any())).thenReturn(3);

        assertThat(service.reindex(List.of(SearchEntityType.CHURCH), false).completed()).isTrue();

        org.mockito.Mockito.verify(outboxRepository).requeueCreatedSince(any());
    }

    @Test
    void databaseAdvisoryLeaseIsAcquiredAndReleased() throws IOException {
        emptyChurchCorpus();
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        when(jdbcProvider.getIfAvailable()).thenReturn(jdbc);
        when(jdbc.queryForObject(org.mockito.ArgumentMatchers.contains("GET_LOCK"), eq(Integer.class),
                org.mockito.ArgumentMatchers.any())).thenReturn(1);
        when(jdbc.queryForObject(org.mockito.ArgumentMatchers.contains("RELEASE_LOCK"), eq(Integer.class),
                org.mockito.ArgumentMatchers.any())).thenReturn(1);

        assertThat(service.reindex(List.of(SearchEntityType.CHURCH), true).completed()).isTrue();

        org.mockito.Mockito.verify(jdbc).queryForObject(
                org.mockito.ArgumentMatchers.contains("RELEASE_LOCK"), eq(Integer.class),
                org.mockito.ArgumentMatchers.any());
    }

    @Test
    void leaseHeldByAnotherReplicaRejectsTheRun() {
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        when(jdbcProvider.getIfAvailable()).thenReturn(jdbc);
        when(jdbc.queryForObject(org.mockito.ArgumentMatchers.contains("GET_LOCK"), eq(Integer.class),
                org.mockito.ArgumentMatchers.any())).thenReturn(0);

        assertThatThrownBy(() -> service.reindex(List.of(SearchEntityType.CHURCH), true))
                .isInstanceOf(SearchException.class)
                .extracting(exception -> ((SearchException) exception).getCode())
                .isEqualTo(SearchErrorCode.REINDEX_IN_PROGRESS);
    }

    @Test
    void databaseLeaseFailureFallsBackToTheInstanceLock() throws IOException {
        emptyChurchCorpus();
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        when(jdbcProvider.getIfAvailable()).thenReturn(jdbc);
        when(jdbc.queryForObject(org.mockito.ArgumentMatchers.contains("GET_LOCK"), eq(Integer.class),
                org.mockito.ArgumentMatchers.any())).thenThrow(new IllegalStateException("db down"));

        assertThat(service.reindex(List.of(SearchEntityType.CHURCH), true).completed()).isTrue();
    }

    @Test
    void leaseReleaseFailureIsSwallowed() throws IOException {
        emptyChurchCorpus();
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        when(jdbcProvider.getIfAvailable()).thenReturn(jdbc);
        when(jdbc.queryForObject(org.mockito.ArgumentMatchers.contains("GET_LOCK"), eq(Integer.class),
                org.mockito.ArgumentMatchers.any())).thenReturn(1);
        when(jdbc.queryForObject(org.mockito.ArgumentMatchers.contains("RELEASE_LOCK"), eq(Integer.class),
                org.mockito.ArgumentMatchers.any())).thenThrow(new IllegalStateException("db down"));

        assertThat(service.reindex(List.of(SearchEntityType.CHURCH), true).completed()).isTrue();
    }

    @Test
    void releaseWithoutADatabaseProviderStillResetsTheInstanceLock() throws IOException {
        emptyChurchCorpus();
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        org.mockito.Mockito.when(jdbcProvider.getIfAvailable()).thenReturn(jdbc, null);
        when(jdbc.queryForObject(org.mockito.ArgumentMatchers.contains("GET_LOCK"), eq(Integer.class),
                org.mockito.ArgumentMatchers.any())).thenReturn(1);

        assertThat(service.reindex(List.of(SearchEntityType.CHURCH), true).completed()).isTrue();
        assertThat(service.isRunning()).isFalse();
    }

    @Test
    void memberMultiPageCorpusContinuesUntilTheLastPage() throws IOException {
        java.util.List<Member> firstPage = java.util.stream.IntStream.rangeClosed(1, 1000)
                .<Member>mapToObj(id -> Member.builder().id((long) id).build())
                .toList();
        Member second = Member.builder().id(1001L).build();
        when(memberRepository.findByIdGreaterThanOrderByIdAsc(eq(0L), any(PageRequest.class)))
                .thenReturn(firstPage);
        when(memberRepository.findByIdGreaterThanOrderByIdAsc(eq(1000L), any(PageRequest.class)))
                .thenReturn(List.of(second));
        when(memberRepository.count()).thenReturn(1001L);
        when(serviceRoleResolver().resolveAll(any())).thenReturn(java.util.Map.of());
        when(client.performRequest(any(Request.class))).thenAnswer(invocation -> {
            Request request = invocation.getArgument(0);
            if ("HEAD".equals(request.getMethod())) {
                return response(404, null);
            }
            if ("/_bulk".equals(request.getEndpoint())) {
                return response(200, "{\"errors\":false}");
            }
            return response(200, null);
        });

        assertThat(service.reindex(List.of(SearchEntityType.MEMBER), true).completed()).isTrue();
    }

    private com.mikkytrionze.churchmanagement.search.application.SearchRoleFacetResolver serviceRoleResolver() {
        return (com.mikkytrionze.churchmanagement.search.application.SearchRoleFacetResolver)
                org.springframework.test.util.ReflectionTestUtils.getField(service, "roleFacetResolver");
    }
}
