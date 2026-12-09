package com.mikkytrionze.churchmanagement.search.application;

import com.mikkytrionze.churchmanagement.church.domain.model.Church;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Resolved ancestor metadata for a church. Ancestors are ordered nearest-first so the direct
 * parent is always {@link #parentId()} / {@link #parentName()}.
 */
public record ChurchAncestry(Long parentId, String parentName, List<Long> pathIds) {

    private static final int MAX_DEPTH = 64;

    public ChurchAncestry {
        pathIds = pathIds == null ? List.of()
                : Collections.unmodifiableList(new ArrayList<>(pathIds));
    }

    public static ChurchAncestry empty() {
        return new ChurchAncestry(null, null, List.of());
    }

    /**
     * Test/simple-entity fallback. Production paths resolve ancestry through the repository so a
     * detached entity with lazy proxies is never traversed outside a session.
     */
    public static ChurchAncestry fromEntity(Church church) {
        if (church == null || church.getParentChurch() == null) {
            return empty();
        }
        Church parent = church.getParentChurch();
        List<Long> ids = new ArrayList<>();
        Set<Long> seen = new LinkedHashSet<>();
        Church current = parent;
        int guard = 0;
        while (current != null && guard++ < MAX_DEPTH) {
            if (current.getId() != null && !seen.add(current.getId())) {
                break;
            }
            ids.add(current.getId());
            current = current.getParentChurch();
        }
        return new ChurchAncestry(parent.getId(), parent.getName(), ids);
    }
}
