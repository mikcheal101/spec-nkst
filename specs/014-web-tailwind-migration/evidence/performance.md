# Performance Evidence — SC-005

**Measured**: 2026-12-05
**Build**: `npm run build` (production, Vite 6.4.6), `vite preview` on `http://localhost:4173`
**Tool**: `evidence/tools/perf-measure.mjs` (Playwright Chromium + CDP network/CPU emulation)
**Surface**: `/dashboard`, authenticated with a decoded-claims token; `/api/v1/me/permissions`
and `/api/v1/dashboard/counters` stubbed with fixed read-only payloads.

## Profiles

| Profile | Latency | Download | Upload | CPU throttle |
|---|---|---|---|---|
| Fast 3G | 150 ms | 1.6 Mbps | 750 kbps | 4× |
| 4G | 170 ms | 9 Mbps | 1.5 Mbps | 4× |

Each sample waits for the first `.stat-card-value` (primary content), then records LCP and
CLS after a 1.5 s settle window. Five samples per profile, measured in isolation (no concurrent
test suite competing for CPU).

## Results

| Profile | Samples (ms) | Median content | Median LCP | Max CLS | KPI cards |
|---|---|---|---:|---:|---:|---:|
| Fast 3G | 2,233 · 2,368 · 2,216 · 2,371 · 2,217 | **2,233 ms** | 1,872 ms | **0** | 5 |
| 4G | 1,072 · 1,076 · 1,064 · 1,069 · 1,082 | **1,072 ms** | 992 ms | **0** | 5 |

## Verdict

- **SC-005 target**: primary content ≤ 2,500 ms on fast 3G/4G, CLS ≤ 0.1.
- **Fast 3G**: 2,233 ms — **PASS** (267 ms headroom).
- **4G**: 1,072 ms — **PASS**.
- **CLS**: 0 in every sample — **PASS**.
- Exactly **5 KPI cards** render, confirming the dashboard scope decision (no chart, no new
  metrics, no new request).

## Measurement note

An earlier run executed concurrently with the full Vitest/coverage suite on the same host
produced a 2,970 ms median under 4× CPU throttling. The browser profile was identical; the
difference was host CPU contention. The isolated run above is the recorded result. This
sensitivity is expected on a developer workstation and should be re-checked on CI hardware
with the stack idle.

## Reproduction

```bash
cd src/web
npm run build
npm run preview -- --port 4173 --strictPort
# separate shell (do not run other CPU-heavy work concurrently):
cd src/web
WEB_ROOT="$PWD" PERF_URL=http://localhost:4173/dashboard PERF_ITERATIONS=5 \
  node ../../specs/014-web-tailwind-migration/evidence/tools/perf-measure.mjs
```

The script seeds only a client-side decoded token and stubs read-only GET endpoints; it does
not touch a real backend or mutate data.
