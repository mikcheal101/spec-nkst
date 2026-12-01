package com.mikkytrionze.churchmanagement.search.application;

import com.mikkytrionze.churchmanagement.search.domain.exception.SearchErrorCode;
import com.mikkytrionze.churchmanagement.search.domain.exception.SearchException;
import com.mikkytrionze.churchmanagement.search.domain.model.SearchEntityType;
import com.mikkytrionze.churchmanagement.shared.security.PermissionEvaluatorService;
import com.mikkytrionze.churchmanagement.shared.security.SecurityUtils;
import java.util.LinkedHashSet;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * T048 - resolves the permitted result types and the authoritative church scope for the current
 * principal. Types the principal cannot read are excluded before the query runs.
 */
@Component
@RequiredArgsConstructor
public class SearchPermissionResolver {

    private final SecurityUtils securityUtils;
    private final PermissionEvaluatorService permissionEvaluator;

    public record SearchScope(Set<SearchEntityType> types, Set<Long> scopedChurchIds, boolean unrestricted) {
    }

    public SearchScope resolve(Set<SearchEntityType> requestedTypes) {
        var authentication = org.springframework.security.core.context.SecurityContextHolder
                .getContext().getAuthentication();
        boolean superAdmin = securityUtils.isSuperAdmin();
        Set<SearchEntityType> allowed = new LinkedHashSet<>();
        for (SearchEntityType type : SearchEntityType.values()) {
            if (requestedTypes.contains(type)
                    && (superAdmin || hasViewPermission(authentication, type.requiredPermission()))) {
                allowed.add(type);
            }
        }
        if (allowed.isEmpty()) {
            throw new SearchException(SearchErrorCode.AUTHZ_FORBIDDEN);
        }
        if (superAdmin) {
            return new SearchScope(Set.copyOf(allowed), Set.of(), true);
        }
        return new SearchScope(Set.copyOf(allowed), Set.copyOf(securityUtils.getScopedChurchIds()), false);
    }

    private boolean hasViewPermission(org.springframework.security.core.Authentication authentication, String permission) {
        String[] parts = permission.split(":", 2);
        return permissionEvaluator.has(authentication, parts[0], parts[1]);
    }
}
