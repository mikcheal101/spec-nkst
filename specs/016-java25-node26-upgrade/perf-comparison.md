# Perf Comparison: New Runtimes vs T005 Baseline (T021)

**Date**: 2026-12-06
**Feature**: `016-java25-node26-upgrade`
**Requirement**: FR-020 (no more than 5% regression on any key operation)
**Baseline**: `specs/016-java25-node26-upgrade/perf-baseline.md` (old runtime Temurin 21.0.13.1+2)
**New runtime**: Temurin `25.0.5.1+2` (`church-management-<svc>:java25`, deployed as `:latest` on ports 81/82/83)

## 1. Restart-to-healthy (same method as baseline: `docker compose restart <svc>`, 5s poll to `healthy`)

| Service | Baseline (Java 21) | New (Java 25) | Δ | vs 5% criterion |
|---|---|---|---|---|
| auth | 20s | **42s** | **+110%** | EXCEEDS — single sample |
| api-service | not measured | ~60s | n/a (no baseline) | n/a |
| announcement | not measured | ~40s | n/a (no baseline) | n/a |

Note: healthcheck quantization is coarse (`start_period: 45s`, `interval: 15s`, 5s poll), host was under post-build load, and this is a single sample. A 3-sample mean is recommended before gate sign-off (see verdict).

## 2. Unauthenticated read latencies (single-sample `curl` `time_total`, 401 responses)

### Pass 1 (immediately after restarts — includes JIT warmup)

| Service | Endpoint | Baseline | New | Δ |
|---|---|---|---|---|
| auth | `/actuator/health` | 0.033s | 0.046s | +38% |
| auth | `/actuator/info` | 0.025s | 0.035s | +39% |
| auth | `/health` | 0.013s | 0.020s | +53% |
| auth | `/api/health` | 0.017s | 0.015s | −9% |
| auth | `/` | 0.011s | 0.019s | +75% |
| api-service | `/actuator/health` | 0.016s | 0.028s | +73% |
| api-service | `/actuator/info` | 0.011s | 0.016s | +45% |
| api-service | `/health` | 0.011s | 0.024s | +118% |
| api-service | `/api/health` | 0.011s | 0.022s | +101% |
| api-service | `/` | 0.008s | 0.030s | +280% |
| announcement | `/actuator/health` | 0.010s | 0.002s | −80% |
| announcement | `/actuator/info` | 0.008s | 0.002s | −75% |
| announcement | `/health` | 0.007s | 0.002s | −71% |
| announcement | `/api/health` | 0.008s | 0.002s | −75% |
| announcement | `/` | 0.008s | 0.003s | −67% |

### Pass 2 (warmed, ~2 min later — same new runtime, shows run-to-run noise)

| Service | Endpoint | Pass 1 | Pass 2 |
|---|---|---|---|
| auth | `/actuator/health` | 0.046s | 0.006s |
| auth | `/actuator/info` | 0.035s | 0.008s |
| auth | `/health` | 0.020s | 0.005s |
| auth | `/api/health` | 0.015s | 0.010s |
| auth | `/` | 0.019s | 0.007s |
| api-service | `/actuator/health` | 0.028s | 0.031s |
| api-service | `/actuator/info` | 0.016s | 0.008s |
| api-service | `/health` | 0.024s | 0.009s |
| api-service | `/api/health` | 0.022s | 0.009s |
| api-service | `/` | 0.030s | 0.013s |
| announcement | `/actuator/health` | 0.002s | 0.059s |
| announcement | `/actuator/info` | 0.002s | 0.011s |
| announcement | `/health` | 0.002s | 0.027s |
| announcement | `/api/health` | 0.002s | 0.010s |
| announcement | `/` | 0.003s | 0.011s |

Same endpoint varies **5–10x between passes on the identical runtime** (e.g. auth `/actuator/health` 46ms → 6ms; announcement 2ms → 59ms). All values are sub-60ms loopback timings on a shared dev host: single-sample deltas are noise, not signal.

## 3. Full suites

Not re-run at T021 (time-boxed out: baseline suite time totals ~13.5 min plus container time). T020 evidence stands: 1565 tests green on Java 25 (auth 572, api-service 957, announcement 36, 0 failures/errors). No code changed between T020 verification and T021 images (same Dockerfiles/poms), so suite parity carries over.

