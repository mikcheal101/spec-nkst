package contrib.unit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import contrib.config.ErrorHandler;
import contrib.controller.CallerBinding;
import contrib.domain.ContributionChannel;
import contrib.security.ScopeResolver;
import java.security.Principal;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;

// Unit checks for CallerBinding: server-side caller binding and fail-closed parsing.
class CallerBindingTest {

  private static final String UUID_PATTERN =
      "[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}";

  @BeforeEach
  void enableTestTokens() {
    CallerBinding.setTestTokensEnabled(true);
  }

  @AfterEach
  void disableTestTokens() {
    CallerBinding.setTestTokensEnabled(false);
  }

  private static ScopeResolver.VerifiedCaller verified(String subject, Set<String> churches,
      boolean verified) {
    return new ScopeResolver.VerifiedCaller(subject, churches, verified);
  }

  private static Authentication authentication(String name, boolean authenticated) {
    Authentication auth = mock(Authentication.class);
    when(auth.getName()).thenReturn(name);
    when(auth.isAuthenticated()).thenReturn(authenticated);
    return auth;
  }

  private static Principal principal(String name) {
    return () -> name;
  }

  @Test
  void documentedTokens_bindServerSideCallers() {
    ScopeResolver.VerifiedCaller member =
        CallerBinding.caller(null, "test-member-token");
    assertEquals("member-1", member.subject());
    assertEquals(Set.of("1"), member.churchIds());
    assertTrue(member.verified());

    ScopeResolver.VerifiedCaller admin =
        CallerBinding.caller(null, "Bearer test-admin-token");
    assertEquals("admin-1", admin.subject());
    assertEquals(Set.of("1"), admin.churchIds());

    ScopeResolver.VerifiedCaller root =
        CallerBinding.caller(null, "bearer   test-super-admin-token  ");
    assertEquals("root-1", root.subject());
    assertTrue(root.churchIds().isEmpty());

    assertEquals("member-1",
        CallerBinding.caller(null, "  Bearer   test-member-token ").subject());
  }

  @Test
  void unknownOrBlankToken_fallsBackToPrincipal() {
    assertEquals("member-2", CallerBinding.caller(principal("member-2"), null).subject());
    assertEquals("member-2", CallerBinding.caller(principal("member-2"), "   ").subject());
    assertEquals("member-2",
        CallerBinding.caller(principal("member-2"), "Bearer unknown-token").subject());
    assertEquals("member-2",
        CallerBinding.caller(principal("member-2"), "Basic abc").subject());
    assertEquals("member-2",
        CallerBinding.caller(principal("member-2"), "BearerX").subject());
  }

  @Test
  void missingOrBlankPrincipal_failsClosed() {
    assertThrows(ErrorHandler.NoIdentityException.class,
        () -> CallerBinding.caller(null, null));
    assertThrows(ErrorHandler.NoIdentityException.class,
        () -> CallerBinding.caller(principal(null), null));
    assertThrows(ErrorHandler.NoIdentityException.class,
        () -> CallerBinding.caller(principal("   "), "unknown-token"));
  }

  @Test
  void plainPrincipal_bindsTrimmedNameWithoutChurches() {
    ScopeResolver.VerifiedCaller caller =
        CallerBinding.caller(principal("  member-3  "), null);
    assertEquals("member-3", caller.subject());
    assertTrue(caller.churchIds().isEmpty());
    assertTrue(caller.verified());
  }

  @Test
  void authentication_collectsAuthoritiesAndDetails() {
    Authentication auth = authentication(" admin-1 ", true);
    GrantedAuthority blankAuthority = mock(GrantedAuthority.class);
    when(blankAuthority.getAuthority()).thenReturn("   ");
    doReturn(Arrays.asList(
        new SimpleGrantedAuthority("ROLE_CHURCH_7"),
        new SimpleGrantedAuthority("ROLE_MEMBER_9"),
        new SimpleGrantedAuthority("ROLE_CHURCH_ADMIN"),
        new SimpleGrantedAuthority("CHURCH_5"),
        new SimpleGrantedAuthority("ROLE_MEMBER_X"),
        new SimpleGrantedAuthority("ROLE_ADMIN"),
        blankAuthority,
        null)).when(auth).getAuthorities();
    Map<String, Object> details = new HashMap<>();
    details.put("churchIds", Arrays.asList(" 11 ", null, "", "12"));
    details.put("churchId", " 13 ");
    details.put("church_id", null);
    details.put("church", "  ");
    when(auth.getDetails()).thenReturn(details);

    ScopeResolver.VerifiedCaller caller = CallerBinding.caller(auth, null);

    assertEquals("admin-1", caller.subject());
    assertEquals(Set.of("5", "7", "9", "11", "12", "13"), caller.churchIds());
    assertTrue(caller.verified());
  }

