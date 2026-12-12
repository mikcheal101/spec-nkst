package contrib.controller;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import contrib.config.ErrorHandler;
import contrib.domain.ContributionCategory;
import contrib.service.CategoryService;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.TestingAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;

// Thin admin surface: token/authentication resolution, role sorting, and
// presentation. CategoryService is mocked; its rules live in service tests.
class AdminCategoryControllerTest {

  private CategoryService service;
  private AdminCategoryController controller;

  @BeforeEach
  void setUp() {
    CallerBinding.setTestTokensEnabled(true);
    service = mock(CategoryService.class);
    controller = new AdminCategoryController(service);
  }

  @AfterEach
  void resetTestTokens() {
    CallerBinding.setTestTokensEnabled(false);
  }

  private static void setId(ContributionCategory category, long id) throws Exception {
    var field = ContributionCategory.class.getDeclaredField("id");
    field.setAccessible(true);
    field.set(category, id);
  }

  private static ContributionCategory category(long id, boolean active) throws Exception {
    ContributionCategory category = new ContributionCategory(1L, "Harvest Giving",
        ContributionCategory.CategoryType.CUSTOM_OTHER, ContributionCategory.Currency.NGN,
        active, 100L, 100_000L);
    setId(category, id);
    return category;
  }

  private static Authentication token(String subject, String... authorities) {
    TestingAuthenticationToken token =
        new TestingAuthenticationToken(subject, null, authorities);
    token.setAuthenticated(true);
    return token;
  }

  private static Authentication auth(String subject, boolean authenticated,
      List<GrantedAuthority> authorities) {
    Authentication authentication = mock(Authentication.class);
    when(authentication.getName()).thenReturn(subject);
    when(authentication.isAuthenticated()).thenReturn(authenticated);
    org.mockito.Mockito.doReturn(authorities).when(authentication).getAuthorities();
    return authentication;
  }

  private static GrantedAuthority authority(String value) {
    return () -> value;
  }

  private static AdminCategoryController.CategoryRequest request(
      String name, String type, String currency, Boolean active) {
    return new AdminCategoryController.CategoryRequest(name, type, currency, active);
  }

  @Test
  void createWithBearerTokenReturns201AndPassesContext() throws Exception {
    when(service.create(any(), any(), any(), any(), any())).thenReturn(category(7L, true));

    var response = controller.create(request("Harvest", "custom-other", "NGN", true),
        null, "Bearer test-admin-token", "SETUP");

    assertEquals(HttpStatus.CREATED, response.getStatusCode());
    assertEquals(7L, response.getBody().id());
    assertEquals("custom-other", response.getBody().type());
    assertEquals("NGN", response.getBody().currency());
    assertTrue(response.getBody().active());
    verify(service).create(argThat(c -> "admin-1".equals(c.subject())),
        argThat(r -> r.equals(Set.of("church-admin"))), eq(1L), any(), eq("SETUP"));
  }

  @Test
  void createWithSuperAdminTokenWithoutBearerPrefix() throws Exception {
    when(service.create(any(), any(), any(), any(), any())).thenReturn(category(7L, true));

    controller.create(request("Offering", "offering", "USD", null), null,
        "test-super-admin-token", null);

    verify(service).create(any(), argThat(r -> r.contains("super-admin")), eq(1L),
        any(), isNull());
  }

  @Test
  void memberBearerTokenIsForbiddenBeforeService() {
    assertThrows(ErrorHandler.ForbiddenException.class,
        () -> controller.list(null, "Bearer test-member-token"));
    verify(service, never()).list(any(), any(), any(), any());
  }

  @Test
  void unknownBearerTokenResolvesVerifiedAuthentication() {
    when(service.list(any(), any(), any(), any())).thenReturn(List.of());

    controller.list(token("admin-9", "ROLE_CHURCH_9", "ROLE_CHURCH_ADMIN"),
        "Bearer unknown-token");

    verify(service).list(any(), any(), eq(9L), isNull());
  }

  @Test
  void blankOrMissingAuthorizationUsesAuthentication() {
    when(service.list(any(), any(), any(), any())).thenReturn(List.of());
    Authentication admin = token("admin-7", "ROLE_CHURCH_7", "ROLE_CHURCH_ADMIN");

    controller.list(admin, "   ");
    controller.list(admin, null);

    verify(service, times(2)).list(any(), any(), eq(7L), isNull());
  }

  @Test
  void listPresentsCanonicalCodesAndNullEnums() throws Exception {
    ContributionCategory bare = mock(ContributionCategory.class);
    when(bare.getType()).thenReturn(null);
    when(bare.getCurrency()).thenReturn(null);
    when(service.list(any(), any(), any(), any()))
        .thenReturn(List.of(category(7L, true), bare));

    var response = controller.list(null, "Bearer test-admin-token");

    assertEquals(HttpStatus.OK, response.getStatusCode());
    assertEquals(2, response.getBody().size());
    assertEquals("custom-other", response.getBody().get(0).type());
    assertEquals("NGN", response.getBody().get(0).currency());
    assertNull(response.getBody().get(1).type());
    assertNull(response.getBody().get(1).currency());
  }

