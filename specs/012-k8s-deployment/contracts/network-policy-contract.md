# Network and Identity Contract

## Exposure

| Source | Destination | Port | Purpose | Allowed |
|---|---|---:|---|---|
| Public internet | ingress/gateway | 443/80 | Public web/API entry; 80 redirects to 443 | yes |
| ingress/gateway | web | 8080 | Serve web app | yes |
| ingress/gateway | api-service | 82 | Public API routes only (explicitly exposed paths/hosts) | yes |
| api-service | auth | 81 | Credential-bearing internal hop; mTLS + service identity + INTERNAL_AUTH_TOKEN | yes |
| api-service/auth | mysql | 3306 | Authoritative data access; encrypted DB connection | yes |
| api-service/auth | redis | 6379 | Cache/session/ephemeral coordination as configured | yes |
| Public internet | mysql/redis/auth internal ports | any | Direct data/internal access | no |
| Public internet/ingress | api-service internal-only surfaces (admin/debug/actuator-internal/management endpoints not explicitly approved for public exposure) | any | Internal-only API surfaces must remain unreachable | no |
| Any pod | any pod | any | Default | no (deny-by-default) |

**I1 clarification**: The api-service may be publicly reachable only through ingress-approved public routes. Any internal-only API surfaces on api-service (admin, debug, internal management, or non-public operational endpoints) MUST NOT be exposed by ingress/gateway routes, MUST be denied by network policy where applicable, and MUST be covered by negative verification.

## Identity Rules

- API and Auth have dedicated workload identities.
- mTLS STRICT for API->Auth path; request without valid mesh identity is rejected.
- `INTERNAL_AUTH_TOKEN` remains required and fail-closed.
- NetworkPolicy is defense-in-depth; mesh policy enforces identity.

## TLS Rules

- Public edge: trusted certificate, modern TLS, HSTS, HTTP redirect.
- Internal credential hop: mTLS with dedicated identity.
- DB connections encrypted in production; plaintext rejected.
