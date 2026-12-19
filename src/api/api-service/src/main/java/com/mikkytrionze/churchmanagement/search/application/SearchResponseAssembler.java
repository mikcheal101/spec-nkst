package com.mikkytrionze.churchmanagement.search.application;

import com.mikkytrionze.churchmanagement.church.domain.model.Church;
import com.mikkytrionze.churchmanagement.church.domain.repository.ChurchRepository;
import com.mikkytrionze.churchmanagement.member.domain.model.Member;
import com.mikkytrionze.churchmanagement.member.domain.repository.MemberRepository;
import com.mikkytrionze.churchmanagement.search.domain.model.SearchEntityType;
import com.mikkytrionze.churchmanagement.search.domain.model.SearchGroup;
import com.mikkytrionze.churchmanagement.search.domain.model.SearchQuery;
import com.mikkytrionze.churchmanagement.search.domain.model.SearchResult;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * T050 - hydrates display data from MySQL, dropping rows that no longer exist or are soft-deleted.
 * MySQL remains authoritative; the index only supplies ids and ordering.
 */
@Component
@RequiredArgsConstructor
public class SearchResponseAssembler {

    private final ChurchRepository churchRepository;
    private final MemberRepository memberRepository;
    private final SearchRoleFacetResolver roleFacetResolver;

    public List<SearchGroup> assemble(SearchQuery query, List<SearchGroup> rawGroups) {
        List<SearchGroup> assembled = new ArrayList<>();
        for (SearchGroup group : rawGroups) {
            boolean alreadyHydrated = group.results().stream().allMatch(result -> result.title() != null);
            if (alreadyHydrated) {
                assembled.add(new SearchGroup(group.type(), label(group.type()), group.total(), group.hasMore(), group.results()));
                continue;
            }
            Map<Long, SearchResult> hydrated = hydrate(group.type(), group.results());
            List<SearchResult> results = group.results().stream()
                    .map(result -> hydrated.get(result.id()))
                    .filter(Objects::nonNull)
                    .toList();
            boolean hasMore = group.total() > (long) (query.page() + 1) * query.limit();
            assembled.add(new SearchGroup(group.type(), label(group.type()), group.total(), hasMore, results));
        }
        return assembled;
    }

    private Map<Long, SearchResult> hydrate(SearchEntityType type, List<SearchResult> rawResults) {
        List<Long> ids = rawResults.stream().map(SearchResult::id).toList();
        if (ids.isEmpty()) {
            return new LinkedHashMap<>();
        }
        return type == SearchEntityType.CHURCH ? hydrateChurches(ids) : hydrateMembers(ids);
    }

    private Map<Long, SearchResult> hydrateChurches(List<Long> ids) {
        Map<Long, SearchResult> hydrated = new LinkedHashMap<>();
        for (Church church : churchRepository.findAllWithParentByIdIn(ids)) {
            if (!church.isDeleted()) {
                hydrated.put(church.getId(), churchResult(church));
            }
        }
        return hydrated;
    }

    private static SearchResult churchResult(Church church) {
        String parent = church.getParentChurch() == null
                ? null : "Sub-church of " + church.getParentChurch().getName();
        List<String> facets = church.getChurchType() == null
                ? List.of() : List.of(church.getChurchType());
        return new SearchResult(SearchEntityType.CHURCH, church.getId(), church.getName(),
                church.getAddress(), parent, "/churches/" + church.getId(), facets);
    }

    private Map<Long, SearchResult> hydrateMembers(List<Long> ids) {
        Map<Long, SearchResult> hydrated = new LinkedHashMap<>();
        List<Member> members = memberRepository.findAllWithChurchByIdIn(ids);
        Map<Long, List<String>> rolesByMember = roleFacetResolver == null
                ? Map.of()
                : roleFacetResolver.resolveAll(members);
        for (Member member : members) {
            if (!member.isDeleted()) {
                List<String> facets = rolesByMember.getOrDefault(member.getId(), legacyFacets(member));
                hydrated.put(member.getId(), memberResult(member, facets));
            }
        }
        return hydrated;
    }

    private static SearchResult memberResult(Member member, List<String> facets) {
        String title = String.join(" ",
                member.getFirstName() == null ? "" : member.getFirstName(),
                member.getLastName() == null ? "" : member.getLastName()).trim();
        String church = member.getChurch() == null ? null : member.getChurch().getName();
        return new SearchResult(SearchEntityType.MEMBER, member.getId(), title,
                member.getTel(), church, "/members/" + member.getId(), facets);
    }

    private List<String> legacyFacets(Member member) {
        List<String> facets = new ArrayList<>();
        if (member.isAdmin()) {
            facets.add("ADMIN");
        }
        if (member.getUserType() != null && !member.getUserType().isBlank()) {
            facets.add(member.getUserType().trim().toUpperCase(java.util.Locale.ROOT));
        }
        return facets;
    }

    private String label(SearchEntityType type) {
        return type == SearchEntityType.CHURCH ? "Churches" : "People";
    }
}
