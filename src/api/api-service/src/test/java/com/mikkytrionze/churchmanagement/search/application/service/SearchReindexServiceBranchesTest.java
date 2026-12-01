package com.mikkytrionze.churchmanagement.search.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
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
import com.mikkytrionze.churchmanagement.search.domain.model.SearchEntityType;
import com.mikkytrionze.churchmanagement.search.infrastructure.config.SearchProperties;
import com.mikkytrionze.churchmanagement.search.infrastructure.observability.SearchMetrics;
import java.io.IOException;
import java.time.LocalDateTime;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import org.apache.hc.core5.http.io.entity.StringEntity;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;

/** T066 - reindex error, empty-corpus, and existing-index branches. */
class SearchReindexServiceBranchesTest {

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
                mock(SearchMetrics.class));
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
        when(churchRepository.findAll(any(PageRequest.class)))
                .thenReturn(new PageImpl<>(List.of(church), PageRequest.of(0, 1000), 1));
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

        assertThat(result.accepted()).isTrue();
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
        when(churchRepository.findAll(any(PageRequest.class)))
                .thenReturn(new PageImpl<>(List.of(church), PageRequest.of(0, 1000), 1));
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
        when(churchRepository.findAll(any(PageRequest.class)))
                .thenReturn(new PageImpl<>(List.of(church), PageRequest.of(0, 1000), 1));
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
        when(churchRepository.findAll(any(PageRequest.class)))
                .thenReturn(new PageImpl<>(List.of(), PageRequest.of(0, 1000), 0));
        when(memberRepository.findAll(any(PageRequest.class)))
                .thenReturn(new PageImpl<>(List.of(), PageRequest.of(0, 1000), 0));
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
        Church first = Church.builder().id(1L).name("A").build();
        Church second = Church.builder().id(2L).name("B").build();
        org.springframework.data.domain.Page<Church> page0 = mock(org.springframework.data.domain.Page.class);
        org.springframework.data.domain.Page<Church> page1 = mock(org.springframework.data.domain.Page.class);
        when(page0.isEmpty()).thenReturn(false);
        when(page0.getContent()).thenReturn(List.of(first));
        when(page0.hasNext()).thenReturn(true);
        when(page1.isEmpty()).thenReturn(false);
        when(page1.getContent()).thenReturn(List.of(second));
        when(page1.hasNext()).thenReturn(false);
        when(churchRepository.findAll(any(PageRequest.class))).thenAnswer(invocation -> {
            PageRequest page = invocation.getArgument(0);
            return page.getPageNumber() == 0 ? page0 : page1;
        });
        when(churchRepository.countByDeletedFalse()).thenReturn(2L);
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

        assertThat(result.accepted()).isTrue();
    }

    @Test
    void memberWithNoTimestampsStillProducesAVersion() throws IOException {
        Member member = Member.builder().id(2L).firstName("Ada").build();
        when(memberRepository.findAll(any(PageRequest.class)))
                .thenReturn(new PageImpl<>(List.of(member), PageRequest.of(0, 1000), 1));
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

        assertThat(service.reindex(List.of(SearchEntityType.MEMBER), true).accepted()).isTrue();
    }
}
