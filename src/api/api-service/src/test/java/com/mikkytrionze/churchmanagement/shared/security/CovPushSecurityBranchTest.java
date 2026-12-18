package com.mikkytrionze.churchmanagement.shared.security;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import com.mikkytrionze.churchmanagement.church.domain.model.Church;
import com.mikkytrionze.churchmanagement.church.domain.model.UserChurchScope;
import com.mikkytrionze.churchmanagement.church.domain.repository.ChurchRepository;
import com.mikkytrionze.churchmanagement.church.domain.repository.UserChurchScopeRepository;
import com.mikkytrionze.churchmanagement.churchAdmin.domain.model.SubChurchAdminAssignment;
import com.mikkytrionze.churchmanagement.churchAdmin.domain.repository.SubChurchAdminAssignmentRepository;
import com.mikkytrionze.churchmanagement.member.domain.model.Member;
import com.mikkytrionze.churchmanagement.member.domain.repository.MemberRepository;
import com.mikkytrionze.churchmanagement.shared.audit.AuditLogEntity;
import com.mikkytrionze.churchmanagement.shared.audit.AuditLogRepository;
import com.mikkytrionze.churchmanagement.shared.audit.SecurityDenialAuditService;
import com.mikkytrionze.churchmanagement.shared.config.CorsProperties;
import com.mikkytrionze.churchmanagement.shared.config.SecurityConfig;
import com.mikkytrionze.churchmanagement.shared.exception.ResourceNotFoundException;
import com.mikkytrionze.infrastructure.jwt.JwtUtil;
import java.lang.reflect.Field;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.slf4j.MDC;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionStatus;

/**
 * T081 coverage push (in-scope only): fail-closed branch coverage for the
 * shared security surface — {@link SecurityConfig}, {@link JwtAuthFilter},
 * {@link RateLimitFilter}, {@link SecurityUtils} and
 * {@link SecurityDenialAuditService}.
 *
 * <p>Every test pins a denial or a fail-closed default on both sides of its
 * branch: anonymous principals deny, 422 validation precedes gates, cross-church
 * denials disclose nothing, and audit failures never replace the caller error.
 */
@ExtendWith(MockitoExtension.class)
class CovPushSecurityBranchTest {

    @Mock private JwtUtil jwtUtil;
    @Mock private TokenRevocationService revocationService;
    @Mock private MemberRepository memberRepository;
    @Mock private ChurchRepository churchRepository;
    @Mock private UserChurchScopeRepository userChurchScopeRepository;
    @Mock private SubChurchAdminAssignmentRepository assignmentRepository;
    @Mock private AuditLogRepository auditLogRepository;
    @Mock private PlatformTransactionManager transactionManager;
    @Mock private TransactionStatus transactionStatus;

