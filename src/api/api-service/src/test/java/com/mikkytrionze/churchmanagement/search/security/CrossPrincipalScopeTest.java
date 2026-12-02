package com.mikkytrionze.churchmanagement.search.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.mikkytrionze.churchmanagement.church.domain.model.Church;
import com.mikkytrionze.churchmanagement.church.domain.repository.ChurchRepository;
import com.mikkytrionze.churchmanagement.member.domain.repository.MemberRepository;
import com.mikkytrionze.churchmanagement.search.application.SearchPermissionResolver;
import com.mikkytrionze.churchmanagement.search.application.SearchQueryNormalizer;
import com.mikkytrionze.churchmanagement.search.application.SearchResponseAssembler;
import com.mikkytrionze.churchmanagement.search.application.service.SearchQueryService;
import com.mikkytrionze.churchmanagement.search.application.service.SearchServiceResult;
import com.mikkytrionze.churchmanagement.search.domain.exception.SearchErrorCode;
import com.mikkytrionze.churchmanagement.search.domain.exception.SearchException;
import com.mikkytrionze.churchmanagement.search.domain.model.SearchEntityType;
import com.mikkytrionze.churchmanagement.search.domain.model.SearchGroup;
import com.mikkytrionze.churchmanagement.search.domain.model.SearchResult;
import com.mikkytrionze.churchmanagement.search.infrastructure.fallback.SearchGatewayRouter;
import com.mikkytrionze.churchmanagement.search.infrastructure.observability.SearchMetrics;
import com.mikkytrionze.churchmanagement.shared.security.PermissionEvaluatorService;
import com.mikkytrionze.churchmanagement.shared.security.SecurityUtils;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.AuthorityUtils;
import org.springframework.security.core.context.SecurityContextHolder;

/**
 * T096 - cross-principal negative coverage. Two principals with different church scopes must never
 * observe each other's search results, and a permission change or deleted record must be applied to
 * the next query rather than leaking stale data.
 */
@ExtendWith(MockitoExtension.class)
class CrossPrincipalScopeTest {

    @Mock private SecurityUtils securityUtils;
    @Mock private PermissionEvaluatorService permissionEvaluator;
    @Mock private SearchGatewayRouter gateway;
    @Mock private SearchMetrics metrics;
    @Mock private ChurchRepository churchRepository;
    @Mock private MemberRepository memberRepository;

    private final SearchQueryNormalizer normalizer = new SearchQueryNormalizer();
    private SearchQueryService service;

    @BeforeEach
    void setUp() {
        SearchPermissionResolver resolver = new SearchPermissionResolver(securityUtils, permissionEvaluator);
        SearchResponseAssembler assembler = org.mockito.Mockito.mock(SearchResponseAssembler.class);
        org.mockito.Mockito.lenient().when(assembler.assemble(any(), any()))
                .thenAnswer(invocation -> invocation.getArgument(1));
        service = new SearchQueryService(normalizer, resolver, gateway, assembler, metrics);
        org.mockito.Mockito.lenient().when(permissionEvaluator.has(any(), any(), any())).thenReturn(true);
    }

    @AfterEach
    void clearContext() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void principalAReceivesOnlyItsOwnScopedResultsAndNeverPrincipalsBs() {
        authenticateAs("principal-a");

        when(securityUtils.isSuperAdmin()).thenReturn(false);
        when(securityUtils.getScopedChurchIds()).thenReturn(Set.of(10L));
        when(gateway.searchType(any(), eq(SearchEntityType.CHURCH), any(), anyBoolean()))
                .thenReturn(new SearchGroup(SearchEntityType.CHURCH, "Churches", 1, false,
                        List.of(result(SearchEntityType.CHURCH, 10L, "/churches/10"))));
        when(gateway.searchType(any(), eq(SearchEntityType.MEMBER), any(), anyBoolean()))
                .thenReturn(new SearchGroup(SearchEntityType.MEMBER, "People", 1, false,
                        List.of(result(SearchEntityType.MEMBER, 100L, "/members/100"))));

        SearchServiceResult result = service.search("grace", null, 5, 0, false);

        assertThat(ids(result, SearchEntityType.CHURCH)).containsExactly(10L);
        assertThat(ids(result, SearchEntityType.MEMBER)).containsExactly(100L);

        ArgumentCaptor<java.util.Collection<Long>> scopes = ArgumentCaptor.forClass(java.util.Collection.class);
        verify(gateway, org.mockito.Mockito.atLeast(2))
                .searchType(any(), any(), scopes.capture(), eq(false));
        assertThat(scopes.getAllValues()).allSatisfy(scope -> assertThat(scope).containsExactly(10L));
    }

    @Test
    void principalBReceivesOnlyItsOwnScopedResults() {
        authenticateAs("principal-b");

        when(securityUtils.isSuperAdmin()).thenReturn(false);
        when(securityUtils.getScopedChurchIds()).thenReturn(Set.of(20L, 21L));
        when(gateway.searchType(any(), eq(SearchEntityType.CHURCH), any(), anyBoolean()))
                .thenReturn(new SearchGroup(SearchEntityType.CHURCH, "Churches", 1, false,
                        List.of(result(SearchEntityType.CHURCH, 20L, "/churches/20"))));
        when(gateway.searchType(any(), eq(SearchEntityType.MEMBER), any(), anyBoolean()))
                .thenReturn(new SearchGroup(SearchEntityType.MEMBER, "People", 0, false, List.of()));

        SearchServiceResult result = service.search("grace", null, 5, 0, false);

        assertThat(ids(result, SearchEntityType.CHURCH)).containsExactly(20L);
        assertThat(ids(result, SearchEntityType.MEMBER)).isEmpty();

        ArgumentCaptor<java.util.Collection<Long>> scopes = ArgumentCaptor.forClass(java.util.Collection.class);
        verify(gateway, org.mockito.Mockito.atLeast(1))
                .searchType(any(), any(), scopes.capture(), eq(false));
        assertThat(scopes.getAllValues()).allSatisfy(scope ->
                assertThat(scope).containsExactlyInAnyOrder(20L, 21L).doesNotContain(10L, 100L));
    }