  @Test
  void updateWithBearerTokenReturns200() throws Exception {
    when(service.update(any(), any(), any(), any(), any(), any()))
        .thenReturn(category(7L, false));

    var response = controller.update(7L, request("Harvest", "custom-other", "NGN", false),
        null, "Bearer test-admin-token", "EDIT");

    assertEquals(HttpStatus.OK, response.getStatusCode());
    assertEquals(false, response.getBody().active());
    verify(service).update(any(), any(), eq(1L), eq(7L), any(), eq("EDIT"));
  }

  @Test
  void deactivateWithBearerTokenReturns200() throws Exception {
    when(service.deactivate(any(), any(), any(), any(), any()))
        .thenReturn(category(7L, false));

    var response = controller.deactivate(7L, null, "Bearer test-admin-token", null);

    assertEquals(HttpStatus.OK, response.getStatusCode());
    assertEquals(7L, response.getBody().id());
    verify(service).deactivate(any(), any(), eq(1L), eq(7L), isNull());
  }

  @Test
  void nullBodyIsValidationFailure() {
    var createEx = assertThrows(ErrorHandler.ValidationFailedException.class,
        () -> controller.create(null, null, "Bearer test-admin-token", null));
    assertEquals("body", createEx.fieldName());
    var updateEx = assertThrows(ErrorHandler.ValidationFailedException.class,
        () -> controller.update(7L, null, null, "Bearer test-admin-token", null));
    assertEquals("body", updateEx.fieldName());
    verify(service, never()).create(any(), any(), any(), any(), any());
    verify(service, never()).update(any(), any(), any(), any(), any(), any());
  }

  @Test
  void missingIdentityIsUnauthorized() {
    assertThrows(ErrorHandler.NoIdentityException.class, () -> controller.list(null, null));
    assertThrows(ErrorHandler.NoIdentityException.class,
        () -> controller.list(auth("admin-1", false, List.of()), null));
    assertThrows(ErrorHandler.NoIdentityException.class,
        () -> controller.list(auth(null, true, List.of()), null));
    assertThrows(ErrorHandler.NoIdentityException.class,
        () -> controller.list(auth("   ", true, List.of()), null));
  }

  @Test
  void missingOrAmbiguousChurchScopeIsDenied() {
    assertThrows(ErrorHandler.ScopeDeniedException.class,
        () -> controller.list(auth("admin-1", true, null), null));
    assertThrows(ErrorHandler.ScopeDeniedException.class, () -> controller.list(
        token("admin-1", "ROLE_CHURCH_7", "ROLE_CHURCH_8", "ROLE_CHURCH_ADMIN"), null));
  }

  @Test
  void churchAdminAuthenticationIsAllowed() throws Exception {
    when(service.list(any(), any(), any(), any())).thenReturn(List.of(category(7L, true)));

    controller.list(token("admin-7", "ROLE_CHURCH_7", "ROLE_CHURCH_ADMIN"), null);

    verify(service).list(any(), argThat(r -> r.equals(Set.of("church-admin"))), eq(7L),
        isNull());
  }

  @Test
  void memberAuthenticationIsForbidden() {
    assertThrows(ErrorHandler.ForbiddenException.class,
        () -> controller.list(token("member-1", "ROLE_MEMBER", "ROLE_CHURCH_7"), null));
  }

  @Test
  void roleLiteralAliasesAreCollected() {
    when(service.list(any(), any(), any(), any())).thenReturn(List.of());

    controller.list(token("root-1",
        "SUPER_ADMIN", "ROLE_CHURCH_ADMIN", "MEMBER", "ROLE_CHURCH_7"), null);

    verify(service).list(any(),
        argThat(r -> r.containsAll(Set.of("super-admin", "church-admin", "member"))),
        eq(7L), isNull());
  }

  @Test
  void moreRoleLiteralAliasesAreCollected() {
    when(service.list(any(), any(), any(), any())).thenReturn(List.of());

    controller.list(token("root-2",
        "ROLE_SUPER_ADMIN", "CHURCH_ADMIN", "ROLE_MEMBER", "CHURCH_8"), null);

    verify(service).list(any(),
        argThat(r -> r.containsAll(Set.of("super-admin", "church-admin", "member"))),
        eq(8L), isNull());
  }

  @Test
  void unknownAndMalformedAuthoritiesAreIgnored() {
    when(service.list(any(), any(), any(), any())).thenReturn(List.of());
    Authentication authentication = auth("admin-7", true, Arrays.asList(
        null, authority("  "), authority("OTHER"), authority("ROLE_CHURCH_west"),
        authority("CHURCH_west"), authority("ROLE_CHURCH_7"), authority("CHURCH_7"),
        authority("ROLE_CHURCH_ADMIN")));

    controller.list(authentication, null);

    verify(service).list(any(), argThat(r -> r.equals(Set.of("church-admin"))), eq(7L),
        isNull());
  }
}
