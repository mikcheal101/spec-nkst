package com.mikkytrionze.churchmanagement.search.infrastructure.fallback;

import com.mikkytrionze.churchmanagement.member.domain.model.Member;
import com.mikkytrionze.churchmanagement.member.domain.repository.MemberRepository;
import com.mikkytrionze.churchmanagement.search.domain.model.SearchEntityType;
import com.mikkytrionze.churchmanagement.search.domain.model.SearchQuery;
import com.mikkytrionze.churchmanagement.search.domain.model.SearchResult;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Component;

/** T055 - scoped, parameterized member fallback query. */
@Component
@RequiredArgsConstructor
public class MemberMySqlSearchQuery {

    private final MemberRepository memberRepository;

    public Page<Member> search(SearchQuery query, Collection<Long> scopedIds, boolean unrestricted) {
        PageRequest pageable = PageRequest.of(query.page(), query.limit(),
                Sort.by(Sort.Order.asc("firstName"), Sort.Order.asc("lastName"), Sort.Order.asc("id")));
        if (unrestricted) {
            return memberRepository.searchAll(query.normalizedQuery(), pageable);
        }
        return memberRepository.searchByChurchIdIn(scopedIds, query.normalizedQuery(), pageable);
    }

    public List<SearchResult> results(Page<Member> page) {
        return page.getContent().stream().map(member -> {
            List<String> facets = new ArrayList<>();
            if (member.isAdmin()) {
                facets.add("ADMIN");
            }
            if (member.getUserType() != null) {
                facets.add(member.getUserType());
            }
            String title = String.join(" ",
                    member.getFirstName() == null ? "" : member.getFirstName(),
                    member.getLastName() == null ? "" : member.getLastName()).trim();
            return new SearchResult(
                    SearchEntityType.MEMBER,
                    member.getId(),
                    title,
                    member.getTel(),
                    member.getChurch() == null ? null : member.getChurch().getName(),
                    "/members/" + member.getId(),
                    facets);
        }).toList();
    }
}
