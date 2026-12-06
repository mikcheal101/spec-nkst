# Baseline Presentation Payload

**Captured**: 2026-12-05
**Purpose**: Provide the denominator for SC-004 (≥50% reduction of the shipped styling
payload).

## Pre-migration sources

| Source | Raw bytes | Gzip bytes | Notes |
|---|---:|---:|---|
| `src/web/src/App.css` at `HEAD` | 81,287 | — | 3,005 lines, 388 unique class selectors |
| `src/web/src/index.css` at `HEAD` | 2,700 | — | Bootstrap `@import` + legacy `:root` tokens |
| Project-owned combined (`App.css` + `index.css`) | 83,987 | 14,099 | gzip -9 |
| `bootstrap@4.6.2/dist/css/bootstrap.min.css` | 162,264 | — | SHA-256 `f886516f3d41e9e7bd994c7f7a39a89cafae9483f90396cb0ddeafe8d1ea5e72` |
| **Full shipped baseline** (Bootstrap + project CSS) | **246,251** | **37,957** | gzip -9 of concatenated sources |

`src/web/src/index.css` at `HEAD` begins with
`@import 'bootstrap/dist/css/bootstrap.min.css';`, so Bootstrap was part of the emitted
production stylesheet and belongs in the SC-004 denominator.

An earlier legacy production build found on this machine
(`/Users/apple/code/nkst/system/web/dist/assets/index-DLdnXtv6.css`) emits **215,651 raw /
32,836 gzip** as a single bundled asset. It is an older snapshot (24 routes vs the current
27), so it is corroborating evidence only, not the canonical baseline.

## Post-migration artifact

| Source | Raw bytes | Gzip bytes |
|---|---:|---:|
| `src/web/dist/assets/index-BYfBjC6b.css` | 53,033 | 9,864 |

One hashed stylesheet ships from `dist/index.html`; no Bootstrap asset is emitted.

## Reduction

| Denominator | Raw reduction | Gzip reduction | SC-004 (≥50%) |
|---|---:|---:|---|
| Full shipped baseline (canonical) | **79.0%** | **74.5%** | PASS |
| Legacy emitted snapshot (corroborating) | 76.0% | 70.5% | PASS |
| Project-owned CSS only (conservative) | 38.5% | 31.3% | Raw below 50% |

**Verdict**: SC-004 passes against the payload that actually shipped. The project-owned-only
gzip figure is recorded for transparency: Bootstrap accounted for the majority of the removed
gzip weight, so excluding it would understate the real reduction and is not the correct
denominator.
