package com.mikkytrionze.churchmanagement.search.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

import com.mikkytrionze.churchmanagement.church.domain.model.Church;
import com.mikkytrionze.churchmanagement.church.domain.repository.ChurchRepository;
import com.mikkytrionze.churchmanagement.member.domain.model.Member;
import com.mikkytrionze.churchmanagement.member.domain.repository.MemberRepository;
import com.mikkytrionze.churchmanagement.search.domain.model.SearchEntityType;
import com.mikkytrionze.churchmanagement.search.domain.model.SearchGroup;
import com.mikkytrionze.churchmanagement.search.domain.model.SearchQuery;
import com.mikkytrionze.churchmanagement.search.domain.model.SearchResult;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/** T050 - MySQL hydration drops missing/deleted rows and computes hasMore. */
@ExtendWith(MockitoExtension.class)
class SearchResponseAssemblerTest {

    @Mock private ChurchRepository churchRepository;
    @Mock private MemberRepository memberRepository;

    @InjectMocks private SearchResponseAssembler assembler;

    private SearchQuery query(int limit, int page) {
        return new SearchQuery("grace", "grace", "grace",
                Set.of(SearchEntityType.CHURCH, SearchEntityType.MEMBER), limit, page, false);
    }

    private SearchResult raw(SearchEntityType type, long id) {
        return new SearchResult(type, id, null, null, null, null, List.of());
    }

    @Test
    void hydratesChurchDisplayDataAndDropsSoftDeletedRows() {
        Church parent = Church.builder().id(1L).name("CENTRAL").build();
        Church active = Church.builder().id(10L).name("GRACE").address("1 Way")
                .churchType("SUB_CHURCH").parentChurch(parent).build();
        Church deleted = Church.builder().id(11L).name("GONE").deleted(true).build();
        when(churchRepository.findAllWithParentByIdIn(List.of(10L, 11L))).thenReturn(List.of(active, deleted));

        List<SearchGroup> groups = assembler.assemble(query(5, 0), List.of(
                new SearchGroup(SearchEntityType.CHURCH, "Churches", 7, false,
                        List.of(raw(SearchEntityType.CHURCH, 10L), raw(SearchEntityType.CHURCH, 11L)))));

        assertThat(groups).hasSize(1);
        SearchGroup group = groups.get(0);
        assertThat(group.label()).isEqualTo("Churches");
        assertThat(group.hasMore()).isTrue();
        assertThat(group.results()).hasSize(1);
        SearchResult result = group.results().get(0);
        assertThat(result.id()).isEqualTo(10L);
        assertThat(result.title()).isEqualTo("GRACE");
        assertThat(result.subtitle()).isEqualTo("1 Way");
        assertThat(result.context()).isEqualTo("Sub-church of CENTRAL");
        assertThat(result.targetPath()).isEqualTo("/churches/10");
        assertThat(result.facets()).containsExactly("SUB_CHURCH");
    }

    @Test
    void hydratesMemberDisplayDataWithRoleFacets() {
        Church church = Church.builder().id(5L).name("CENTRAL").build();
        Member member = Member.builder().id(20L).firstName("Ada").lastName("Okafor")
                .tel("0800").isAdmin(true).userType("DEACON").church(church).build();
        Member deleted = Member.builder().id(21L).deleted(true).build();
        when(memberRepository.findAllWithChurchByIdIn(List.of(20L, 21L))).thenReturn(List.of(member, deleted));

        List<SearchGroup> groups = assembler.assemble(query(2, 0), List.of(
                new SearchGroup(SearchEntityType.MEMBER, "People", 2, false,
                        List.of(raw(SearchEntityType.MEMBER, 20L), raw(SearchEntityType.MEMBER, 21L)))));

        SearchGroup group = groups.get(0);
        assertThat(group.label()).isEqualTo("People");
        assertThat(group.hasMore()).isFalse();
        SearchResult result = group.results().get(0);
        assertThat(result.title()).isEqualTo("Ada Okafor");
        assertThat(result.subtitle()).isEqualTo("0800");
        assertThat(result.context()).isEqualTo("CENTRAL");
        assertThat(result.targetPath()).isEqualTo("/members/20");
        assertThat(result.facets()).containsExactly("ADMIN", "DEACON");
    }

    @Test
    void usesAuthoritativeLeadershipFacetsDuringHydration() {
        SearchRoleFacetResolver resolver = org.mockito.Mockito.mock(SearchRoleFacetResolver.class);
        SearchResponseAssembler assemblerWithRoles = new SearchResponseAssembler(
                churchRepository, memberRepository, resolver);
        Church church = Church.builder().id(5L).name("CENTRAL").build();
        Member member = Member.builder().id(20L).firstName("Ada").lastName("Okafor").church(church).build();
        when(memberRepository.findAllWithChurchByIdIn(List.of(20L))).thenReturn(List.of(member));
        when(resolver.resolveAll(org.mockito.ArgumentMatchers.any()))
                .thenReturn(java.util.Map.of(20L, List.of("PASTOR", "ELDER")));

        SearchGroup group = assemblerWithRoles.assemble(query(2, 0), List.of(
                new SearchGroup(SearchEntityType.MEMBER, "People", 1, false,
                        List.of(raw(SearchEntityType.MEMBER, 20L))))).getFirst();

        assertThat(group.results().getFirst().facets()).containsExactly("PASTOR", "ELDER");
    }

    @Test
    void alreadyHydratedGroupsPassThroughWithCanonicalLabel() {
        SearchResult hydrated = new SearchResult(SearchEntityType.CHURCH, 10L, "GRACE", "1 Way",
                null, "/churches/10", List.of());

        List<SearchGroup> groups = assembler.assemble(query(5, 0), List.of(
                new SearchGroup(SearchEntityType.CHURCH, "old", 1, false, List.of(hydrated))));

        assertThat(groups.get(0).label()).isEqualTo("Churches");
        assertThat(groups.get(0).results()).containsExactly(hydrated);
    }

    @Test
    void emptyResultListsDoNotQueryTheDatabase() {
        List<SearchGroup> groups = assembler.assemble(query(5, 0), List.of(
                new SearchGroup(SearchEntityType.CHURCH, "Churches", 0, false, List.of())));

        assertThat(groups.get(0).hasMore()).isFalse();
        assertThat(groups.get(0).results()).isEmpty();
    }
}
