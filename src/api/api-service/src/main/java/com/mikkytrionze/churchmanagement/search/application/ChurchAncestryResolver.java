package com.mikkytrionze.churchmanagement.search.application;

import com.mikkytrionze.churchmanagement.church.domain.repository.ChurchRepository;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * Resolves a church's ancestor chain with scalar id/name queries. This avoids walking lazy
 * {@code parentChurch} proxies, which fail on outbox worker threads and during startup reindex
 * where no Hibernate session is open.
 */
@Component
@RequiredArgsConstructor
public class ChurchAncestryResolver {

    private static final int MAX_DEPTH = 64;

    private final ChurchRepository churchRepository;

    public ChurchAncestry resolve(Long churchId) {
        if (churchId == null) {
            return ChurchAncestry.empty();
        }
        Long parentId = churchRepository.findParentIdById(churchId).orElse(null);
        if (parentId == null) {
            return ChurchAncestry.empty();
        }
        String parentName = churchRepository.findNameById(parentId).orElse(null);
        List<Long> path = new ArrayList<>();
        Set<Long> seen = new LinkedHashSet<>();
        Long current = parentId;
        int guard = 0;
        while (current != null && guard++ < MAX_DEPTH && seen.add(current)) {
            path.add(current);
            current = churchRepository.findParentIdById(current).orElse(null);
        }
        return new ChurchAncestry(parentId, parentName, path);
    }
}
