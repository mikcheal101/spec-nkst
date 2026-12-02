package com.mikkytrionze.churchmanagement.search.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.mikkytrionze.churchmanagement.search.application.SearchPermissionResolver;
import com.mikkytrionze.churchmanagement.search.application.SearchQueryNormalizer;
import com.mikkytrionze.churchmanagement.search.application.SearchResponseAssembler;
import com.mikkytrionze.churchmanagement.search.domain.exception.SearchErrorCode;
import com.mikkytrionze.churchmanagement.search.domain.exception.SearchException;
import com.mikkytrionze.churchmanagement.search.domain.model.SearchEntityType;
import com.mikkytrionze.churchmanagement.search.domain.model.SearchGroup;
import com.mikkytrionze.churchmanagement.search.domain.model.SearchQuery;
import com.mikkytrionze.churchmanagement.search.domain.model.SearchResult;
import com.mikkytrionze.churchmanagement.search.infrastructure.fallback.SearchGatewayRouter;
import com.mikkytrionze.churchmanagement.search.infrastructure.observability.SearchMetrics;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/** T058 - orchestration of validation, scoping, backend selection, and assembly. */
@ExtendWith(MockitoExtension.class)
class SearchQueryServiceTest {

    @Mock private SearchPermissionResolver permissionResolver;
    @Mock private SearchGatewayRouter gateway;
    @Mock private SearchResponseAssembler assembler;
    @Mock private SearchMetrics metrics;

    private SearchQueryService service;

    @BeforeEach
    void setUp() {
        service = new SearchQueryService(new SearchQueryNormalizer(), permissionResolver,
                gateway, assembler, metrics);
    }

    private void scope(Set<SearchEntityType> types, Set<Long> ids, boolean unrestricted) {
        when(permissionResolver.resolve(any()))
                .thenReturn(new SearchPermissionResolver.SearchScope(types, ids, unrestricted));
    }

    private SearchGroup group(SearchEntityType type, long total) {
        return new SearchGroup(type, type == SearchEntityType.CHURCH ? "Churches" : "People", total, false,
                total == 0 ? List.of() : List.of(new SearchResult(type, 1L, "Result", null, null,
                        type == SearchEntityType.CHURCH ? "/churches/1" : "/members/1", List.of())));
    }

    @Test
    void elasticsearchResultIsAssembledAndTimed() {
        scope(Set.of(SearchEntityType.CHURCH), Set.of(1L), false);
        when(gateway.searchType(any(), any(), any(), org.mockito.ArgumentMatchers.eq(false)))
                .thenReturn(group(SearchEntityType.CHURCH, 1));
        when(assembler.assemble(any(), any())).thenAnswer(invocation -> invocation.getArgument(1));

        SearchServiceResult result = service.search(" grace ", null, 5, 0, false);

        assertThat(result.backend()).isEqualTo("ELASTICSEARCH");
        assertThat(result.degraded()).isFalse();
        assertThat(result.tookMs()).isGreaterThanOrEqualTo(0);
        assertThat(result.groups()).hasSize(1);
        verify(metrics).recordQueryDuration(any());
    }

    @Test
    void aFailedTypeIsDegradedAndRemainingTypesStillReturn() {
        scope(Set.of(SearchEntityType.CHURCH, SearchEntityType.MEMBER), Set.of(1L), false);
        when(gateway.searchType(any(), org.mockito.ArgumentMatchers.eq(SearchEntityType.CHURCH), any(), anyBoolean()))
                .thenThrow(new IllegalStateException("es down"));
        when(gateway.searchType(any(), org.mockito.ArgumentMatchers.eq(SearchEntityType.MEMBER), any(), anyBoolean()))
                .thenReturn(group(SearchEntityType.MEMBER, 1));
        when(assembler.assemble(any(), any())).thenAnswer(invocation -> invocation.getArgument(1));

        SearchServiceResult result = service.search("grace", null, 5, 0, false);

        assertThat(result.degraded()).isTrue();
        assertThat(result.backend()).isEqualTo("MYSQL_FALLBACK");
        assertThat(result.groups()).hasSize(1);
    }

