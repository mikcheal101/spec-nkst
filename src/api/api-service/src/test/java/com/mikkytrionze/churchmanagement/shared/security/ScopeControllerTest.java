package com.mikkytrionze.churchmanagement.shared.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.LinkedHashSet;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;

/** Internal scope endpoint consumed by sibling services such as announcement. */
class ScopeControllerTest {

    private final SecurityUtils securityUtils = mock(SecurityUtils.class);
    private final ScopeController controller = new ScopeController(securityUtils);

    @AfterEach
    void clearSecurityContext() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void unauthenticatedCallersReceiveAnEmptyFailClosedScope() {
        ScopeController.ScopeResponse response = controller.currentScopes();

        assertThat(response.unrestricted()).isFalse();
        assertThat(response.churchIds()).isEmpty();
    }

    @Test
    void superAdminsAreUnrestricted() {
        authenticate("root");
        when(securityUtils.isSuperAdmin()).thenReturn(true);

        ScopeController.ScopeResponse response = controller.currentScopes();

        assertThat(response.unrestricted()).isTrue();
        assertThat(response.churchIds()).isEmpty();
    }

    @Test
    void scopedPrincipalsReceiveTheirExpandedChurchIds() {
        authenticate("admin");
        when(securityUtils.isSuperAdmin()).thenReturn(false);
        when(securityUtils.getScopedChurchIds()).thenReturn(new LinkedHashSet<>(List.of(2L, 3L)));

        ScopeController.ScopeResponse response = controller.currentScopes();

        assertThat(response.unrestricted()).isFalse();
        assertThat(response.churchIds()).containsExactly(2L, 3L);
    }

    private void authenticate(String name) {
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(
                name, "n/a", List.of(new SimpleGrantedAuthority("ROLE_USER"))));
    }
}