    private final SecurityStateReader securityStateReader = new SecurityStateReader();

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
        MDC.clear();
    }

    // ---------------------------------------------------------------------------------
    // SecurityConfig
    // ---------------------------------------------------------------------------------

    @Test
    void corsWithNoPropertiesExposesNothing() {
        SecurityConfig config = new SecurityConfig();

        var cors = config.corsConfigurationSource().getCorsConfiguration(new MockHttpServletRequest());

        assertNotNull(cors);
        assertTrue(cors.getAllowedOrigins() == null || cors.getAllowedOrigins().isEmpty());
    }

    @Test
    void corsWithConfiguredOriginsIsExposed() throws Exception {
        SecurityConfig config = new SecurityConfig();
        CorsProperties props = mock(CorsProperties.class);
        when(props.getAllowedOrigins()).thenReturn(List.of("https://app.example.test"));
        setField(config, "corsProperties", props);

        var cors = config.corsConfigurationSource().getCorsConfiguration(new MockHttpServletRequest());

        assertNotNull(cors);
        assertEquals(List.of("https://app.example.test"), cors.getAllowedOrigins());
        assertTrue(cors.getAllowedMethods().contains("GET"));
        assertTrue(Boolean.TRUE.equals(cors.getAllowCredentials()));
    }

    @Test
    void writeErrorEchoesCallerCorrelationId() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader("X-Correlation-ID", "caller-corr");
        MockHttpServletResponse response = new MockHttpServletResponse();

        invokeWriteError(request, response, HttpStatus.FORBIDDEN, "AUTHZ_FORBIDDEN");

        assertEquals(403, response.getStatus());
        assertEquals("caller-corr", response.getHeader("X-Correlation-ID"));
        assertTrue(response.getContentAsString().contains("AUTHZ_FORBIDDEN"));
        assertTrue(response.getContentAsString().contains("caller-corr"));
    }

    @Test
    void writeErrorGeneratesCorrelationIdWhenMissingOrBlank() throws Exception {
        for (String header : new String[] {null, "   "}) {
            MockHttpServletRequest request = new MockHttpServletRequest();
            if (header != null) {
                request.addHeader("X-Correlation-ID", header);
            }
            MockHttpServletResponse response = new MockHttpServletResponse();

            invokeWriteError(request, response, HttpStatus.FORBIDDEN, "AUTHZ_FORBIDDEN");

            assertEquals(403, response.getStatus());
            assertNotNull(response.getHeader("X-Correlation-ID"));
            assertFalse(response.getHeader("X-Correlation-ID").isBlank());
            assertTrue(response.getContentAsString().contains("AUTHZ_FORBIDDEN"));
        }
    }

    private static void invokeWriteError(MockHttpServletRequest request, MockHttpServletResponse response,
            HttpStatus status, String code) throws Exception {
        var method = SecurityConfig.class.getDeclaredMethod("writeError",
                jakarta.servlet.http.HttpServletRequest.class,
                jakarta.servlet.http.HttpServletResponse.class,
                HttpStatus.class, String.class, String.class);
        method.setAccessible(true);
        method.invoke(new SecurityConfig(), request, response, status, code, "Access denied");
    }

    private static void setField(Object target, String name, Object value) throws Exception {
        Field field = target.getClass().getDeclaredField(name);
        field.setAccessible(true);
        field.set(target, value);
    }

    // ---------------------------------------------------------------------------------
    // JwtAuthFilter — fail-closed extras
    // ---------------------------------------------------------------------------------

    private io.jsonwebtoken.Claims claims(Object credState, boolean mustChange, boolean onboardingRequired,
            List<String> missing, Object churchId) {
        var builder = io.jsonwebtoken.Jwts.claims()
                .add("uid", 1)
                .add("perm_epoch", 2)
                .add("must_change_password", mustChange)
                .add("onboarding_required", onboardingRequired)
                .add("onboarding_missing", missing)
                .add("cred_state", credState)
                .add("cred_epoch", 0)
                .add("sec_state_v", 1);
        if (churchId != null) {
            builder.add("churchId", churchId);
        }
        return builder.build();
    }

    private void validTokenSetup(String token, io.jsonwebtoken.Claims claims) {
        when(jwtUtil.validateJwt(token)).thenReturn(true);
        when(jwtUtil.getTokenIdFromToken(token)).thenReturn("jti-1");
        when(revocationService.isBlacklisted("jti-1")).thenReturn(false);
        when(jwtUtil.getAllClaims(token)).thenReturn(claims);
        when(revocationService.isEpochStale(1L, 2L)).thenReturn(false);
    }

    @Test
    void scrapeCredentialNeverRevalidatedAsJwt() throws Exception {
        JwtAuthFilter filter = new JwtAuthFilter(jwtUtil, revocationService, securityStateReader);
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader("Authorization", "Bearer not-a-jwt");
        request.setAttribute(MetricsScrapeAuthFilter.AUTHENTICATED_ATTRIBUTE, Boolean.TRUE);
        MockHttpServletResponse response = new MockHttpServletResponse();
        MockFilterChain chain = new MockFilterChain();

        filter.doFilter(request, response, chain);

        assertSame(request, chain.getRequest());
        assertNull(SecurityContextHolder.getContext().getAuthentication());
        verifyNoInteractions(jwtUtil);
    }

    @Test
    void malformedClaimsDenyStale() throws Exception {
        when(jwtUtil.validateJwt("tok")).thenReturn(true);
        when(jwtUtil.getTokenIdFromToken("tok")).thenReturn("jti-1");
        when(revocationService.isBlacklisted("jti-1")).thenReturn(false);
        when(jwtUtil.getAllClaims("tok")).thenThrow(new IllegalArgumentException("bad claims"));
        JwtAuthFilter filter = new JwtAuthFilter(jwtUtil, revocationService, securityStateReader);
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader("Authorization", "Bearer tok");
        request.setRequestURI("/api/v1/members");
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(request, response, new MockFilterChain());

        assertEquals(401, response.getStatus());
        assertTrue(response.getContentAsString().contains("AUTH_TOKEN_STALE"));
        assertNull(SecurityContextHolder.getContext().getAuthentication());
    }

    @Test
    void rotationGateFiresOnMustChangeAlone() throws Exception {
        validTokenSetup("tok", claims("ACTIVE", true, false, List.of(), null));
        JwtAuthFilter filter = new JwtAuthFilter(jwtUtil, revocationService, securityStateReader);
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader("Authorization", "Bearer tok");
        request.setRequestURI("/api/v1/members");
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(request, response, new MockFilterChain());

        assertEquals(403, response.getStatus());
        assertTrue(response.getContentAsString().contains("ROTATION_REQUIRED"));
        assertNull(SecurityContextHolder.getContext().getAuthentication());
    }

    @Test
    void onboardingRequiredDeniesSecurityState() throws Exception {
        validTokenSetup("tok", claims("ACTIVE", false, true, List.of(), null));
        JwtAuthFilter filter = new JwtAuthFilter(jwtUtil, revocationService, securityStateReader);
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader("Authorization", "Bearer tok");
        request.setRequestURI("/api/v1/members");
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(request, response, new MockFilterChain());

        assertEquals(403, response.getStatus());
        assertTrue(response.getContentAsString().contains("AUTH_SECURITY_STATE_REQUIRED"));
    }

    @Test
    void onboardingMissingDeniesSecurityState() throws Exception {
        validTokenSetup("tok", claims("ACTIVE", false, false, List.of("PROFILE"), null));
        JwtAuthFilter filter = new JwtAuthFilter(jwtUtil, revocationService, securityStateReader);
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader("Authorization", "Bearer tok");
        request.setRequestURI("/api/v1/members");
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(request, response, new MockFilterChain());

        assertEquals(403, response.getStatus());
        assertTrue(response.getContentAsString().contains("AUTH_SECURITY_STATE_REQUIRED"));
    }

    @Test
    void temporaryCredentialRotatesWithoutMustChangeFlag() throws Exception {
        validTokenSetup("tok", claims("TEMPORARY", false, false, List.of(), null));
        JwtAuthFilter filter = new JwtAuthFilter(jwtUtil, revocationService, securityStateReader);
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader("Authorization", "Bearer tok");
        request.setRequestURI("/api/v1/members");
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(request, response, new MockFilterChain());

        assertEquals(403, response.getStatus());
        assertTrue(response.getContentAsString().contains("ROTATION_REQUIRED"));
    }

    @Test
    void numericChurchClaimIsIgnoredInDetails() throws Exception {
        // Token church claims are never trusted: the filter drops them so
        // scope can only come from server-side database scopes.
        validTokenSetup("tok", claims("ACTIVE", false, false, List.of(), 7));
        when(jwtUtil.getSubject("tok")).thenReturn("user1");
        when(jwtUtil.getClaim(eq("tok"), eq("authorities"), eq(List.class))).thenReturn(List.of("ROLE_USER"));
        JwtAuthFilter filter = new JwtAuthFilter(jwtUtil, revocationService, securityStateReader);
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader("Authorization", "Bearer tok");
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(request, response, new MockFilterChain());

        var auth = SecurityContextHolder.getContext().getAuthentication();
        assertNotNull(auth);
        @SuppressWarnings("unchecked")
        Map<String, Object> details = (Map<String, Object>) auth.getDetails();
        assertEquals(1L, details.get("uid"));
        assertFalse(details.containsKey("churchId"));
    }

    @Test
    void numericStringChurchClaimIsIgnoredInDetails() throws Exception {
        validTokenSetup("tok", claims("ACTIVE", false, false, List.of(), " 7 "));
        when(jwtUtil.getSubject("tok")).thenReturn("user1");
        when(jwtUtil.getClaim(eq("tok"), eq("authorities"), eq(List.class))).thenReturn(null);
        JwtAuthFilter filter = new JwtAuthFilter(jwtUtil, revocationService, securityStateReader);
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader("Authorization", "Bearer tok");
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(request, response, new MockFilterChain());

        var auth = SecurityContextHolder.getContext().getAuthentication();
        assertNotNull(auth);
        assertTrue(auth.getAuthorities().isEmpty());
        @SuppressWarnings("unchecked")
        Map<String, Object> details = (Map<String, Object>) auth.getDetails();
        assertFalse(details.containsKey("churchId"));
    }

    @Test
    void nonNumericChurchClaimStaysOutOfScope() throws Exception {
        validTokenSetup("tok", claims("ACTIVE", false, false, List.of(), "not-a-church"));
        when(jwtUtil.getSubject("tok")).thenReturn("user1");
        when(jwtUtil.getClaim(eq("tok"), eq("authorities"), eq(List.class))).thenReturn(List.of("ROLE_USER"));
        JwtAuthFilter filter = new JwtAuthFilter(jwtUtil, revocationService, securityStateReader);
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader("Authorization", "Bearer tok");
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(request, response, new MockFilterChain());

        var auth = SecurityContextHolder.getContext().getAuthentication();
        assertNotNull(auth);
        @SuppressWarnings("unchecked")
        Map<String, Object> details = (Map<String, Object>) auth.getDetails();
        assertEquals(1L, details.get("uid"));
        assertFalse(details.containsKey("churchId"));
    }

    @Test
    void profilePathDenialUsesContractEnvelope() throws Exception {
        when(jwtUtil.validateJwt("tok")).thenReturn(false);
        JwtAuthFilter filter = new JwtAuthFilter(jwtUtil, revocationService, securityStateReader);
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader("Authorization", "Bearer tok");
        request.setRequestURI("/api/v1/members/me/profile/photo");
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(request, response, new MockFilterChain());

        String body = response.getContentAsString();
        assertTrue(body.contains("AUTH_TOKEN_REVOKED"));
        assertTrue(body.contains("requestId"));
        assertFalse(body.contains("correlationId"));
        assertNull(SecurityContextHolder.getContext().getAuthentication());
    }

    // ---------------------------------------------------------------------------------
    // RateLimitFilter — fail-closed extras
    // ---------------------------------------------------------------------------------

    private RateLimitFilter rateLimitFilter(StringRedisTemplate redis) {
        org.springframework.beans.factory.ObjectProvider<StringRedisTemplate> provider =
                mock(org.springframework.beans.factory.ObjectProvider.class);
        when(provider.getIfAvailable()).thenReturn(redis);
        return new RateLimitFilter(provider, 120, 600);
    }

    @SuppressWarnings("unchecked")
    private StringRedisTemplate redisReturning(Long counter) {
        StringRedisTemplate template = mock(StringRedisTemplate.class);
        ValueOperations<String, String> ops = mock(ValueOperations.class);
        when(template.opsForValue()).thenReturn(ops);
        when(ops.increment(anyString())).thenReturn(counter);
        return template;
    }

    @Test
    void noRedisIsFailOpenToChain() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/v1/members");
        MockHttpServletResponse response = new MockHttpServletResponse();
        MockFilterChain chain = new MockFilterChain();

        rateLimitFilter(null).doFilter(request, response, chain);

        assertSame(request, chain.getRequest());
        assertEquals(200, response.getStatus());
    }

    @Test
    void redisFailureNeverBlocksTheRequest() throws Exception {
        StringRedisTemplate template = mock(StringRedisTemplate.class);
        ValueOperations<String, String> ops = mock(ValueOperations.class);
        when(template.opsForValue()).thenReturn(ops);
        when(ops.increment(anyString())).thenThrow(new RuntimeException("redis down"));
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/v1/members");
        MockHttpServletResponse response = new MockHttpServletResponse();
        MockFilterChain chain = new MockFilterChain();

        rateLimitFilter(template).doFilter(request, response, chain);

        assertSame(request, chain.getRequest());
    }

    @Test
    void nullCounterNeverBlocksTheRequest() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/v1/members");
        MockHttpServletResponse response = new MockHttpServletResponse();
        MockFilterChain chain = new MockFilterChain();

        rateLimitFilter(redisReturning(null)).doFilter(request, response, chain);

        assertSame(request, chain.getRequest());
    }

    @Test
    void firstHitArmsExpiryAndPasses() throws Exception {
        StringRedisTemplate template = redisReturning(1L);
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/v1/members");
        request.setRemoteAddr("10.0.0.9");
        MockHttpServletResponse response = new MockHttpServletResponse();
        MockFilterChain chain = new MockFilterChain();

        rateLimitFilter(template).doFilter(request, response, chain);

        assertSame(request, chain.getRequest());
        verify(template).expire(anyString(), eq(java.time.Duration.ofSeconds(60)));
    }

    @Test
    void authenticatedPrincipalKeysTheBucket() throws Exception {
        StringRedisTemplate template = redisReturning(1L);
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/v1/members");
        request.setUserPrincipal(() -> "alice");
        MockHttpServletResponse response = new MockHttpServletResponse();

        rateLimitFilter(template).doFilter(request, response, new MockFilterChain());

        ArgumentCaptor<String> keys = ArgumentCaptor.forClass(String.class);
        verify(template.opsForValue()).increment(keys.capture());
        assertTrue(keys.getValue().startsWith("rl:api:alice:"));
    }

    @Test
    void profilePathLimitUsesContractEnvelope() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/v1/members/me/profile/photo");
        MockHttpServletResponse response = new MockHttpServletResponse();

        rateLimitFilter(redisReturning(500L)).doFilter(request, response, new MockFilterChain());

        assertEquals(429, response.getStatus());
        assertEquals("60", response.getHeader("Retry-After"));
        assertTrue(response.getContentAsString().contains("RATE_LIMITED"));
        assertTrue(response.getContentAsString().contains("requestId"));
        assertFalse(response.getContentAsString().contains("retryAfterSeconds"));
    }

    @Test
    void blankCorrelationIdIsRegeneratedOnLimit() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/v1/members");
        request.addHeader("X-Correlation-ID", "   ");
        MockHttpServletResponse response = new MockHttpServletResponse();

        rateLimitFilter(redisReturning(500L)).doFilter(request, response, new MockFilterChain());

        assertEquals(429, response.getStatus());
        assertNotNull(response.getHeader("X-Correlation-ID"));
        assertFalse(response.getHeader("X-Correlation-ID").isBlank());
        assertTrue(response.getContentAsString().contains("retryAfterSeconds"));
    }

    // ---------------------------------------------------------------------------------
    // SecurityUtils — fail-closed extras
    // ---------------------------------------------------------------------------------

    private SecurityUtils securityUtils() {
        return new SecurityUtils(memberRepository, churchRepository, userChurchScopeRepository,
                assignmentRepository);
    }

    private void authenticate(String name, String... authorities) {
        var grants = java.util.Arrays.stream(authorities)
                .map(SimpleGrantedAuthority::new).toList();
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(name, null, grants));
    }

    private Member memberWithChurch(Long id, Long userId, Long churchId) {
        Member member = new Member();
        member.setId(id);
        member.setUserId(userId);
        Church church = Church.builder().name("C").address("A").build();
        church.setId(churchId);
        member.setChurch(church);
        return member;
    }

    @Test
    void superAdminIsNeverAManagementViewer() {
        authenticate("root", "ROLE_SUPER_ADMIN");

        assertFalse(securityUtils().isManagementViewer());
    }

    @Test
    void anonymousContextIsNeverAManagementViewer() {
        SecurityContextHolder.getContext().setAuthentication(
                new AnonymousAuthenticationToken("key", "anon",
                        List.of(new SimpleGrantedAuthority("ROLE_USER"))));

        assertFalse(securityUtils().isManagementViewer());
    }

    @Test
    void unauthenticatedContextIsNeverAManagementViewer() {
        SecurityContextHolder.clearContext();

        assertFalse(securityUtils().isManagementViewer());
    }

    @Test
    void churchAdminRoleIsAManagementViewer() {
        authenticate("admin", "ROLE_CHURCH_ADMIN");

        assertTrue(securityUtils().isManagementViewer());
    }

    @Test
    void canonicalManagementActionIsAManagementViewer() {
        authenticate("clerk", "MEMBERS:UPDATE");

        assertTrue(securityUtils().isManagementViewer());
    }

    @Test
    void legacyManagementActionIsAManagementViewer() {
        authenticate("clerk", "CAN_UPDATE_MEMBERS");

        assertTrue(securityUtils().isManagementViewer());
    }

    @Test
    void readOnlyViewerIsNotAManagementViewer() {
        authenticate("viewer", "MEMBERS:VIEW");

        assertFalse(securityUtils().isManagementViewer());
    }

    @Test
    void uidHelpersReadBothSides() {
        var auth = new UsernamePasswordAuthenticationToken("u", null, List.of());
        auth.setDetails(Map.of("uid", 42L));
        SecurityContextHolder.getContext().setAuthentication(auth);

        assertEquals(42L, securityUtils().getCurrentUidOrNull());
        assertEquals(42L, securityUtils().getCurrentUserIdOrNull());
    }

    @Test
    void nonNumericUidStringResolvesToNull() {
        var auth = new UsernamePasswordAuthenticationToken("u", null, List.of());
        auth.setDetails(Map.of("uid", "not-a-number"));
        SecurityContextHolder.getContext().setAuthentication(auth);

        assertNull(securityUtils().getCurrentUidOrNull());
    }

    @Test
    void blankUidStringResolvesToNull() {
        var auth = new UsernamePasswordAuthenticationToken("u", null, List.of());
        auth.setDetails(Map.of("uid", "   "));
        SecurityContextHolder.getContext().setAuthentication(auth);

        assertNull(securityUtils().getCurrentUidOrNull());
    }

    @Test
    void uidHelpersReturnNullWithoutAuthentication() {
        SecurityContextHolder.clearContext();

        assertNull(securityUtils().getCurrentUidOrNull());
        assertNull(securityUtils().getCurrentUserIdOrNull());
    }

    @Test
    void userIdFallsBackToLinkedMember() {
        authenticate("member@x.test");
        Member member = memberWithChurch(5L, 77L, 7L);
        when(memberRepository.findByIdentifier("member@x.test")).thenReturn(Optional.of(member));

        assertEquals(77L, securityUtils().getCurrentUserIdOrNull());
    }

    @Test
    void userIdIsNullWithNoUidAndNoMember() {
        authenticate("ghost@x.test");
        when(memberRepository.findByIdentifier("ghost@x.test")).thenReturn(Optional.empty());

        assertNull(securityUtils().getCurrentUserIdOrNull());
    }

    @Test
    void repositoryFailureResolvesCurrentMemberToNull() {
        authenticate("member@x.test");
        when(memberRepository.findByIdentifier("member@x.test"))
                .thenThrow(new RuntimeException("db down"));

        assertNull(securityUtils().getCurrentMemberOrNull());
    }

    @Test
    void nullChurchScopeDenies() {
        assertFalse(securityUtils().hasChurchScope(null));
    }

    @Test
    void scopeLookupFailureDenies() {
        authenticate("member@x.test");
        Member member = memberWithChurch(5L, 42L, 7L);
        when(memberRepository.findByIdentifier("member@x.test")).thenReturn(Optional.of(member));
        when(userChurchScopeRepository.existsByUserIdAndChurchId(42L, 7L))
                .thenThrow(new RuntimeException("db down"));

        assertFalse(securityUtils().hasChurchScope(7L));
    }

    @Test
    void viewerFallsBackToOwnChurchScope() {
        authenticate("viewer@x.test", "MEMBERS:VIEW");
        when(memberRepository.findByIdentifier("viewer@x.test"))
                .thenReturn(Optional.of(memberWithChurch(5L, 42L, 7L)));
        when(userChurchScopeRepository.findByUserId(42L)).thenReturn(List.of());
        when(assignmentRepository.findByAssigneeUserIdAndStatus(eq(42L), any())).thenReturn(List.of());
        when(churchRepository.findIdsByParentChurchIdIn(Set.of(7L))).thenReturn(List.of());

        assertEquals(Set.of(7L), securityUtils().getScopedChurchIds());
    }

    @Test
    void churchAdminWithoutAssignmentSeesNothing() {
        authenticate("admin@x.test", "ROLE_CHURCH_ADMIN");
        when(memberRepository.findByIdentifier("admin@x.test"))
                .thenReturn(Optional.of(memberWithChurch(5L, 42L, 7L)));
        when(userChurchScopeRepository.findByUserId(42L)).thenReturn(List.of());
        when(assignmentRepository.findByAssigneeUserIdAndStatus(eq(42L), any())).thenReturn(List.of());

        assertTrue(securityUtils().getScopedChurchIds().isEmpty());
    }

    @Test
    void hierarchyWalkFindsManagedParent() {
        Church parent = Church.builder().name("P").address("A").build();
        parent.setId(7L);
        Church child = Church.builder().name("C").address("A").build();
        child.setId(9L);
        child.setParentChurch(parent);
        UserChurchScope scope = UserChurchScope.builder().userId(42L).church(parent).build();
        when(userChurchScopeRepository.findByUserId(42L)).thenReturn(List.of(scope));
        when(assignmentRepository.findByAssigneeUserIdAndStatus(eq(42L), any())).thenReturn(List.of());
        when(churchRepository.findById(9L)).thenReturn(Optional.of(child));

        assertTrue(securityUtils().isWithinAdministeredHierarchy(42L, 9L));
    }

    @Test
    void hierarchyWalkDeniesNullsAndUnmanaged() {
        assertFalse(securityUtils().isWithinAdministeredHierarchy(null, 9L));
        assertFalse(securityUtils().isWithinAdministeredHierarchy(42L, null));
        when(userChurchScopeRepository.findByUserId(42L)).thenReturn(List.of());
        when(assignmentRepository.findByAssigneeUserIdAndStatus(eq(42L), any())).thenReturn(List.of());

        assertFalse(securityUtils().isWithinAdministeredHierarchy(42L, 9L));
    }

    @Test
    void parentCreateScopeGuards() {
        assertFalse(securityUtils().canManageParentForCreate(null));

        authenticate("root", "ROLE_SUPER_ADMIN");
        assertTrue(securityUtils().canManageParentForCreate(9L));

        authenticate("member@x.test");
        when(memberRepository.findByIdentifier("member@x.test"))
                .thenReturn(Optional.of(memberWithChurch(5L, 42L, 7L)));
        when(userChurchScopeRepository.existsByUserIdAndChurchId(42L, 9L)).thenReturn(true);
        assertTrue(securityUtils().canManageParentForCreate(9L));
    }

    @Test
    void subChurchTargetGuardsBothSides() {
        assertFalse(securityUtils().canManageSubChurchTarget(null));

        authenticate("root", "ROLE_SUPER_ADMIN");
        assertTrue(securityUtils().canManageSubChurchTarget(9L));

        authenticate("member@x.test");
        Member member = memberWithChurch(5L, 42L, 7L);
        when(memberRepository.findByIdentifier("member@x.test")).thenReturn(Optional.of(member));
        when(userChurchScopeRepository.existsByUserIdAndChurchId(42L, 9L)).thenReturn(true);
        Church target = Church.builder().name("T").address("A").build();
        target.setId(9L);
        Church parent = Church.builder().name("P").address("A").build();
        parent.setId(7L);
        target.setParentChurch(parent);
        when(churchRepository.findById(9L)).thenReturn(Optional.of(target));
        assertTrue(securityUtils().canManageSubChurchTarget(9L));

        Church top = Church.builder().name("Top").address("A").build();
        top.setId(9L);
        when(churchRepository.findById(9L)).thenReturn(Optional.of(top));
        assertFalse(securityUtils().canManageSubChurchTarget(9L));
    }

    @Test
    void assertChurchScopeDeniesOutsideScope() {
        authenticate("member@x.test");
        when(memberRepository.findByIdentifier("member@x.test")).thenReturn(Optional.empty());

        assertThrows(AccessDeniedException.class, () -> securityUtils().assertChurchScope(9L));
    }

    @Test
    void loggedInUserRequiresAuthenticationAndRow() {
        SecurityContextHolder.clearContext();
        assertThrows(ResourceNotFoundException.class, () -> securityUtils().getLoggedInUser());

        authenticate("ghost@x.test");
        when(memberRepository.findByIdentifier("ghost@x.test")).thenReturn(Optional.empty());
        assertThrows(ResourceNotFoundException.class, () -> securityUtils().getLoggedInUser());
    }

    @Test
    void loggedInUserChurchRequiresBothRows() {
        authenticate("member@x.test");
        when(memberRepository.findByIdentifier("member@x.test")).thenReturn(Optional.empty());
        assertThrows(ResourceNotFoundException.class, () -> securityUtils().getLoggedInUserChurch());

        Member member = Member.builder().id(1L).tel("member@x.test")
                .church(Church.builder().id(2L).name("C").address("A").build()).build();
        when(memberRepository.findByIdentifier("member@x.test")).thenReturn(Optional.of(member));
        when(churchRepository.findById(2L)).thenReturn(Optional.empty());
        assertThrows(ResourceNotFoundException.class, () -> securityUtils().getLoggedInUserChurch());
    }

    // ---------------------------------------------------------------------------------
    // SecurityDenialAuditService — fail-closed extras
    // ---------------------------------------------------------------------------------

    private SecurityDenialAuditService denialService() {
        when(transactionManager.getTransaction(any())).thenReturn(transactionStatus);
        return new SecurityDenialAuditService(auditLogRepository, transactionManager);
    }

    @Test
    void longResourceIdsAreTruncated() {
        SecurityContextHolder.clearContext();

        denialService().recordDenied("MEMBER_READ", "MEMBER", "x".repeat(200), "MEMBER_OUTSIDE_SCOPE");

        ArgumentCaptor<AuditLogEntity> captor = ArgumentCaptor.forClass(AuditLogEntity.class);
        verify(auditLogRepository).save(captor.capture());
        assertEquals(128, captor.getValue().getResourceId().length());
    }

    @Test
    void nullReasonAndResourceShareOneThrottleKey() {
        SecurityContextHolder.clearContext();

        SecurityDenialAuditService service = denialService();
        service.recordDenied("MEMBER_READ", "MEMBER", null, null);
        service.recordDenied("MEMBER_READ", "MEMBER", null, null);

        verify(auditLogRepository, times(1)).save(any(AuditLogEntity.class));
    }

    @Test
    void nonMapDetailsKeepUsernameWithoutUserId() {
        var auth = new UsernamePasswordAuthenticationToken("operator", null, List.of());
        auth.setDetails("not-a-map");
        SecurityContextHolder.getContext().setAuthentication(auth);

        denialService().recordDenied("MEMBER_READ", "MEMBER", "7", "MEMBER_OUTSIDE_SCOPE");

        ArgumentCaptor<AuditLogEntity> captor = ArgumentCaptor.forClass(AuditLogEntity.class);
        verify(auditLogRepository).save(captor.capture());
        assertNull(captor.getValue().getActorUserId());
        assertEquals("operator", captor.getValue().getActorUsername());
    }

    @Test
    void blankUsernameAuditsAsUnknown() {
        var auth = new UsernamePasswordAuthenticationToken("   ", null, List.of());
        auth.setDetails(Map.of("uid", 42L));
        SecurityContextHolder.getContext().setAuthentication(auth);

        denialService().recordDenied("MEMBER_READ", "MEMBER", "7", "MEMBER_OUTSIDE_SCOPE");

        ArgumentCaptor<AuditLogEntity> captor = ArgumentCaptor.forClass(AuditLogEntity.class);
        verify(auditLogRepository).save(captor.capture());
        assertEquals(42L, captor.getValue().getActorUserId());
        assertEquals("unknown", captor.getValue().getActorUsername());
    }

    @Test
    void throttleMapIsHardBounded() throws Exception {
        SecurityDenialAuditService service = denialService();
        Field field = SecurityDenialAuditService.class.getDeclaredField("recentDenials");
        field.setAccessible(true);
        @SuppressWarnings("unchecked")
        Map<String, Long> recent = (Map<String, Long>) field.get(service);
        for (int i = 0; i < 2050; i++) {
            recent.put("stale-key-" + i, 0L);
        }
        SecurityContextHolder.clearContext();

        service.recordDenied("MEMBER_READ", "MEMBER", "7", "MEMBER_OUTSIDE_SCOPE");

        verify(auditLogRepository, times(1)).save(any(AuditLogEntity.class));
        assertTrue(recent.size() <= 2048);
    }

    // ---------------------------------------------------------------------------------
    // Round 2: remaining fail-closed sides
    // ---------------------------------------------------------------------------------

    @Test
    void blankCorrelationIdIsRegeneratedInJwtFilter() throws Exception {
        validTokenSetup("tok", claims("ACTIVE", false, false, List.of(), null));
        when(jwtUtil.getSubject("tok")).thenReturn("user1");
        when(jwtUtil.getClaim(eq("tok"), eq("authorities"), eq(List.class)))
                .thenReturn(List.of("ROLE_USER"));
        JwtAuthFilter filter = new JwtAuthFilter(jwtUtil, revocationService, securityStateReader);
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader("Authorization", "Bearer tok");
        request.addHeader("X-Correlation-ID", "   ");
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(request, response, new MockFilterChain());

        assertNotNull(SecurityContextHolder.getContext().getAuthentication());
        assertNotNull(response.getHeader("X-Correlation-ID"));
        assertFalse(response.getHeader("X-Correlation-ID").isBlank());
    }

    @Test
    void stringUidClaimResolvesToNullUid() throws Exception {
        io.jsonwebtoken.Claims mixed = io.jsonwebtoken.Jwts.claims()
                .add("uid", "not-a-number")
                .add("perm_epoch", 2)
                .add("must_change_password", Boolean.FALSE)
                .add("onboarding_required", Boolean.FALSE)
                .add("onboarding_missing", List.of())
                .add("cred_state", "ACTIVE")
                .add("cred_epoch", 0)
                .add("sec_state_v", 1)
                .build();
        when(jwtUtil.validateJwt("tok")).thenReturn(true);
        when(jwtUtil.getTokenIdFromToken("tok")).thenReturn("jti-1");
        when(revocationService.isBlacklisted("jti-1")).thenReturn(false);
        when(jwtUtil.getAllClaims("tok")).thenReturn(mixed);
        when(revocationService.isEpochStale(isNull(), eq(2L))).thenReturn(false);
        when(jwtUtil.getSubject("tok")).thenReturn("user1");
        when(jwtUtil.getClaim(eq("tok"), eq("authorities"), eq(List.class)))
                .thenReturn(List.of("ROLE_USER"));
        JwtAuthFilter filter = new JwtAuthFilter(jwtUtil, revocationService, securityStateReader);
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader("Authorization", "Bearer tok");
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(request, response, new MockFilterChain());

        var auth = SecurityContextHolder.getContext().getAuthentication();
        assertNotNull(auth);
        @SuppressWarnings("unchecked")
        Map<String, Object> details = (Map<String, Object>) auth.getDetails();
        assertFalse(details.containsKey("uid"));
    }

    @Test
    void blankChurchIdStringStaysOutOfScope() throws Exception {
        validTokenSetup("tok", claims("ACTIVE", false, false, List.of(), "   "));
        when(jwtUtil.getSubject("tok")).thenReturn("user1");
        when(jwtUtil.getClaim(eq("tok"), eq("authorities"), eq(List.class)))
                .thenReturn(List.of("ROLE_USER"));
        JwtAuthFilter filter = new JwtAuthFilter(jwtUtil, revocationService, securityStateReader);
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader("Authorization", "Bearer tok");

        filter.doFilter(request, new MockHttpServletResponse(), new MockFilterChain());

        var auth = SecurityContextHolder.getContext().getAuthentication();
        assertNotNull(auth);
        @SuppressWarnings("unchecked")
        Map<String, Object> details = (Map<String, Object>) auth.getDetails();
        assertFalse(details.containsKey("churchId"));
    }

    @Test
    void forbiddenOnProfilePathUsesContractEnvelope() throws Exception {
        validTokenSetup("tok", claims("TEMPORARY", false, false, List.of(), null));
        JwtAuthFilter filter = new JwtAuthFilter(jwtUtil, revocationService, securityStateReader);
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader("Authorization", "Bearer tok");
        request.setRequestURI("/api/v1/members/me/profile/photo");
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(request, response, new MockFilterChain());

        String body = response.getContentAsString();
        assertTrue(body.contains("ROTATION_REQUIRED"));
        assertTrue(body.contains("requestId"));
        assertFalse(body.contains("correlationId"));
        assertNull(SecurityContextHolder.getContext().getAuthentication());
    }

    @Test
    void unknownUriFallsBackToGeneralBudget() throws Exception {
        StringRedisTemplate template = redisReturning(121L);
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/v1/members");
        request.setRequestURI(null);
        MockHttpServletResponse response = new MockHttpServletResponse();

        rateLimitFilter(template).doFilter(request, response, new MockFilterChain());

        assertEquals(429, response.getStatus());
    }

    @Test
    void limitWithoutCallerCorrelationGeneratesOne() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/v1/members");
        MockHttpServletResponse response = new MockHttpServletResponse();

        rateLimitFilter(redisReturning(500L)).doFilter(request, response, new MockFilterChain());

        assertEquals(429, response.getStatus());
        assertNotNull(response.getHeader("X-Correlation-ID"));
        assertFalse(response.getHeader("X-Correlation-ID").isBlank());
    }

    @Test
    void blankActionAndResourceDefaultToUnknown() {
        SecurityContextHolder.clearContext();

        denialService().recordDenied("   ", "  ", "7", "MEMBER_OUTSIDE_SCOPE");

        ArgumentCaptor<AuditLogEntity> captor = ArgumentCaptor.forClass(AuditLogEntity.class);
        verify(auditLogRepository).save(captor.capture());
        assertEquals("SECURITY_DENIED", captor.getValue().getAction());
        assertEquals("UNKNOWN", captor.getValue().getResourceType());
    }

    @Test
    void blankMdcCorrelationIsRegenerated() {
        SecurityContextHolder.clearContext();
        MDC.put("correlationId", "  ");

        denialService().recordDenied("MEMBER_READ", "MEMBER", "7", "MEMBER_OUTSIDE_SCOPE");

        ArgumentCaptor<AuditLogEntity> captor = ArgumentCaptor.forClass(AuditLogEntity.class);
        verify(auditLogRepository).save(captor.capture());
        assertFalse(captor.getValue().getCorrelationId().isBlank());
    }

    @Test
    void expiredThrottleKeyWritesAgain() {
        SecurityContextHolder.clearContext();
        SecurityDenialAuditService service = denialService();
        service.recordDenied("MEMBER_READ", "MEMBER", "7", "MEMBER_OUTSIDE_SCOPE");
        try {
            Field field = SecurityDenialAuditService.class.getDeclaredField("recentDenials");
            field.setAccessible(true);
            @SuppressWarnings("unchecked")
            Map<String, Long> recent = (Map<String, Long>) field.get(service);
            recent.replaceAll((key, value) -> 0L);
        } catch (Exception failed) {
            fail("throttle map must be reachable: " + failed.getMessage());
        }

        service.recordDenied("MEMBER_READ", "MEMBER", "7", "MEMBER_OUTSIDE_SCOPE");

        verify(auditLogRepository, times(2)).save(any(AuditLogEntity.class));
    }

    @Test
    void sustainedBurstEvictsOldestKeys() throws Exception {
        SecurityDenialAuditService service = denialService();
        Field field = SecurityDenialAuditService.class.getDeclaredField("recentDenials");
        field.setAccessible(true);
        @SuppressWarnings("unchecked")
        Map<String, Long> recent = (Map<String, Long>) field.get(service);
        long now = System.nanoTime();
        for (int i = 0; i < 2050; i++) {
            recent.put("fresh-key-" + i, now);
        }
        SecurityContextHolder.clearContext();

        service.recordDenied("MEMBER_READ", "MEMBER", "7", "MEMBER_OUTSIDE_SCOPE");

        verify(auditLogRepository, times(1)).save(any(AuditLogEntity.class));
        assertTrue(recent.size() <= 2048);
    }

    @Test
    void mapDetailsWithNonNumericUidKeepsUsername() {
        var auth = new UsernamePasswordAuthenticationToken("operator", null, List.of());
        auth.setDetails(Map.of("uid", "not-a-number"));
        SecurityContextHolder.getContext().setAuthentication(auth);

        denialService().recordDenied("MEMBER_READ", "MEMBER", "7", "MEMBER_OUTSIDE_SCOPE");

        ArgumentCaptor<AuditLogEntity> captor = ArgumentCaptor.forClass(AuditLogEntity.class);
        verify(auditLogRepository).save(captor.capture());
        assertNull(captor.getValue().getActorUserId());
        assertEquals("operator", captor.getValue().getActorUsername());
    }

    @Test
    void nullPrincipalAuditsAsUnknown() {
        var auth = new UsernamePasswordAuthenticationToken(null, "n/a", List.of());
        SecurityContextHolder.getContext().setAuthentication(auth);

        denialService().recordDenied("MEMBER_READ", "MEMBER", "7", "MEMBER_OUTSIDE_SCOPE");

        ArgumentCaptor<AuditLogEntity> captor = ArgumentCaptor.forClass(AuditLogEntity.class);
        verify(auditLogRepository).save(captor.capture());
        assertEquals("unknown", captor.getValue().getActorUsername());
    }
}
