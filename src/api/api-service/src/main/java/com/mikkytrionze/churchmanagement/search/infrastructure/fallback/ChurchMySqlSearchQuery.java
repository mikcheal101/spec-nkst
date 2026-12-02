package com.mikkytrionze.churchmanagement.search.infrastructure.fallback;

import com.mikkytrionze.churchmanagement.church.domain.model.Church;
import com.mikkytrionze.churchmanagement.church.domain.repository.ChurchRepository;
import com.mikkytrionze.churchmanagement.search.domain.model.SearchEntityType;
import com.mikkytrionze.churchmanagement.search.domain.model.SearchQuery;
import com.mikkytrionze.churchmanagement.search.domain.model.SearchResult;
import java.util.Collection;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Component;

/** T054 - scoped, parameterized church fallback query. Scope is applied before pagination. */
@Component
@RequiredArgsConstructor
public class ChurchMySqlSearchQuery {

    private final ChurchRepository churchRepository;

    public Page<Church> search(SearchQuery query, Collection<Long> scopedIds, boolean unrestricted) {
        PageRequest pageable = PageRequest.of(query.page(), query.limit(),
                Sort.by(Sort.Order.asc("name"), Sort.Order.asc("id")));
        if (unrestricted) {
            return churchRepository.searchAll(query.normalizedQuery(), pageable);
        }
        return churchRepository.searchByIdIn(scopedIds, query.normalizedQuery(), pageable);
    }

    public List<SearchResult> results(Page<Church> page) {
        return page.getContent().stream()
                .map(church -> new SearchResult(
                        SearchEntityType.CHURCH,
                        church.getId(),
                        church.getName(),
                        church.getAddress(),
                        church.getParentChurch() == null ? null : "Sub-church of " + church.getParentChurch().getName(),
                        "/churches/" + church.getId(),
                        church.getChurchType() == null ? List.of() : List.of(church.getChurchType())))
                .toList();
    }
}
