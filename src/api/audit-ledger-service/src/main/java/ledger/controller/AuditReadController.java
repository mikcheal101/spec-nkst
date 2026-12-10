package ledger.controller;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ObjectNode;
import jakarta.servlet.http.HttpServletRequest;
import java.util.Collection;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import ledger.config.ErrorHandler;
import ledger.domain.RedactionService;
import ledger.repository.ScopedAuditQuery;
import ledger.security.ScopeResolver;
import ledger.service.AuditReadService;
import ledger.service.RedactionEgressHook;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Scoped read facade. Scope derives from the verified caller. Denial returns no events. */
@RestController
public class AuditReadController {

  static final String SUPER_ADMIN_AUTHORITY = "ROLE_SUPER_ADMIN";
  static final String CORRELATION_HEADER = "X-Correlation-Id";
  private static final ObjectMapper NODES = new ObjectMapper();

  private final AuditReadService readService;

  @Autowired
  public AuditReadController(AuditReadService readService) {
    this.readService = readService;
  }

  /** Direct wiring for programmatic callers with a scoped query. */
  public AuditReadController(ScopedAuditQuery scoped) {
    this(wired(scoped));
  }

  private static AuditReadService wired(ScopedAuditQuery scoped) {
    ObjectMapper nodes = new ObjectMapper();
    return new AuditReadService(scoped,
        new RedactionEgressHook(new RedactionService(nodes), nodes), nodes);
  }

  /** Server-derived scope plus the super-admin flag. */
  record CallerContext(ScopeResolver.VerifiedCaller caller, boolean superAdmin) {
  }

  /** Lists scoped events in ledger order with the exact total. */
  @GetMapping("/audit-events")
  public ResponseEntity<JsonNode> list(@RequestParam Map<String, String> filters,
      Authentication caller) {
    CallerContext context = requireCaller(caller);
    Map<String, String> query = filters == null ? Map.of() : filters;
    if (context.superAdmin()) {
      return ResponseEntity.ok(readService.listAsSuperAdmin(query, context.caller().subject()));
    }
    return ResponseEntity.ok(readService.list(query, context.caller()));
  }

  /** Reads one event inside caller scope with redacted output. */
  @GetMapping("/audit-events/{id}")
  public ResponseEntity<JsonNode> readOne(@PathVariable("id") String id,
      Authentication caller) {
    CallerContext context = requireCaller(caller);
    if (context.superAdmin()) {
      return ResponseEntity.ok(readService.readByIdAsSuperAdmin(id, context.caller().subject()));
    }
    return ResponseEntity.ok(readService.readById(id, context.caller()));
  }

  /** Maps an unknown in-scope identifier to 404 with a fixed body. */
  @ExceptionHandler(AuditReadService.EventNotFoundException.class)
  public ResponseEntity<ErrorHandler.ErrorResponse> handleNotFound(
      AuditReadService.EventNotFoundException ex, HttpServletRequest request) {
    return ResponseEntity.status(404).body(new ErrorHandler.ErrorResponse("NOT_FOUND",
        "Audit Event is unknown in scope.", correlationId(request)));
  }

  /** Lists one church scope for a direct caller. Denial returns a status, never throws. */
  // Intentionally closed for ROLE_SERVICE-only callers: the mTLS filter mints no church
  // scope, so service identities deny closed with 403 here. Never trust client-supplied
  // scope to reopen this; reads reopen only with a server-side scope source.
  public ResponseEntity<JsonNode> list(String churchId,
      ScopeResolver.VerifiedCaller caller) {
    try {
      if (caller == null) {
        throw new ErrorHandler.NoIdentityException();
      }
      Map<String, String> query = churchId == null ? Map.of() : Map.of("church_id", churchId);
      return ResponseEntity.ok(readService.list(query, caller));
    } catch (ErrorHandler.NoIdentityException denied) {
      return denied(401, "NO_IDENTITY", "Caller identity is missing.");
    } catch (ErrorHandler.ScopeDeniedException denied) {
      return denied(403, "SCOPE_DENIED", "Caller scope does not grant access.");
    } catch (ErrorHandler.ValidationFailedException invalid) {
      return denied(400, "VALIDATION_FAILED", "Request validation failed.");
    }
  }

  /** Builds a zero-event denial body with a fixed code. */
  private ResponseEntity<JsonNode> denied(int status, String code, String message) {
    ObjectNode body = NODES.createObjectNode();
    body.set("events", NODES.createArrayNode());
    body.put("total", 0);
    body.put("code", code);
    body.put("message", message);
    return ResponseEntity.status(status).body(body);
  }

  /** Derives the caller scope from the verified authentication only. */
  private CallerContext requireCaller(Authentication caller) {
    if (caller == null || !caller.isAuthenticated() || caller.getName() == null
        || caller.getName().isBlank()) {
      throw new ErrorHandler.NoIdentityException();
    }
    String subject = caller.getName().trim();
    Set<String> churches = churchIdsOf(caller);
    return new CallerContext(
        new ScopeResolver.VerifiedCaller(subject, churches, true), isSuperAdmin(caller));
  }

  /** Collects verified church identifiers from authorities and details. */
  private Set<String> churchIdsOf(Authentication caller) {
    Set<String> churches = new HashSet<>();
    if (caller.getAuthorities() != null) {
      for (GrantedAuthority authority : caller.getAuthorities()) {
        String church = churchOf(authority == null ? null : authority.getAuthority());
        if (church != null) {
          churches.add(church);
        }
      }
    }
    Object details = caller.getDetails();
    if (details instanceof Map<?, ?> map) {
      Object many = map.get("churchIds");
      if (many instanceof Collection<?> items) {
        for (Object item : items) {
          if (item != null && !item.toString().isBlank()) {
            churches.add(item.toString().trim());
          }
        }
      }
      for (String key : new String[] {"churchId", "church_id", "church"}) {
        Object one = map.get(key);
        if (one != null && !one.toString().isBlank()) {
          churches.add(one.toString().trim());
        }
      }
    }
    return churches;
  }

  /** Strips the church prefix from one authority name. */
  private String churchOf(String authority) {
    if (authority == null || authority.isBlank()) {
      return null;
    }
    String upper = authority.trim().toUpperCase();
    for (String prefix : new String[] {"ROLE_CHURCH_", "CHURCH_"}) {
      if (upper.startsWith(prefix)) {
        String church = authority.trim().substring(prefix.length()).trim();
        return church.isEmpty() ? null : church;
      }
    }
    return null;
  }

  /** Checks the super-admin authority. Grants gate breadth separately. */
  private boolean isSuperAdmin(Authentication caller) {
    if (caller.getAuthorities() == null) {
      return false;
    }
    for (GrantedAuthority authority : caller.getAuthorities()) {
      if (authority != null && SUPER_ADMIN_AUTHORITY.equals(authority.getAuthority())) {
        return true;
      }
    }
    return false;
  }

  private String correlationId(HttpServletRequest request) {
    String header = request == null ? null : request.getHeader(CORRELATION_HEADER);
    if (header != null && !header.isBlank()) {
      return header.trim();
    }
    return UUID.randomUUID().toString();
  }
}
