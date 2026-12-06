# TLS Evidence — Feature 016 Java 25 / Node.js 26 Upgrade (T047)

Date: 2026-12-06
Feature: `016-java25-node26-upgrade`
Requirement: Constitution III (zero-trust) requires TLS 1.2 or TLS 1.3 only on deployed public and credential-bearing transport. SSLv3, TLS 1.0, and TLS 1.1 are rejected. Weak ciphers are rejected.
Scope note: This feature is a runtime-only upgrade. It changes Java and Node.js versions and pins. It changes no TLS configuration.

## 1. Public edge — ingress (web and api)

Owner: K8s manifests own deployed TLS. This satisfies Constitution III.
Files checked:

- `deploy/helm/church-platform/values.yaml` (`ingress.tls` block)
- `deploy/helm/church-platform/values-production.yaml`
- `deploy/helm/church-platform/values-dev.yaml`
- `deploy/helm/church-platform/values-staging.yaml`
- `deploy/helm/church-platform/templates/ingress-web.yaml`
- `deploy/helm/church-platform/templates/ingress-api.yaml`
- `deploy/helm/church-platform/templates/certificate-public.yaml`
- `deploy/helm/church-platform/templates/_helpers.tpl` (validation guardrails)
- `docs/deployment/kubernetes.md` (controller-mirror note)

Findings:

- TLS is enabled. `ingress.tls.enabled` is true.
- Minimum version is `1.2`. Preferred version is `1.3`.
- The chart renders `ssl_protocols TLSv1.2 TLSv1.3` through the nginx server snippet.
- `ssl_prefer_server_ciphers` is on.
- The cipher list is an explicit allow-list of ECDHE GCM and ChaCha20-Poly1305 suites.
- The values file states the rejected set explicitly. Rejected: SSLv3, TLS 1.0, TLS 1.1, NULL, EXPORT, RC4, and 3DES ciphers.
- Termination happens at the ingress or Gateway. Gateway mode uses `Terminate`.
- Certificates come from cert-manager (`certificate-public.yaml`, ECDSA P-256).
- HTTP redirects to HTTPS. HSTS is enabled.
- Production guardrails fail the render if TLS is off. They fail the render if `minVersion` is not `1.2` or `1.3`. They fail the render if the cipher list is empty.
- Verdict for this surface: COMPLIANT. Enforcement is UNCHANGED by this upgrade.

## 2. Internal credential-bearing hop — api-service to auth

Owner: K8s mesh manifests own this transport.
Files checked:

- `deploy/helm/church-platform/templates/peerauthentication-api-auth.yaml`
- `deploy/helm/church-platform/values.yaml` (`mesh` block)

Findings:

- STRICT mTLS applies to the `api-service` and `auth` workloads.
- The mode value is `STRICT`. It comes from `mesh.apiAuthMtlsMode`.
- The policy scope is limited to the two credential-bearing workloads. It is not namespace-wide.
- The chart does not pin a TLS version string for this hop. Version enforcement belongs to the mesh provider (Istio).
- Verdict for this surface: COMPLIANT. Enforcement is UNCHANGED by this upgrade.

## 3. Redis transport

Owner: K8s manifests own deployed Redis TLS.
Files checked:

- `deploy/helm/church-platform/values.yaml` (`redis.tls` block)
- `deploy/helm/church-platform/values-local.yaml` (`redis.tls` block)
- `deploy/helm/church-platform/templates/redis-statefulset.yaml`
- `deploy/helm/church-platform/templates/certificate-redis.yaml`
- `deploy/helm/church-platform/templates/configmap-app.yaml` (Spring Redis SSL flags)

Findings:

- Deployed default has `redis.tls.enabled` true. It creates a cert-manager certificate.
- The Redis key uses ECDSA P-256. Renewal uses rotation policy `Always`.
- Redis runs with plaintext port `0`. It listens only on the TLS port.
- Clients verify the server certificate. Probes use `--tls --cacert`.
- Spring clients enable SSL when `redis.tls.enabled` is true.
- The chart does not list a Redis `tls-version` string in-repo. Protocol versions for this hop are negotiated by the Redis server and the client TLS stack.
- Local profile is an exception. `values-local.yaml` sets `redis.tls.enabled` to false. The comment states the local cluster has no cert-manager. That path is plaintext inside a single-node cluster only. It never leaves the workstation.
- Production guardrails fail the render if `redis.tls.enabled` is false.
- Verdict for this surface: COMPLIANT for deployed environments. Local plaintext is documented and out of scope. Enforcement is UNCHANGED by this upgrade.

