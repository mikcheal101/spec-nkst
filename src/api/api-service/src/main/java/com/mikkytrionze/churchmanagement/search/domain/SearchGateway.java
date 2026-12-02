package com.mikkytrionze.churchmanagement.search.domain;

import com.mikkytrionze.churchmanagement.search.domain.model.SearchDocument;
import com.mikkytrionze.churchmanagement.search.domain.model.SearchEntityType;
import com.mikkytrionze.churchmanagement.search.domain.model.SearchGroup;
import com.mikkytrionze.churchmanagement.search.domain.model.SearchQuery;
import java.util.Collection;

/**
 * Port for the derived search read model. Implementations must apply the scope filter inside the
 * query, before pagination, and must never project display data into the index contract.
 */
public interface SearchGateway {

    /**
     * Search one record type.
     *
     * @param scopedIds church ids visible to the principal; ignored when {@code unrestricted}
     * @param unrestricted true only for a super-admin sentinel scope
     */
    SearchGroup searchType(SearchQuery query, SearchEntityType type, Collection<Long> scopedIds, boolean unrestricted);

    void upsert(SearchDocument document);

    void delete(SearchEntityType type, long id, long documentVersion);

    boolean isAvailable();
}
