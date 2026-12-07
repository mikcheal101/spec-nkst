package com.mikkytrionze.churchmanagement.search.infrastructure.fallback;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.mikkytrionze.churchmanagement.church.domain.model.Church;
import com.mikkytrionze.churchmanagement.church.domain.repository.ChurchRepository;
import com.mikkytrionze.churchmanagement.member.domain.model.Member;
import com.mikkytrionze.churchmanagement.member.domain.repository.MemberRepository;
import com.mikkytrionze.churchmanagement.search.domain.model.SearchDocument;
import com.mikkytrionze.churchmanagement.search.domain.model.SearchEntityType;
import com.mikkytrionze.churchmanagement.search.domain.model.SearchGroup;
import com.mikkytrionze.churchmanagement.search.domain.model.SearchQuery;
import com.mikkytrionze.churchmanagement.search.domain.model.SearchResult;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;

/** T054-T056 - authoritative MySQL fallback and its parameterized queries. */
@ExtendWith(MockitoExtension.class)
class MySqlSearchGatewayTest {

    @Mock private ChurchRepository churchRepository;
    @Mock private MemberRepository memberRepository;
    @Mock private ChurchMySqlSearchQuery churchQuery;
    @Mock private MemberMySqlSearchQuery memberQuery;

    @InjectMocks private MySqlSearchGateway gateway;

    private SearchQuery query(int limit, int page) {
        return new SearchQuery("grace", "grace", "grace",
                Set.of(SearchEntityType.CHURCH, SearchEntityType.MEMBER), limit, page, false);
    }

    @Test
    void churchSearchUsesTheChurchQueryAndComputesHasMore() {
        when(churchQuery.search(any(), any(), eq(false)))
                .thenReturn(new PageImpl<>(List.of(Church.builder().id(1L).name("GRACE").build()),
                        PageRequest.of(0, 5), 12));
        when(churchQuery.results(any())).thenReturn(List.of(new SearchResult(
                SearchEntityType.CHURCH, 1L, "GRACE", null, null, "/churches/1", List.of())));

        SearchGroup group = gateway.searchType(query(5, 0), SearchEntityType.CHURCH, Set.of(1L), false);

        assertThat(group.type()).isEqualTo(SearchEntityType.CHURCH);
        assertThat(group.label()).isEqualTo("Churches");
        assertThat(group.total()).isEqualTo(12);
        assertThat(group.hasMore()).isTrue();
        assertThat(group.results()).hasSize(1);
    }

    @Test
    void memberSearchUsesTheMemberQuery() {
        when(memberQuery.search(any(), any(), eq(true)))
                .thenReturn(new PageImpl<>(List.of(Member.builder().id(2L).build()), PageRequest.of(0, 5), 2));
        when(memberQuery.results(any())).thenReturn(List.of(new SearchResult(
                SearchEntityType.MEMBER, 2L, "Ada", null, null, "/members/2", List.of())));

        SearchGroup group = gateway.searchType(query(5, 0), SearchEntityType.MEMBER, Set.of(), true);

        assertThat(group.label()).isEqualTo("People");
        assertThat(group.hasMore()).isFalse();
    }

    @Test
    void writesAreNoOpsAndTheFallbackIsAlwaysAvailable() {
        gateway.upsert(new SearchDocument(SearchEntityType.CHURCH, 1L, Map.of(), 1L));
        gateway.delete(SearchEntityType.CHURCH, 1L, 1L);

        assertThat(gateway.isAvailable()).isTrue();
    }

    @Test
    void churchQueryAppliesScopeBeforePagination() {
        ChurchMySqlSearchQuery realQuery = new ChurchMySqlSearchQuery(churchRepository);
        when(churchRepository.searchByIdIn(any(), eq("grace"), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(), PageRequest.of(1, 5), 0));

        realQuery.search(query(5, 1), Set.of(1L, 2L), false);

        ArgumentCaptor<Pageable> pageable = ArgumentCaptor.forClass(Pageable.class);
        verify(churchRepository).searchByIdIn(eq(Set.of(1L, 2L)), eq("grace"), pageable.capture());
        assertThat(pageable.getValue().getPageNumber()).isEqualTo(1);
        assertThat(pageable.getValue().getPageSize()).isEqualTo(5);
        assertThat(pageable.getValue().getSort().getOrderFor("name")).isNotNull();
    }