## 4. MySQL transport

Owner: K8s manifests and rendered JDBC flags own deployed DB TLS.
Files checked:

- `deploy/helm/church-platform/values.yaml` (`mysql.tls` block)
- `deploy/helm/church-platform/values-production.yaml` (`mysql.tls` block)
- `deploy/helm/church-platform/values-staging.yaml` (`mysql.tls` block)
- `deploy/helm/church-platform/templates/mysql-statefulset.yaml`
- `deploy/helm/church-platform/templates/configmap-app.yaml` (JDBC `sslParams`)
- `deploy/helm/church-platform/templates/_helpers.tpl` (production guardrails)

Findings:

- Production and staging require TLS. They set `mysql.tls.required` true and `sslMode` to `REQUIRED`.
- The MySQL server args are `--require-secure-transport=ON` and `--tls-version=TLSv1.2,TLSv1.3`.
- The JDBC URL sets `enabledTLSProtocols=TLSv1.2,TLSv1.3` when TLS is required.
- Plaintext clients are refused at the server even if a connector is misconfigured.
- The default `values.yaml` leaves `required` false. That default serves local and dev paths only.
- Production guardrails fail the render if `mysql.tls.required` is false. They accept only `sslMode=REQUIRED`.
- Verdict for this surface: COMPLIANT for deployed environments. Enforcement is UNCHANGED by this upgrade.

## 5. Spring Boot services — embedded TLS

Files checked:

- `src/api/api-service/src/main/resources/application.yml`
- `src/api/api-service/src/main/resources/application.properties`
- `src/api/auth/src/main/resources/application.yml`
- `src/api/auth/src/main/resources/application.properties`
- `src/api/announcement/src/main/resources/application.yml`
- `src/api/announcement/src/main/resources/application.properties`
- Repo-wide search for `server.ssl` under `src/` (zero matches).

Findings:

- No `server.ssl` entries exist in any checked service config.
- Services listen on plaintext ports behind the cluster network (81, 82).
- TLS terminates at the ingress. Internal hops rely on NetworkPolicy and mesh mTLS.
- There is no TLS-relevant protocol config in these service files.
- Verdict for this surface: NOT APPLICABLE at the service layer. TLS is owned by the platform edge and mesh. UNCHANGED by this upgrade.

## 6. Web nginx — TLS directives

Files checked:

- `src/web/nginx.conf`
- `deploy/helm/church-platform/templates/configmap-web-nginx.yaml`

Findings:

- Both configs listen on port 8080 with no `ssl_protocols` directive.
- Both configs contain no `ssl_ciphers` directive.
- The ConfigMap states TLS terminates at the ingress. Nginx preserves the client scheme from `X-Forwarded-Proto`.
- There is no TLS-relevant config in `src/web/nginx.conf`. TLS for web traffic is owned by the ingress layer in section 1.
- Verdict for this surface: NOT APPLICABLE at the nginx layer. UNCHANGED by this upgrade.

## 7. Local compose — TLS applicability

Files checked:

- `docker-compose.yaml` (search for `ssl`, `tls`, `cert`, `https`: zero matches)
- `docker-compose.e2e.yaml`
- `deploy/helm/church-platform/values-local.yaml` (ingress disabled, certificates disabled, mesh disabled)

Findings:

- Local compose defines no TLS settings. It uses synthetic credentials.
- Local Helm profile disables ingress, certificates, and mesh.
- TLS is not applicable to the local compose path.
- Verdict for this surface: NOT APPLICABLE. UNCHANGED by this upgrade.

## 8. Rollback-plan statement

File checked: `specs/016-java25-node26-upgrade/rollback-plan.md`.

Findings:

- Rollback scope covers code edits, image pins, and pipeline version pins only.
- The plan states no data migration exists.
- The plan states rollback restores code and images only.
- The plan lists no TLS configuration change in any phase.
- Verdict: consistent with the UNCHANGED verdict in this file.

## Overall verdict

- Public edge protocols enforced: TLS 1.2 and TLS 1.3.
- Weak protocols rejected: SSLv3, TLS 1.0, TLS 1.1.
- Weak ciphers rejected: NULL, EXPORT, RC4, 3DES.
- MySQL server protocols enforced: TLSv1.2, TLSv1.3.
- Enforcement is UNCHANGED by the Java 25 and Node.js 26 upgrade.
- No TLS config file was modified by this feature.
