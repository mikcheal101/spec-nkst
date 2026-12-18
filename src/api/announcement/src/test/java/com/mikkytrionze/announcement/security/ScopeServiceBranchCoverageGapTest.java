package com.mikkytrionze.announcement.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.PreparedStatementSetter;
import org.springframework.jdbc.core.ResultSetExtractor;
import org.springframework.security.authentication.TestingAuthenticationToken;
import org.springframework.security.core.Authentication;

/**
 * T199 - closes the ScopeService branches: super-admin variants, null callers, local JDBC
 * resolution with descendant expansion, and the fail-closed api-service fallbacks.
 */
@ExtendWith(MockitoExtension.class)
class ScopeServiceBranchCoverageGapTest {

    @Mock private ObjectProvider<JdbcTemplate> jdbcProvider;
    @Mock private ObjectProvider<ScopeClient> scopeClientProvider;
    @Mock private JdbcTemplate jdbc;
    @Mock private ScopeClient scopeClient;

    private static Authentication token(String... roles) {
        return new TestingAuthenticationToken("alice", "pass", roles);
    }

    private ScopeService serviceWith(JdbcTemplate template, ScopeClient client) {
        when(jdbcProvider.getIfAvailable()).thenReturn(template);
        when(scopeClientProvider.getIfAvailable()).thenReturn(client);
        return new ScopeService(jdbcProvider, scopeClientProvider);
    }

    private ScopeService serviceWithoutStubs() {
        return new ScopeService(jdbcProvider, scopeClientProvider);
    }

    @Test
    void nullAuthenticationIsNeverSuperAdmin() {
        ScopeService service = serviceWithoutStubs();

        assertThat(service.isSuperAdmin(null)).isFalse();
    }

    @Test
    void superAdminRoleVariants() {
        ScopeService service = serviceWithoutStubs();

        assertThat(service.isSuperAdmin(token("ROLE_SUPER_ADMIN"))).isTrue();
        assertThat(service.isSuperAdmin(token("SUPER_ADMIN"))).isTrue();
        assertThat(service.isSuperAdmin(token("USER"))).isFalse();
    }

    @Test
    void memberShapedPrincipalIsNeverASuperAdmin() {
        ScopeService service = serviceWithoutStubs();

        assertThat(service.isSuperAdmin(token("ROLE_SUPER_ADMIN", "ROLE_MEMBER"))).isFalse();
        assertThat(service.isSuperAdmin(token("ROLE_SUPER_ADMIN", "ROLE_MEMBER_BAPTISED")))
                .isFalse();
        assertThat(service.isSuperAdmin(token("ROLE_SUPER_ADMIN", "ROLE_MEMBER_UNBAPTISED")))
                .isFalse();
    }

    @Test
    void nullAuthenticationResolvesToEmptyScope() {
        ScopeService service = serviceWithoutStubs();

        assertThat(service.scopedChurchIds(null)).isEmpty();
    }

    @Test
    void missingJdbcFallsBackToScopeClient() {
        ScopeService service = serviceWith(null, scopeClient);
        when(scopeClient.scopedChurchIds()).thenReturn(List.of(7L));

        assertThat(service.scopedChurchIds(token("USER"))).containsExactly(7L);
    }

    @Test
    void missingScopeClientFallsClosed() {
        ScopeService service = serviceWith(null, null);

        assertThat(service.scopedChurchIds(token("USER"))).isEmpty();
        assertThat(service.canAccessChurch(token("USER"), 7L)).isFalse();
    }

    @Test
    void jdbcFailureFallsBackToScopeClient() {
        ScopeService service = serviceWith(jdbc, scopeClient);
        doThrow(new RuntimeException("no identity tables")).when(jdbc)
                .query(anyString(), any(PreparedStatementSetter.class), any(ResultSetExtractor.class));
        when(scopeClient.scopedChurchIds()).thenReturn(List.of(7L));

        assertThat(service.scopedChurchIds(token("USER"))).containsExactly(7L);
    }

    @Test
    void unknownUserResolvesToScopeClient() {
        ScopeService service = serviceWith(jdbc, scopeClient);
        doReturn(null).when(jdbc)
                .query(anyString(), any(PreparedStatementSetter.class), any(ResultSetExtractor.class));
        when(scopeClient.scopedChurchIds()).thenReturn(List.of());

        assertThat(service.scopedChurchIds(token("USER"))).isEmpty();
    }

