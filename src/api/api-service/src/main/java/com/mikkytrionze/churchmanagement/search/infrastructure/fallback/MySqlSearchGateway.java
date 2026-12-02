package com.mikkytrionze.churchmanagement.search.infrastructure.fallback;

import com.mikkytrionze.churchmanagement.search.domain.SearchGateway;
import com.mikkytrionze.churchmanagement.search.domain.model.SearchDocument;
import com.mikkytrionze.churchmanagement.search.domain.model.SearchEntityType;
import com.mikkytrionze.churchmanagement.search.domain.model.SearchGroup;
import com.mikkytrionze.churchmanagement.search.domain.model.SearchQuery;
import com.mikkytrionze.churchmanagement.search.domain.model.SearchResult;
import java.util.Collection;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/** T056 - authoritative MySQL fallback behind the same {@link SearchGateway} port. */
@Component
@RequiredArgsConstructor
public class MySqlSearchGateway implements SearchGateway {

    private final ChurchMySqlSearchQuery churchQuery;
    private final MemberMySqlSearchQuery memberQuery;

    @Override
    public SearchGroup searchType(SearchQuery query,
                                  SearchEntityType type,
                                  Collection<Long> scopedIds,
                                  boolean unrestricted) {
        if (type == SearchEntityType.CHURCH) {
            var page = churchQuery.search(query, scopedIds, unrestricted);
            List<SearchResult> results = churchQuery.results(page);
            return new SearchGroup(type, "Churches", page.getTotalElements(),
                    page.getTotalElements() > (long) (query.page() + 1) * query.limit(), results);
        }
        var page = memberQuery.search(query, scopedIds, unrestricted);
        List<SearchResult> results = memberQuery.results(page);
        return new SearchGroup(type, "People", page.getTotalElements(),
                page.getTotalElements() > (long) (query.page() + 1) * query.limit(), results);
    }

    @Override
    public void upsert(SearchDocument document) {
        // MySQL is authoritative; the fallback needs no write.
    }

    @Override
    public void delete(SearchEntityType type, long id, long documentVersion) {
        // MySQL is authoritative; the fallback needs no delete.
    }

    @Override
    public boolean isAvailable() {
        return true;
    }
}