    @Test
    void multiPageScopedSearchStillAppliesTheSameScopeBeforePagination() {
        authenticateAs("principal-a");

        when(securityUtils.isSuperAdmin()).thenReturn(false);
        when(securityUtils.getScopedChurchIds()).thenReturn(Set.of(10L));
        when(gateway.searchType(any(), eq(SearchEntityType.CHURCH), any(), anyBoolean()))
                .thenReturn(new SearchGroup(SearchEntityType.CHURCH, "Churches", 12, true,
                        List.of(result(SearchEntityType.CHURCH, 10L, "/churches/10"))));
        when(gateway.searchType(any(), eq(SearchEntityType.MEMBER), any(), anyBoolean()))
                .thenReturn(new SearchGroup(SearchEntityType.MEMBER, "People", 0, false, List.of()));

        SearchServiceResult result = service.search("grace", null, 5, 2, false);

        assertThat(result.query().page()).isEqualTo(2);
        assertThat(result.query().types()).containsExactlyInAnyOrder(SearchEntityType.CHURCH, SearchEntityType.MEMBER);
        assertThat(normalizer.normalize("grace", null, 5, 2, false).page()).isEqualTo(2);
        ArgumentCaptor<java.util.Collection<Long>> scopes = ArgumentCaptor.forClass(java.util.Collection.class);
        verify(gateway, org.mockito.Mockito.atLeast(1))
                .searchType(any(), any(), scopes.capture(), eq(false));
        assertThat(scopes.getAllValues()).allSatisfy(scope -> assertThat(scope).containsExactly(10L));
    }

    @Test
    void emptyScopeFailsClosedWithoutCallingTheGateway() {
        authenticateAs("principal-without-scope");

        when(securityUtils.isSuperAdmin()).thenReturn(false);
        when(securityUtils.getScopedChurchIds()).thenReturn(Set.of());

        SearchServiceResult result = service.search("grace", null, 5, 0, false);

        assertThat(result.groups()).allSatisfy(group -> {
            assertThat(group.total()).isZero();
            assertThat(group.results()).isEmpty();
        });
        verify(gateway, never()).searchType(any(), any(), any(), anyBoolean());
    }

    @Test
    void revokedPermissionBetweenQueriesIsRejectedOnTheNextQuery() {
        authenticateAs("principal-a");
        when(securityUtils.isSuperAdmin()).thenReturn(false);
        when(securityUtils.getScopedChurchIds()).thenReturn(Set.of(10L));
        when(gateway.searchType(any(), any(), any(), anyBoolean()))
                .thenReturn(new SearchGroup(SearchEntityType.CHURCH, "Churches", 0, false, List.of()));

        assertThat(service.search("grace", null, 5, 0, false).groups()).isNotEmpty();

        when(permissionEvaluator.has(any(), any(), any())).thenReturn(false);

        assertThatThrownBy(() -> service.search("grace", null, 5, 0, false))
                .isInstanceOf(SearchException.class)
                .extracting(exception -> ((SearchException) exception).getCode())
                .isEqualTo(SearchErrorCode.AUTHZ_FORBIDDEN);
    }

    @Test
    void signedOutPrincipalReceivesNoResults() {
        SecurityContextHolder.clearContext();
        when(permissionEvaluator.has(any(), any(), any())).thenReturn(false);

        assertThatThrownBy(() -> service.search("grace", null, 5, 0, false))
                .isInstanceOf(SearchException.class)
                .extracting(exception -> ((SearchException) exception).getCode())
                .isEqualTo(SearchErrorCode.AUTHZ_FORBIDDEN);
        verify(gateway, never()).searchType(any(), any(), any(), anyBoolean());
    }

    @Test
    void aRecordDeletedAfterResultsLoadIsDroppedByTheAssembler() {
        Church deleted = Church.builder().id(10L).name("DELETED").address("1 Gone Way")
                .deleted(true).status("ACTIVE").churchType("PARENT").build();
        when(churchRepository.findAllWithParentByIdIn(List.of(10L))).thenReturn(List.of(deleted));

        SearchResponseAssembler assembler = new SearchResponseAssembler(churchRepository, memberRepository, null);
        SearchGroup raw = new SearchGroup(SearchEntityType.CHURCH, "Churches", 1, false,
                List.of(new SearchResult(SearchEntityType.CHURCH, 10L, null, null, null, null, List.of())));

        List<SearchGroup> assembled = assembler.assemble(
                normalizer.normalize("deleted", null, 5, 0, false), List.of(raw));

        assertThat(assembled).hasSize(1);
        assertThat(assembled.get(0).results()).isEmpty();
        verify(memberRepository, never()).findAllById(any());
    }

    private void authenticateAs(String username) {
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(username, "n/a",
                        AuthorityUtils.createAuthorityList("can_view_church", "can_view_members")));
    }

    private SearchResult result(SearchEntityType type, long id, String target) {
        return new SearchResult(type, id, "Result " + id, "subtitle", null, target, List.of());
    }

    private List<Long> ids(SearchServiceResult result, SearchEntityType type) {
        return result.groups().stream()
                .filter(group -> group.type() == type)
                .flatMap(group -> group.results().stream())
                .map(SearchResult::id)
                .toList();
    }
}