    @Test
    void localScopeExpandsToDescendantsSkippingNullsAndDuplicates() {
        ScopeService service = serviceWith(jdbc, scopeClient);
        doReturn(9L).when(jdbc)
                .query(anyString(), any(PreparedStatementSetter.class), any(ResultSetExtractor.class));
        when(jdbc.queryForList(anyString(), eq(Long.class), any())).thenAnswer(invocation -> {
            String sql = invocation.getArgument(0);
            if (sql.contains("user_church_scopes")) {
                List<Long> scopes = new ArrayList<>();
                scopes.add(3L);
                scopes.add(null);
                return scopes;
            }
            if (sql.contains("subchurch_admin_assignments")) {
                throw new RuntimeException("older schema without the assignment table");
            }
            if (sql.contains("select id from churches")) {
                Object raw = invocation.getArguments()[2];
                Object[] args = raw instanceof Object[] array ? array : new Object[]{raw};
                Set<Long> requested = new LinkedHashSet<>();
                for (Object arg : args) {
                    requested.add((Long) arg);
                }
                if (requested.contains(5L)) {
                    return new ArrayList<Long>();
                }
                List<Long> children = new ArrayList<>();
                if (requested.contains(3L)) {
                    children.add(5L);
                    children.add(null);
                    children.add(3L);
                }
                return children;
            }
            return new ArrayList<Long>();
        });

        List<Long> scoped = service.scopedChurchIds(token("USER"));

        assertThat(scoped).containsExactlyInAnyOrder(3L, 5L);
        assertThat(service.canAccessChurch(token("USER"), 5L)).isTrue();
        assertThat(service.canAccessChurch(token("USER"), 8L)).isFalse();
    }

    @Test
    void localJdbcLambdasResolveTheCallerIdentity() throws Exception {
        ScopeService service = serviceWith(jdbc, scopeClient);
        ResultSet results = mock(ResultSet.class);
        when(results.next()).thenReturn(true);
        when(results.getLong(1)).thenReturn(9L);
        when(jdbc.query(anyString(), any(PreparedStatementSetter.class), any(ResultSetExtractor.class)))
                .thenAnswer(invocation -> {
                    ResultSetExtractor<Long> extractor = invocation.getArgument(2);
                    return extractor.extractData(results);
                });
        when(jdbc.queryForList(anyString(), eq(Long.class), any()))
                .thenReturn(new ArrayList<>(List.of(3L)));

        List<Long> scoped = service.scopedChurchIds(token("USER"));

        assertThat(scoped).containsExactly(3L);
        ArgumentCaptor<PreparedStatementSetter> setter = ArgumentCaptor.forClass(PreparedStatementSetter.class);
        verify(jdbc).query(anyString(), setter.capture(), any(ResultSetExtractor.class));
        PreparedStatement statement = mock(PreparedStatement.class);
        setter.getValue().setValues(statement);
        verify(statement).setString(1, "alice");
    }

    @Test
    void emptyIdentityResultSetFallsBackToScopeClient() throws Exception {
        ScopeService service = serviceWith(jdbc, scopeClient);
        ResultSet results = mock(ResultSet.class);
        when(results.next()).thenReturn(false);
        when(jdbc.query(anyString(), any(PreparedStatementSetter.class), any(ResultSetExtractor.class)))
                .thenAnswer(invocation -> {
                    ResultSetExtractor<Long> extractor = invocation.getArgument(2);
                    return extractor.extractData(results);
                });
        when(scopeClient.scopedChurchIds()).thenReturn(List.of(7L));

        assertThat(service.scopedChurchIds(token("USER"))).containsExactly(7L);
    }

    @Test
    void descendantExpansionStopsAtTheDepthGuard() {
        ScopeService service = serviceWith(jdbc, scopeClient);
        doReturn(9L).when(jdbc)
                .query(anyString(), any(PreparedStatementSetter.class), any(ResultSetExtractor.class));
        when(jdbc.queryForList(anyString(), eq(Long.class), any())).thenAnswer(invocation -> {
            String sql = invocation.getArgument(0);
            if (sql.contains("user_church_scopes")) {
                return new ArrayList<>(List.of(1L));
            }
            if (sql.contains("subchurch_admin_assignments")) {
                throw new RuntimeException("older schema without the assignment table");
            }
            Object raw = invocation.getArguments()[2];
            Object[] args = raw instanceof Object[] array ? array : new Object[]{raw};
            List<Long> children = new ArrayList<>();
            for (Object arg : args) {
                children.add(((Long) arg) + 1);
            }
            return children;
        });

        List<Long> scoped = service.scopedChurchIds(token("USER"));

        assertThat(scoped).hasSize(65);
        assertThat(scoped).contains(1L, 65L);
    }

    @Test
    void canAccessChurchSuperAdminAndNullGuards() {
        ScopeService service = serviceWithoutStubs();

        assertThat(service.canAccessChurch(token("ROLE_SUPER_ADMIN"), 99L)).isTrue();
        assertThat(service.canAccessChurch(token("USER"), null)).isFalse();
    }
}