    @Test
    void unrestrictedChurchQueryUsesSearchAll() {
        ChurchMySqlSearchQuery realQuery = new ChurchMySqlSearchQuery(churchRepository);
        when(churchRepository.searchAll(eq("grace"), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(), PageRequest.of(0, 5), 0));

        realQuery.search(query(5, 0), Set.of(), true);

        verify(churchRepository).searchAll(eq("grace"), any(Pageable.class));
    }

    @Test
    void churchResultsIncludeParentContextAndTypeFacet() {
        ChurchMySqlSearchQuery realQuery = new ChurchMySqlSearchQuery(churchRepository);
        Church parent = Church.builder().id(99L).name("CENTRAL").build();
        Church church = Church.builder().id(1L).name("GRACE").address("1 Way")
                .churchType("SUB_CHURCH").parentChurch(parent).build();

        List<SearchResult> results = realQuery.results(new PageImpl<>(List.of(church)));

        assertThat(results.get(0).context()).isEqualTo("Sub-church of CENTRAL");
        assertThat(results.get(0).facets()).containsExactly("SUB_CHURCH");
    }

    @Test
    void churchResultWithNullTypeHasNoFacets() {
        ChurchMySqlSearchQuery realQuery = new ChurchMySqlSearchQuery(churchRepository);
        Church church = Church.builder().id(1L).name("GRACE").churchType(null).build();

        List<SearchResult> results = realQuery.results(new PageImpl<>(List.of(church)));

        assertThat(results.get(0).facets()).isEmpty();
        assertThat(results.get(0).context()).isNull();
    }

    @Test
    void scopedMemberSearchNeverTouchesUnscopedReads() {
        // T120 (SC-004): a scoped caller stays inside searchByChurchIdIn; searchAll (and its
        // baptised variant) run only on the unrestricted super-admin branch.
        MemberMySqlSearchQuery realQuery = new MemberMySqlSearchQuery(memberRepository);
        when(memberRepository.searchByChurchIdIn(any(), eq("ada"), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(), PageRequest.of(0, 5), 0));

        realQuery.search(new SearchQuery("ada", "ada", "ada", Set.of(SearchEntityType.MEMBER), 5, 0, false),
                Set.of(9L), false);

        verify(memberRepository).searchByChurchIdIn(eq(Set.of(9L)), eq("ada"), any(Pageable.class));
        verify(memberRepository, never()).searchAll(any(), any(Pageable.class));
        verify(memberRepository, never()).searchAllByIsBaptised(any(), anyBoolean(), any(Pageable.class));
    }

    @Test
    void memberWithNullNamesIsStillMapped() {
        MemberMySqlSearchQuery realQuery = new MemberMySqlSearchQuery(memberRepository);
        Member member = Member.builder().id(4L).build();

        List<SearchResult> results = realQuery.results(new PageImpl<>(List.of(member)));

        assertThat(results.get(0).title()).isEmpty();
    }

    @Test
    void memberQueryAndResultsMapAllFacets() {
        MemberMySqlSearchQuery realQuery = new MemberMySqlSearchQuery(memberRepository);
        Member member = Member.builder().id(2L).firstName("Ada").lastName("Okafor").tel("0800")
                .isAdmin(true).userType("ELDER").church(Church.builder().id(9L).name("CENTRAL").build()).build();
        when(memberRepository.searchByChurchIdIn(any(), eq("ada"), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(member), PageRequest.of(0, 5), 1));

        var page = realQuery.search(new SearchQuery("ada", "ada", "ada", Set.of(SearchEntityType.MEMBER), 5, 0, false),
                Set.of(9L), false);

        List<SearchResult> results = realQuery.results(page);
        assertThat(results.get(0).title()).isEqualTo("Ada Okafor");
        assertThat(results.get(0).context()).isEqualTo("CENTRAL");
        assertThat(results.get(0).facets()).containsExactly("ADMIN", "ELDER");
    }

    @Test
    void memberQueryWithoutAdminOrChurchStillMaps() {
        MemberMySqlSearchQuery realQuery = new MemberMySqlSearchQuery(memberRepository);
        Member member = Member.builder().id(3L).firstName("Bo").build();
        when(memberRepository.searchAll(eq("bo"), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(member), PageRequest.of(0, 5), 1));

        var page = realQuery.search(new SearchQuery("bo", "bo", "bo", Set.of(SearchEntityType.MEMBER), 5, 0, false),
                Set.of(), true);
        List<SearchResult> results = realQuery.results(page);

        assertThat(results.get(0).facets()).isEmpty();
        assertThat(results.get(0).context()).isNull();
        assertThat(results.get(0).title()).isEqualTo("Bo");
    }
}
