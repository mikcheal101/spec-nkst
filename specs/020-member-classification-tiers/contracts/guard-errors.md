# Contract: Guard Denial Responses

This contract defines the denial response. Every backend guard uses this contract. Web and mobile render denial states from this contract. No guard invents a different denial shape.

## Denial shape

Each denial returns status `403 Forbidden` with this exact JSON body:

```json
{
  "timestamp": "2026-12-08T10:00:00Z",
  "status": 403,
  "error": "Forbidden",
  "code": "AUTHZ_FORBIDDEN",
  "message": "Access denied",
  "path": "/api/v1/sermons/s-77",
  "correlationId": "9f3a2c1e-0000-4000-8000-000000000001",
  "details": null
}
```

Field rules:

- `status` always equals `403`.
- `error` always equals `Forbidden`.
- `code` always equals `AUTHZ_FORBIDDEN`.
- `message` always equals `Access denied`. No guard varies the message per tier, per church, or per resource type.
- `path` carries the request path only. The path never carries member data.
- `correlationId` carries the request correlation ID. The system echoes the same value in the `X-Correlation-ID` response header.
- `details` is always absent or null in a denial. A denial never carries field errors.

## Identical denial rule

The system returns the identical `403 Forbidden` body for a denied existing resource and for a nonexistent protected resource. The two responses share status, code, message, and absence of data. The caller cannot distinguish denied from nonexistent. The rule prevents existence disclosure.

The rule applies to sermons, contributions, targeted announcements, communicant-only features, and cross-church IDs.

## Data leakage prohibitions

A denial response MUST NOT include:

- Resource content or metadata.
- Member IDs, tier values, or church IDs beyond the request path.
- A reason that names the required tier.
- A hint that the resource exists.
- Cross-church data of any kind.

Unauthenticated requests remain distinct. Missing or invalid credentials return `401 Unauthorized`. Authenticated but unauthorized requests return `403 Forbidden`.

## Correlation ID header

Each denial includes the `X-Correlation-ID` response header. The header value equals the body `correlationId`. If the request carries `X-Correlation-ID`, the system reuses the value. If the request omits the value, the system generates a UUID. The audit event for a blocked attempt carries the same correlation ID.