  @Test
  void authentication_toleratesNullAuthoritiesAndNonMapDetails() {
    Authentication auth = authentication("member-4", true);
    when(auth.getAuthorities()).thenReturn(null);
    when(auth.getDetails()).thenReturn("opaque-details");

    ScopeResolver.VerifiedCaller caller = CallerBinding.caller(auth, null);

    assertEquals("member-4", caller.subject());
    assertTrue(caller.churchIds().isEmpty());
  }

  @Test
  void detailsWithNonCollectionChurchIds_isIgnored() {
    Authentication auth = authentication("member-6", true);
    when(auth.getAuthorities()).thenReturn(List.of());
    Map<String, Object> details = new HashMap<>();
    details.put("churchIds", " 21 ");
    when(auth.getDetails()).thenReturn(details);

    assertTrue(CallerBinding.caller(auth, null).churchIds().isEmpty());
  }

  @Test
  void unauthenticatedToken_isCarriedThroughAsUnverified() {
    Authentication auth = authentication("member-5", false);
    when(auth.getAuthorities()).thenReturn(List.of());

    ScopeResolver.VerifiedCaller caller = CallerBinding.caller(auth, null);

    assertEquals("member-5", caller.subject());
    assertTrue(!caller.verified());
  }

  @Test
  void scopeOf_resolvesSingleChurchOrFailsClosed() {
    assertEquals(7L, CallerBinding.scopeOf(verified("admin-1", Set.of("7"), true)));
    assertThrows(ErrorHandler.ForbiddenException.class,
        () -> CallerBinding.scopeOf(verified("admin-1", Set.of("7", "8"), true)));
    assertThrows(ErrorHandler.ForbiddenException.class,
        () -> CallerBinding.scopeOf(verified("admin-1", Set.of(), true)));
    assertThrows(ErrorHandler.ForbiddenException.class,
        () -> CallerBinding.scopeOf(verified("admin-1", Set.of("abc"), true)));
    assertThrows(ErrorHandler.ForbiddenException.class,
        () -> CallerBinding.scopeOf(verified("admin-1", Set.of("  "), true)));
    assertThrows(ErrorHandler.ForbiddenException.class,
        () -> CallerBinding.scopeOf(verified("admin-1", Set.of("7"), false)));
    assertThrows(ErrorHandler.ForbiddenException.class,
        () -> CallerBinding.scopeOf(null));
  }

  @Test
  void memberOf_acceptsCanonicalSubjectsOnly() {
    assertEquals(1L, CallerBinding.memberOf(verified("member-1", Set.of(), true)));
    assertEquals(42L, CallerBinding.memberOf(verified("member-42", Set.of(), true)));
    assertEquals(7L, CallerBinding.memberOf(verified("7", Set.of(), true)));
    assertEquals(1L, CallerBinding.memberOf(verified("  member-1  ", Set.of(), true)));
    assertThrows(ErrorHandler.ForbiddenException.class,
        () -> CallerBinding.memberOf(verified("member-", Set.of(), true)));
    assertThrows(ErrorHandler.ForbiddenException.class,
        () -> CallerBinding.memberOf(verified("abc", Set.of(), true)));
    assertThrows(ErrorHandler.ForbiddenException.class,
        () -> CallerBinding.memberOf(verified("99999999999999999999999999", Set.of(), true)));
    assertThrows(ErrorHandler.ForbiddenException.class,
        () -> CallerBinding.memberOf(verified("a1b2", Set.of(), true)));
    assertThrows(ErrorHandler.ForbiddenException.class,
        () -> CallerBinding.memberOf(verified("member-1x", Set.of(), true)));
    assertThrows(ErrorHandler.ForbiddenException.class,
        () -> CallerBinding.memberOf(verified("admin-1", Set.of(), true)));
    assertThrows(ErrorHandler.ForbiddenException.class,
        () -> CallerBinding.memberOf(verified("1-2", Set.of(), true)));
    assertThrows(ErrorHandler.ForbiddenException.class,
        () -> CallerBinding.memberOf(verified(null, Set.of(), true)));
    assertThrows(ErrorHandler.ForbiddenException.class, () -> CallerBinding.memberOf(null));
  }

