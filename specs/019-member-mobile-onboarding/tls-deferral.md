# TLS 1.2+ Deployed-Verification Deferral — Feature 019

**Feature**: `019-member-mobile-onboarding` | **Task**: T064 | **Date**: 2026-12-07
**Reserved follow-up ID**: `TBD-K8S-DEPLOY`

## 1. What is deferred

Live verification that deployed transport enforces TLS 1.2+ (public edge,
credential-bearing internal hop, DB and Redis transport, with rejection of
SSLv3 / TLS 1.0 / TLS 1.1 / weak ciphers) for the 019 member-mobile-onboarding
workload. No live handshake evidence is collected in this feature; the
deployed-environment proof is deferred in full to `TBD-K8S-DEPLOY`.

## 2. Why

- Constitution principle III (`.specify/memory/constitution.md`): TLS is
  mandatory in **deployed** environments; local Docker Compose is a
  non-deployment dev/test environment with synthetic credentials only. When
  deployed-TLS verification is deferred, the deferral must name a reserved
  follow-up spec ID in the plan, the spec, the tasks, and the deployment
  documentation. The control stays auditable until that spec verifies it.
- Feature 019 changes no transport: mobile screens, auth rotation gate,
  profile/media/verification services only. Transport posture is owned by the
  existing Helm chart (`deploy/helm/church-platform/`) and deployment docs.
- Local compose is plaintext-by-design on loopback (`useSSL=false` JDBC,
  plaintext Redis/Kafka on `127.0.0.1`) and is never evidence of deployed TLS.
  Full verification (openssl/curl probes, negative protocol/cipher tests,
  promotion-gate checks) runs in the follow-up via
  `deploy/scripts/verify-network-tls.sh` against a deployed environment.

## 3. Follow-up

`TBD-K8S-DEPLOY` — reserved follow-up spec for deployed-TLS verification.
Canonical evidence owner and check mapping:
`specs/012-k8s-deployment/contracts/deployment-verification-contract.md`
(checks `public-tls`, `http-redirect`, `internal-mtls`,
`dependency-connectivity`, `internal-surface-exposure` close the deferred TLS
obligation; see `docs/deployment/kubernetes.md` § "Deferred TLS obligation
closure"). ID already present in `plan.md`, `spec.md`, `tasks.md`, and this
note (grep proof in the T064 work report).

## 4. Expiry / owner

- **Owner**: platform-engineering / SRE (deployment verification owner; cf.
  `values.yaml` alert owner `platform-engineering`).
- **Expiry**: none by calendar date — the deferral lapses only when
  `TBD-K8S-DEPLOY` produces a passing `deployment-verification-record` retained
  with release evidence (production retention ≥ 12 months). Promotion stays
  blocked until then per the non-bypassable gate.

## 5. Existing TLS 1.2+ configuration (evidence collected 2026-12-07, not modified)

| # | Area | File | Configured value |
|---|---|------|------------------|
| 1 | Public edge minimum | `deploy/helm/church-platform/values.yaml` (`ingress.tls`) | `enabled: true`, `minVersion: "1.2"`, `preferredVersion: "1.3"`, `redirectHttpToHttps: true`, HSTS (`hstsEnabled`, `hstsMaxAgeSeconds: 31536000`), approved `cipherSuites` (ECDHE/GCM/CHACHA only; SSLv3/TLS1.0/1.1/NULL/EXPORT/RC4/3DES rejected per comment) |
| 2 | Public edge render | `deploy/helm/church-platform/templates/ingress-api.yaml`, `templates/ingress-web.yaml` | Renders `ssl_protocols TLSv1.2 TLSv1.3` + `ssl_prefer_server_ciphers on` + `ssl_ciphers <cipherSuites>` via nginx server-snippet; `ssl-redirect`/`force-ssl-redirect` from `redirectHttpToHttps`; TLS `secretName: public-tls` (cert-manager) |
| 3 | Production edge | `deploy/helm/church-platform/values-production.yaml` (`ingress.tls`, `certificates.public`) | `minVersion: "1.2"`, `redirectHttpToHttps: true`, `renewBefore: 720h`; staging mirrors TLS-required DB (`values-staging.yaml` `sslMode: REQUIRED`) |
| 4 | MySQL server | `deploy/helm/church-platform/templates/mysql-statefulset.yaml` | When `mysql.tls.required`: `--require-secure-transport=ON`, `--tls-version=TLSv1.2,TLSv1.3` (+ `--ssl-ca` when `caSecretName` set) |
| 5 | MySQL connector | `deploy/helm/church-platform/templates/configmap-app.yaml` | When required: JDBC `sslMode=<mode>&requireSSL=true&allowPublicKeyRetrieval=false&enabledTLSProtocols=TLSv1.2,TLSv1.3`; else local-only `useSSL=false&allowPublicKeyRetrieval=true` |
| 6 | MySQL policy | `deploy/helm/church-platform/values.yaml` (`mysql.tls`), `values-production.yaml`, `templates/_helpers.tpl` | Default `required: false`, `sslMode: REQUIRED`; production `required: true`, `sslMode: REQUIRED`; chart fails render unless production is `REQUIRED` (VERIFY_CA/VERIFY_IDENTITY noted as needing a client truststore not yet provisioned) |
| 7 | Redis | `deploy/helm/church-platform/values.yaml` (`redis.tls`), `templates/configmap-app.yaml`, `docs/deployment/kubernetes.md` | `redis.tls.enabled: true` (TLS-only port 6379, password + server-cert verify; no plaintext port); Spring `SPRING_DATA_REDIS_SSL_ENABLED: "true"` + `ca.crt` truststore bundle when enabled |
| 8 | Internal hop (mTLS) | `deploy/helm/church-platform/values.yaml` (`mesh`), `templates/peerauthentication-api-auth.yaml` | `mesh.enabled: true`, `apiAuthMtlsMode: STRICT`, `injectSidecar: true`; STRICT mTLS scoped to API→auth credential-bearing hop + `INTERNAL_AUTH_TOKEN` |
| 9 | Local compose (non-deployed, plaintext by design) | `docker-compose.yaml` | `SPRING_DATASOURCE_URL` with `useSSL=false` (auth/api-service/announcement); Redis `6379` plaintext on `127.0.0.1`; Kafka `PLAINTEXT` listeners on loopback; `src/api/auth/.../application.yml` holds only `cors`/`auth`/`ratelimit` keys — no `server.ssl` block (app plaintext behind edge TLS) |
| 10 | Verifier scripts | `deploy/scripts/verify-network-tls.sh`, `docs/deployment/kubernetes.md` §§ Validation/Public-edge/Deferred-closure | `verify-network-tls.sh` asserts trusted cert + `TLSv1.2/1.3` + ≥14d expiry and negative rejection of TLS1.0/1.1/SSL3/3DES/RC4/NULL/EXPORT; `verification.requiredChecks` (values.yaml) includes `public-tls`, `http-redirect`, `internal-mtls`, `dependency-connectivity`, `internal-surface-exposure` |

T064 modified no source or transport configuration; this note is docs-only.
