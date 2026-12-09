# SAST triage — 020-member-classification-tiers

## T082 follow-up: `no-direct-response-writer` in `TierSecurityEntryPoint.java`

- **File:** `src/api/api-service/src/main/java/com/mikkytrionze/churchmanagement/shared/security/TierSecurityEntryPoint.java`
- **Rule:** `java.lang.security.audit.xss.no-direct-response-writer.no-direct-response-writer`
- **Lines:** ~67 (profile envelope branch), ~83 (generic `ErrorResponse` branch)
- **Verdict:** **FALSE POSITIVE — waived (not fixed)**
- **Why:**
  1. Both sinks serialize a fixed-schema object via Jackson `ObjectMapper.writeValueAsString`,
     which JSON-escapes every string value; the response `Content-Type` is `application/json`.
     No HTML is ever written, so reflected-XSS via the response writer does not apply.
  2. The only request-derived values are the correlation ID (header → MDC → generated UUID
     fallback) and, in the generic branch, the request URI (`path` field) — both pass through
     Jackson string escaping.
  3. There is no shared Jackson renderer in the codebase to route through (each filter/entry
     point owns a private `ObjectMapper`), and sanitizing/rewriting the correlation ID would
     break the echo contract asserted by tests (e.g. `TierGuestCreateAuditTest` expects the
     `X-Correlation-ID` header value echoed back).
  4. Identical precedent: `RateLimitFilter.java` waives the same rule on the same two
     envelopes with the same justification.
- **Action:** targeted `// nosemgrep:` waivers on the two writer lines plus justification
  comments citing the fixed schema. File kept at exactly 200 lines (limit: 200).
- **Verification:** clean compile + checkstyle pass; denial contract tests run (see report).