  @Test
  void asId_parsesOrFailsClosed() {
    assertEquals(7L, CallerBinding.asId("7"));
    assertEquals(8L, CallerBinding.asId(" 8 "));
    assertThrows(ErrorHandler.ForbiddenException.class, () -> CallerBinding.asId(null));
    assertThrows(ErrorHandler.ForbiddenException.class, () -> CallerBinding.asId(""));
    assertThrows(ErrorHandler.ForbiddenException.class, () -> CallerBinding.asId("abc"));
    assertThrows(ErrorHandler.ForbiddenException.class,
        () -> CallerBinding.asId("99999999999999999999999999"));
  }

  @Test
  void asLong_parsesNumbersOrRejectsWithField() {
    assertEquals(5L, CallerBinding.asLong(5, "amount"));
    assertEquals(6L, CallerBinding.asLong(6L, "amount"));
    assertEquals(7L, CallerBinding.asLong(" 7 ", "amount"));

    ErrorHandler.ValidationFailedException badText = assertThrows(
        ErrorHandler.ValidationFailedException.class,
        () -> CallerBinding.asLong("abc", "amount"));
    assertEquals("amount", badText.fieldName());
    assertThrows(ErrorHandler.ValidationFailedException.class,
        () -> CallerBinding.asLong("", "amount"));
    assertThrows(ErrorHandler.ValidationFailedException.class,
        () -> CallerBinding.asLong(null, "amount"));
  }

  @Test
  void asString_mapsNullsAndValues() {
    assertNull(CallerBinding.asString(null));
    assertEquals("x", CallerBinding.asString("x"));
    assertEquals("5", CallerBinding.asString(5));
  }

  @Test
  void asChannel_parsesKnownChannelsOrDefaults() {
    assertEquals(ContributionChannel.PAYSTACK_CHECKOUT, CallerBinding.asChannel(null));
    assertEquals(ContributionChannel.PAYSTACK_CHECKOUT, CallerBinding.asChannel("  "));
    assertEquals(ContributionChannel.PAYSTACK_CHECKOUT,
        CallerBinding.asChannel("paystack_checkout"));
    assertEquals(ContributionChannel.DEDICATED_VIRTUAL_ACCOUNT,
        CallerBinding.asChannel(" dedicated_virtual_account "));
    ErrorHandler.ValidationFailedException bad = assertThrows(
        ErrorHandler.ValidationFailedException.class,
        () -> CallerBinding.asChannel("cash"));
    assertEquals("channel", bad.fieldName());
  }

  @Test
  void correlationOf_neverDerivesFromAuthorization() {
    MockHttpServletRequest request = new MockHttpServletRequest();
    request.addHeader("X-Correlation-Id", "corr-123");
    assertEquals("corr-123", CallerBinding.correlationOf(request));

    assertTrue(CallerBinding.correlationOf(new MockHttpServletRequest()).matches(UUID_PATTERN));

    MockHttpServletRequest hostile = new MockHttpServletRequest();
    hostile.addHeader("X-Correlation-Id", "Bearer test-member-token");
    assertTrue(CallerBinding.correlationOf(hostile).matches(UUID_PATTERN));

    MockHttpServletRequest invalid = new MockHttpServletRequest();
    invalid.addHeader("X-Correlation-Id", "not valid!");
    assertTrue(CallerBinding.correlationOf(invalid).matches(UUID_PATTERN));

    MockHttpServletRequest oversized = new MockHttpServletRequest();
    oversized.addHeader("X-Correlation-Id", "x".repeat(65));
    assertTrue(CallerBinding.correlationOf(oversized).matches(UUID_PATTERN));
  }
}
