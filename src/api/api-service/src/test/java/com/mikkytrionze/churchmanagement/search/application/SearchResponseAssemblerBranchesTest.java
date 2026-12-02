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

/** T050 - optional display-field and hasMore branches. */
@ExtendWith(MockitoExtension.class)
class SearchResponseAssemblerBranchesTest {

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
    void alreadyHydratedGroupsArePassedThroughWithoutRepositoryLookups() {
        SearchResult hydrated = new SearchResult(SearchEntityType.CHURCH, 10L,
                "GRACE", "1 Way", null, "/churches/10", List.of("PARENT"));

        List<SearchGroup> groups = assembler.assemble(query(5, 0), List.of(
                new SearchGroup(SearchEntityType.CHURCH, "Churches", 1, false, List.of(hydrated))));

        assertThat(groups.get(0).results()).containsExactly(hydrated);
        assertThat(groups.get(0).label()).isEqualTo("Churches");
        org.mockito.Mockito.verifyNoInteractions(churchRepository, memberRepository);
    }

    @Test
    void blankLegacyUserTypeIsIgnored() {
        Member member = Member.builder().id(22L).firstName("Ada").userType("   ").build();
        when(memberRepository.findAllWithChurchByIdIn(List.of(22L))).thenReturn(List.of(member));

        List<SearchGroup> groups = assembler.assemble(query(5, 0), List.of(
                new SearchGroup(SearchEntityType.MEMBER, "People", 1, false, List.of(raw(SearchEntityType.MEMBER, 22L)))));

        assertThat(groups.get(0).results().get(0).facets()).isEmpty();
    }

    @Test
    void emptyIdListsReturnNoHydratedRows() {
        @SuppressWarnings("unchecked")
        java.util.Map<Long, SearchResult> hydrated = org.springframework.test.util.ReflectionTestUtils
                .invokeMethod(assembler, "hydrate", SearchEntityType.CHURCH, List.of());

        assertThat(hydrated).isEmpty();
    }

    @Test
    void churchWithoutParentOrTypeHasNoContextOrFacets() {
        Church church = Church.builder().id(10L).name("GRACE").address("1 Way").build();
        when(churchRepository.findAllWithParentByIdIn(List.of(10L))).thenReturn(List.of(church));

        List<SearchGroup> groups = assembler.assemble(query(5, 1), List.of(
                new SearchGroup(SearchEntityType.CHURCH, "Churches", 6, false, List.of(raw(SearchEntityType.CHURCH, 10L)))));

        SearchResult result = groups.get(0).results().get(0);
        assertThat(result.context()).isNull();
        assertThat(result.facets()).containsExactly("PARENT");
        assertThat(groups.get(0).hasMore()).isFalse();
    }

    @Test
    void memberWithoutNamesOrChurchHasAnEmptyTitleAndNoFacets() {
        Member member = Member.builder().id(20L).build();
        when(memberRepository.findAllWithChurchByIdIn(List.of(20L))).thenReturn(List.of(member));

        List<SearchGroup> groups = assembler.assemble(query(5, 0), List.of(
                new SearchGroup(SearchEntityType.MEMBER, "People", 1, false, List.of(raw(SearchEntityType.MEMBER, 20L)))));

        SearchResult result = groups.get(0).results().get(0);
        assertThat(result.title()).isEmpty();
        assertThat(result.context()).isNull();
        assertThat(result.facets()).isEmpty();
    }

    @Test
    void memberWithOnlyAFirstNameStillUsesAStableTitle() {
        Member member = Member.builder().id(21L).firstName("Ada").userType("PASTOR").build();
        when(memberRepository.findAllWithChurchByIdIn(List.of(21L))).thenReturn(List.of(member));

        List<SearchGroup> groups = assembler.assemble(query(5, 0), List.of(
                new SearchGroup(SearchEntityType.MEMBER, "People", 1, false, List.of(raw(SearchEntityType.MEMBER, 21L)))));

        assertThat(groups.get(0).results().get(0).title()).isEqualTo("Ada");
        assertThat(groups.get(0).results().get(0).facets()).containsExactly("PASTOR");
    }
}