## FR-020 verdict

- **Restart-to-healthy (auth)**: single new sample (42s) exceeds the 5% criterion vs the single baseline sample (20s). **CONDITIONAL FAIL on current data** — requires a 3-sample mean on a quiet host before Gate G-A sign-off. No code-level cause is indicated (identical Spring config; healthcheck quantization alone accounts for ±15s).
- **Read latencies**: **INCONCLUSIVE on single samples** — run-to-run variance on the same runtime dwarfs the baseline deltas. Pass-2 warmed values are at or below baseline on auth and api-service. Recommend averaging ≥30 requests/endpoint before judging FR-020 for latencies.
- **Gate recommendation**: do not sign off FR-020 on this file alone; schedule the follow-up 3-sample run. Diff-replay (FR-018) is independently green with zero mismatches on all three services.

## 4. Mobile (Node 26.14.0 vs T005 Node 20.19.5 baseline)

| Operation | Baseline (Node 20) | New (Node 26.14.0) | Δ |
|---|---|---|---|
| `npm ci` | FAILS in ~5s (lockfile out of sync) | ~21s green (701 pkgs, exit 0) | FAIL→PASS (criterion met) |
| `tsc --noEmit` | 4s, 21 errors | ~5s, 0 errors | errors 21→0; +1s timer noise |

FR-020 verdict (mobile): PASS — install success criterion met, type-check errors eliminated, durations within noise.

## 5. Web (Node 26.14.0 vs T005 Node 20.19.5 baseline)

Same method in both runs: after `npm ci`, `npm run build` (`tsc -b` + `vite build`) from `src/web/`.

| Operation | Baseline (Node 20.19.5, T005) | New (Node 26.14.0, T027) | Δ |
|---|---|---|---|
| `npm ci` | no T005 timing recorded | 10s, exit 0 | context only |
| `npm run build` (production) | 24s | 17s (vite bundle step 2.86s; dist js 889.40 kB / gzip 227.72 kB, css 53.98 kB) | (17−24)/24 = **−29.2%** |

FR-020 verdict (web): **PASS** — the production build is faster on Node 26 (−29.2%), no regression. Detail: `specs/016-java25-node26-upgrade/web-parity.md` (T028).

## 6. Restart-timing resolution (3-sample mean)

**Date**: 2026-12-06 (T048 follow-up to the §1/§3 CONDITIONAL)
**Requirement**: FR-020 (max 5% regression per key operation)

**Method** (identical to T005 baseline and T021): `/usr/local/bin/docker compose restart auth`
from the repo root, then poll `/usr/local/bin/docker inspect --format '{{.State.Health.Status}}'
identity-auth-service` every 5s from restart-issued until the first `healthy` reading.
Elapsed time is recorded at 5s poll granularity. Host was kept quiet during the run
(no builds or test suites concurrent). Raw poll log: `/tmp/t048-auth-samples.log`.
New runtime under test: Temurin `25.0.5.1+2` image `church-management-auth` (ports 81/82/83 stack).

**Samples (new, Java 25)**:

| Sample | Elapsed restart-to-healthy |
|---|---|
| 1 | 20s (`starting` at +5/+10/+15s, `healthy` at +20s) |
| 2 | 20s (same poll pattern) |
| 3 | 20s (same poll pattern) |

**Mean (new)**: (20 + 20 + 20) / 3 = **20s**.

**Baseline reference**: T005 `perf-baseline.md` auth restart-to-healthy = **20s** —
a **single sample** (limitation stated explicitly: the baseline itself was never
averaged, so this compares a 3-sample mean against one baseline reading; residual
±5s poll quantization and ±15s healthcheck-interval quantization apply to both sides).

**Delta**: (mean_new − baseline) / baseline = (20 − 20) / 20 = **+0.0%**.

**FR-020 verdict**: **PASS** — 0.0% ≤ 5% criterion. The T021 single new sample of 42s
does not reproduce on a quiet host; it is attributed to healthcheck quantization
(`start_period: 45s`, `interval: 15s`) plus post-build host load on a single reading,
not to the Java 25 runtime (all three quiet-host samples match the baseline to the poll).
§1/§3 CONDITIONAL is **resolved** for auth restart-to-healthy; api-service/announcement
restart timings still have no baseline and remain n/a.
