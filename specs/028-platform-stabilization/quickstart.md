# Quickstart: Platform Stabilization, Member-Only Mobile Scope, Contributions, and Immutable Audit Ledger

**Feature**: `028-platform-stabilization` | **Date**: 2026-12-15

This guide gives runnable checks that prove the feature works. It does not give implementation code. Run the checks on a quiescent tree.

## Prerequisites

- Java 25 LTS, Maven wrapper, Node.js 26 LTS, and Docker with Compose.
- A local `.env` for the compose stack with synthetic credentials.
- Helm 3 and `kubectl` schema tooling for the chart checks.
- Playwright browsers installed for `src/web`.

## Setup

```bash
docker compose -f docker-compose.yaml -f docker-compose.e2e.yaml up -d --build
```

Wait for healthy containers. The audit database listens on host port 3311. The ledger service listens on host loopback 8086 and on the compose network at port 86.

## Scenario 1 - Ledger runtime starts clean

```bash
curl -sf http://127.0.0.1:8086/actuator/health
docker compose logs audit-ledger-service | grep -i liquibase
docker compose logs audit-db | grep -i "ready for connections"
```

**Expected**: Health returns 200. Liquibase applies the changelog with no error. No port collision appears in any log.

## Scenario 2 - Ledger is append-only

```bash
# API mutation attempts
curl -s -o /dev/null -w "%{http_code}\n" -X PUT    http://127.0.0.1:8086/audit/1
curl -s -o /dev/null -w "%{http_code}\n" -X PATCH  http://127.0.0.1:8086/audit/1
curl -s -o /dev/null -w "%{http_code}\n" -X DELETE http://127.0.0.1:8086/audit/1

# Runtime database account
mysql -h 127.0.0.1 -P 3311 -u audit_app -p church_audit_ledger_db \
  -e "UPDATE audit_event SET actor='x' WHERE sequence=1;"
mysql -h 127.0.0.1 -P 3311 -u audit_app -p church_audit_ledger_db \
  -e "DELETE FROM audit_event WHERE sequence=1;"
mysql -h 127.0.0.1 -P 3311 -u audit_app -p church_audit_ledger_db \
  -e "TRUNCATE audit_event;"
```

**Expected**: The three HTTP calls return 405. Each SQL statement fails by privilege or trigger. Row count is unchanged.

## Scenario 3 - Tamper detection

```bash
# As a migration or root session, alter one stored value out of band, then:
curl -sf http://127.0.0.1:8086/audit/integrity
```

**Expected**: The report shows `verified=false` and names the first bad sequence. Restore the value and the report returns `verified=true`.

## Scenario 4 - Post-commit forwarding

Trigger one audited action in the auth or announcement flow. Read the producer response time and the ledger entry count.

**Expected**: The producer response does not wait for the ledger. One new hash-chained entry appears. A forced ledger outage does not fail the producer transaction, and the outbox retries later.

## Scenario 5 - Nginx routes the ledger

```bash
curl -s -o /dev/null -w "%{http_code}\n" http://127.0.0.1:3000/api/v1/audit
```

**Expected**: The gateway forwards to the ledger service. The response is 401 or 403 without a token, never 404.

## Scenario 6 - Helm renders

```bash
helm lint deploy/helm/church-platform
helm template church-platform deploy/helm/church-platform > /tmp/church-platform.yaml
grep -c "kind: Deployment" /tmp/church-platform.yaml
```

**Expected**: Lint passes. The template renders. The audit-ledger Deployment, Service, and NetworkPolicy appear. The policy allows ingress from the gateway and egress to audit-db and Kafka only.

## Scenario 7 - Mobile member scope

Use the mobile app or its component tests.

1. Sign in as a member. Confirm exactly 3 tabs: Status/Profile, Announcements, Contributions.
2. Confirm no tier upgrade screen, no communicant approval screen, no notifications tab, and no sermons text or route.
3. Sign in as a leadership account. Confirm the guard blocks access.
4. Change the password. Confirm the session stays active.
5. Update phone, email, address, and photo. Confirm each status message.
6. Open announcements. Confirm live data and the loading, empty, and error states.

**Expected**: Every step matches the list. Touch targets are at least 44x44 pixels at 375px width.

## Scenario 8 - Contributions and receipts

1. As a Standard Member, list categories. Submit an NGN payment. Submit the same request again.
2. Confirm exactly one payment intent exists.
3. Cancel a checkout. Confirm a safe retry.
4. Complete a bank transfer. Confirm the status moves from pending to settled after the webhook.
5. Read history with mixed currencies. Confirm separate totals.
6. Open a settled receipt. Confirm the reference, time, and share text.
7. Repeat step 1 as a Guest and with a deep link.
8. Try to read another member contribution id.

**Expected**: One intent per key. Safe retry. Pending to settled transition. No mixed totals. Guest gets 403 with no state change. Foreign id gets the exact denial code with no data.

## Scenario 9 - Frontend structure and dead code

```bash
cd src/web && npx eslint . && npx tsc --noEmit && npx knip
cd src/mobile && npx eslint . && npx tsc --noEmit && npx knip
```

**Expected**: Zero lint errors. Zero type errors. Zero unused files or exports. Every file meets the size ceilings.

## Scenario 10 - Full quality gates

```bash
cd src/api/api-service && ./mvnw clean verify
cd src/api/audit-ledger-service && ./mvnw clean verify
cd src/api/contributions-service && ./mvnw clean verify
cd src/web && npx vitest run --coverage && npm run test:e2e:ci
cd src/mobile && npm test -- --coverage
```

**Expected**: Every layer passes. Each in-scope module reports at least 95% coverage. Semgrep, SCA, and secret scans report zero findings.

## Approval hold

No commit and no push occurs until Hirekaan Micheal Hemen approves. The tree stays uncommitted after these checks.