    @Test
    void routerFallbackBackendIsReportedEvenWithoutAnException() {
        scope(Set.of(SearchEntityType.CHURCH), Set.of(1L), false);
        when(gateway.searchType(any(), any(), any(), anyBoolean())).thenReturn(group(SearchEntityType.CHURCH, 1));
        when(gateway.lastBackend()).thenReturn("MYSQL_FALLBACK");
        when(assembler.assemble(any(), any())).thenAnswer(invocation -> invocation.getArgument(1));

        SearchServiceResult result = service.search("grace", null, 5, 0, false);

        assertThat(result.backend()).isEqualTo("MYSQL_FALLBACK");
        assertThat(result.degraded()).isTrue();
    }

    @Test
    void allTypesFailingReturnsSearchUnavailable() {
        scope(Set.of(SearchEntityType.CHURCH), Set.of(1L), false);
        when(gateway.searchType(any(), any(), any(), anyBoolean())).thenThrow(new IllegalStateException("es down"));

        assertThatThrownBy(() -> service.search("grace", null, 5, 0, false))
                .isInstanceOf(SearchException.class)
                .extracting(exception -> ((SearchException) exception).getCode())
                .isEqualTo(SearchErrorCode.SEARCH_UNAVAILABLE);
    }

    @Test
    void emptyScopeFailsClosedWithoutCallingTheBackend() {
        scope(Set.of(SearchEntityType.CHURCH, SearchEntityType.MEMBER), Set.of(), false);
        when(assembler.assemble(any(), any())).thenAnswer(invocation -> invocation.getArgument(1));

        SearchServiceResult result = service.search("grace", null, 5, 0, false);

        assertThat(result.groups()).hasSize(2).allSatisfy(group -> {
            assertThat(group.total()).isZero();
            assertThat(group.results()).isEmpty();
        });
        verify(gateway, never()).searchType(any(), any(), any(), anyBoolean());
    }

    @Test
    void includeEmptyAddsTypesMissingFromTheResponse() {
        scope(Set.of(SearchEntityType.CHURCH, SearchEntityType.MEMBER), Set.of(1L), false);
        when(gateway.searchType(any(), org.mockito.ArgumentMatchers.eq(SearchEntityType.CHURCH), any(), anyBoolean()))
                .thenReturn(group(SearchEntityType.CHURCH, 1));
        when(gateway.searchType(any(), org.mockito.ArgumentMatchers.eq(SearchEntityType.MEMBER), any(), anyBoolean()))
                .thenThrow(new IllegalStateException("member type unavailable"));
        when(assembler.assemble(any(), any())).thenAnswer(invocation -> invocation.getArgument(1));

        SearchServiceResult result = service.search("grace", null, 5, 0, true);

        assertThat(result.groups()).hasSize(2);
        assertThat(result.groups()).anySatisfy(group -> {
            assertThat(group.type()).isEqualTo(SearchEntityType.MEMBER);
            assertThat(group.results()).isEmpty();
        });
    }

    @Test
    void unrestrictedScopeIsPassedToTheGateway() {
        scope(Set.of(SearchEntityType.CHURCH), Set.of(), true);
        when(gateway.searchType(any(), any(), any(), org.mockito.ArgumentMatchers.eq(true)))
                .thenReturn(group(SearchEntityType.CHURCH, 1));
        when(assembler.assemble(any(), any())).thenAnswer(invocation -> invocation.getArgument(1));

        SearchServiceResult result = service.search("grace", null, 5, 0, false);

        assertThat(result.groups()).hasSize(1);
        verify(gateway).searchType(any(), any(), any(), org.mockito.ArgumentMatchers.eq(true));
    }

    @Test
    void normalizedQueryIsPassedToAssembly() {
        scope(Set.of(SearchEntityType.CHURCH), Set.of(1L), false);
        when(gateway.searchType(any(), any(), any(), anyBoolean())).thenReturn(group(SearchEntityType.CHURCH, 1));
        when(assembler.assemble(any(), any())).thenAnswer(invocation -> invocation.getArgument(1));

        SearchServiceResult result = service.search("  CAFÉ  ", null, 5, 0, false);

        SearchQuery query = result.query();
        assertThat(query.trimmedQuery()).isEqualTo("CAFÉ");
        assertThat(query.normalizedQuery()).isEqualTo("café");
    }
}
