package com.mikkytrionze.churchmanagement.search.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

import com.mikkytrionze.churchmanagement.search.domain.exception.SearchErrorCode;
import com.mikkytrionze.churchmanagement.search.domain.exception.SearchException;
import com.mikkytrionze.churchmanagement.search.domain.model.SearchEntityType;
import com.mikkytrionze.churchmanagement.shared.security.PermissionEvaluatorService;
import com.mikkytrionze.churchmanagement.shared.security.SecurityUtils;
import java.util.Set;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

/** T038 - type and scope resolution. */
@ExtendWith(MockitoExtension.class)
class SearchPermissionResolverTest {

    @Mock private SecurityUtils securityUtils;
    @Mock private PermissionEvaluatorService permissionEvaluator;

    private SearchPermissionResolver resolver;

    @BeforeEach
    void setUp() {
        resolver = new SearchPermissionResolver(securityUtils, permissionEvaluator);
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken("user", "n/a", Set.of()));
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void superAdminIsUnrestricted() {
        when(securityUtils.isSuperAdmin()).thenReturn(true);

        var scope = resolver.resolve(Set.of(SearchEntityType.CHURCH, SearchEntityType.MEMBER));

        assertThat(scope.unrestricted()).isTrue();
        assertThat(scope.types()).containsExactlyInAnyOrder(SearchEntityType.CHURCH, SearchEntityType.MEMBER);
        assertThat(scope.scopedChurchIds()).isEmpty();
    }

    @Test
    void unscopedPrincipalOnlyGetsPermittedTypesAndScopedIds() {
        when(securityUtils.isSuperAdmin()).thenReturn(false);
        when(permissionEvaluator.has(any(), eq("CHURCH"), eq("VIEW"))).thenReturn(true);
        when(permissionEvaluator.has(any(), eq("MEMBERS"), eq("VIEW"))).thenReturn(false);
        when(securityUtils.getScopedChurchIds()).thenReturn(Set.of(1L, 2L));

        var scope = resolver.resolve(Set.of(SearchEntityType.CHURCH, SearchEntityType.MEMBER));

        assertThat(scope.unrestricted()).isFalse();
        assertThat(scope.types()).containsExactly(SearchEntityType.CHURCH);
        assertThat(scope.scopedChurchIds()).containsExactlyInAnyOrder(1L, 2L);
    }

    @Test
    void noPermittedTypesFailsClosed() {
        when(securityUtils.isSuperAdmin()).thenReturn(false);
        when(permissionEvaluator.has(any(), any(), any())).thenReturn(false);

        assertThatThrownBy(() -> resolver.resolve(Set.of(SearchEntityType.CHURCH)))
                .isInstanceOf(SearchException.class)
                .extracting(exception -> ((SearchException) exception).getCode())
                .isEqualTo(SearchErrorCode.AUTHZ_FORBIDDEN);
    }
}
