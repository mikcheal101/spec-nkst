package com.mikkytrionze.churchmanagement.shared.security;

import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Returns the caller's resolved church scope so sibling services (announcement) use the same
 * hierarchy and assignment semantics instead of duplicating a narrower query.
 */
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/internal")
public class ScopeController {

    private final SecurityUtils securityUtils;

    @GetMapping("/scopes")
    public ScopeResponse currentScopes() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null || !authentication.isAuthenticated()) {
            return new ScopeResponse(false, List.of());
        }
        boolean unrestricted = securityUtils.isSuperAdmin();
        if (unrestricted) {
            return new ScopeResponse(true, List.of());
        }
        return new ScopeResponse(false, List.copyOf(securityUtils.getScopedChurchIds()));
    }

    public record ScopeResponse(boolean unrestricted, List<Long> churchIds) {
    }
}
