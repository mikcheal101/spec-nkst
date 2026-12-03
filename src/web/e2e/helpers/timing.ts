import fs from 'node:fs'
import path from 'node:path'
import type { Locator, Page, Response } from '@playwright/test'

/**
 * Quantitative timing helper for the integrated onboarding journey (SC-004, SC-010,
 * SC-013). Marks are taken with `performance.now()` from explicit start/end events,
 * never inferred from test duration: the final member-create response event starts a
 * notification sample, the gated sign-in response starts an onboarding or rotation
 * sample, and the visible outcome / first authorized render ends it.
 */
export const TIMING_THRESHOLDS = {
  /** SC-004: notification p95 <= 2 s. */
  notificationP95Ms: 2000,
  /** SC-010: every measured onboarding account < 2 min. */
  onboardingMaxMs: 120_000,
  /** SC-013: sign-in p95 < 2 s. */
  signInP95Ms: 2000,
  /** SC-013: first-login rotation p95 < 2 s. */
  firstLoginRotationP95Ms: 2000,
} as const

export type TimingScenario =
  | 'notification'
  | 'onboarding'
  | 'sign-in'
  | 'first-login-rotation'

export interface TimingMark {
  readonly scenario: TimingScenario
  readonly label: string
  readonly startedAt: number
}

export interface TimingSample {
  scenario: TimingScenario
  label: string
  durationMs: number
  recordedAt: string
}

export interface TimingSummary {
  count: number
  minMs: number
  p50Ms: number
  p95Ms: number
  maxMs: number
}

const samples: TimingSample[] = []

export function startTiming(
  scenario: TimingScenario,
  label = scenario,
  startedAt = performance.now(),
): TimingMark {
  return { scenario, label, startedAt }
}

/**
 * Start a mark when the first matching response event reaches the browser. The
 * returned mark can be completed with `finishTiming` after the dependent UI state is
 * visible, so the measured window is response-to-render rather than click-to-render.
 */
export async function startAfterResponse(
  page: Page,
  matcher: string | ((response: Response) => boolean),
  action: () => Promise<unknown>,
  scenario: TimingScenario,
  label = scenario,
): Promise<TimingMark> {
  const predicate =
    typeof matcher === 'string'
      ? (response: Response) => response.url().includes(matcher)
      : matcher

  let settle: ((at: number | null) => void) | undefined
  const observed = new Promise<number | null>((resolve) => {
    settle = resolve
  })
  const listener = (response: Response) => {
    if (predicate(response)) settle?.(performance.now())
  }

  page.on('response', listener)
  const timer = setTimeout(() => settle?.(null), 15_000)
  try {
    await action()
    const responseAt = await observed
    if (responseAt === null) {
      throw new Error(`No matching response observed for timing scenario "${label}"`)
    }
    return startTiming(scenario, label, responseAt)
  } finally {
    clearTimeout(timer)
    page.off('response', listener)
  }
}

/**
 * Measure the window from the final `POST /api/v1/members` response to the outcome
 * notification becoming visible. `action` should only trigger the submission; this
 * helper waits for both the response event and the visible notification itself.
 */
export async function measureNotificationLatency(
  page: Page,
  notification: Locator,
  action: () => Promise<unknown>,
  label = 'member-create-outcome',
): Promise<number> {
  const mark = await startAfterResponse(
    page,
    (response) =>
      response.request().method() === 'POST' &&
      new URL(response.url()).pathname === '/api/v1/members',
    action,
    'notification',
    label,
  )
  await notification.waitFor({ state: 'visible', timeout: 5000 })
  return finishTiming(mark)
}

/** Finish a mark and store the duration as a sample. Returns the duration in ms. */
export function finishTiming(mark: TimingMark, endedAt = performance.now()): number {
  return recordTiming(mark.scenario, mark.label, mark.startedAt, endedAt)
}

/** Store an already-measured duration as a sample. Returns the duration in ms. */
export function recordTiming(
  scenario: TimingScenario,
  label: string,
  startedAt: number,
  endedAt = performance.now(),
): number {
  const durationMs = Math.max(0, endedAt - startedAt)
  samples.push({
    scenario,
    label,
    durationMs,
    recordedAt: new Date().toISOString(),
  })
  return durationMs
}

/** Measure a callback from start to completion and record it. */
export async function measure<T>(
  scenario: TimingScenario,
  label: string,
  action: () => Promise<T>,
): Promise<T> {
  const mark = startTiming(scenario, label)
  const result = await action()
  finishTiming(mark)
  return result
}

export function getTimingSamples(): TimingSample[] {
  return samples.map((sample) => ({ ...sample }))
}

export function resetTiming(): void {
  samples.length = 0
}

/** Nearest-rank percentile, matching the repository's search latency evidence. */
export function percentile(values: number[], fraction: number): number {
  if (values.length === 0) return 0
  const sorted = [...values].sort((a, b) => a - b)
  return sorted[Math.min(sorted.length - 1, Math.ceil(fraction * sorted.length) - 1)]
}

export function summarize(values: number[]): TimingSummary {
  if (values.length === 0) {
    return { count: 0, minMs: 0, p50Ms: 0, p95Ms: 0, maxMs: 0 }
  }
  return {
    count: values.length,
    minMs: Math.min(...values),
    p50Ms: percentile(values, 0.5),
    p95Ms: percentile(values, 0.95),
    maxMs: Math.max(...values),
  }
}

/**
 * Assert the 95th percentile against a threshold. SC-004 is stated as `<= 2 s`,
 * so the default is inclusive; pass `{ inclusive: false }` for `p95 < 2 s` (SC-013).
 */
export function assertP95(
  samplesOrDurations: number[] | TimingSample[],
  thresholdMs: number,
  label: string,
  options: { inclusive?: boolean } = {},
): number {
  const durations = toDurations(samplesOrDurations)
  const p95 = percentile(durations, 0.95)
  const inclusive = options.inclusive ?? true
  const failed = inclusive ? p95 > thresholdMs : p95 >= thresholdMs
  if (failed) {
    throw new Error(
      `${label}: p95 ${p95.toFixed(1)} ms is not ${inclusive ? 'within' : 'under'} ${thresholdMs} ms (n=${durations.length})`,
    )
  }
  return p95
}

/** Assert the maximum. SC-010 is stated as `max < 2 min`, so the default is exclusive. */
export function assertMax(
  samplesOrDurations: number[] | TimingSample[],
  thresholdMs: number,
  label: string,
  options: { inclusive?: boolean } = {},
): number {
  const durations = toDurations(samplesOrDurations)
  const max = durations.length === 0 ? 0 : Math.max(...durations)
  const inclusive = options.inclusive ?? false
  const failed = inclusive ? max > thresholdMs : max >= thresholdMs
  if (failed) {
    throw new Error(
      `${label}: max ${max.toFixed(1)} ms is not ${inclusive ? 'within' : 'under'} ${thresholdMs} ms (n=${durations.length})`,
    )
  }
  return max
}

export interface TimingReport {
  generatedAt: string
  thresholds: typeof TIMING_THRESHOLDS
  scenarios: Partial<Record<TimingScenario, TimingSummary>>
  samples: TimingSample[]
}

export function buildTimingReport(): TimingReport {
  const scenarios: Partial<Record<TimingScenario, TimingSummary>> = {}
  for (const scenario of new Set(samples.map((sample) => sample.scenario))) {
    scenarios[scenario] = summarize(
      samples.filter((sample) => sample.scenario === scenario).map((sample) => sample.durationMs),
    )
  }
  return {
    generatedAt: new Date().toISOString(),
    thresholds: TIMING_THRESHOLDS,
    scenarios,
    samples: getTimingSamples(),
  }
}

/**
 * Persist the collected samples. Defaults to `src/web/test-results/timing.json` as
 * required by T143, creating the directory when the Playwright run has not yet.
 */
export function writeTimingReport(
  filePath = path.resolve(process.cwd(), 'test-results', 'timing.json'),
): TimingReport {
  const report = buildTimingReport()
  fs.mkdirSync(path.dirname(filePath), { recursive: true })
  fs.writeFileSync(filePath, JSON.stringify(report, null, 2))
  return report
}

function toDurations(samplesOrDurations: number[] | TimingSample[]): number[] {
  if (samplesOrDurations.length === 0) return []
  return typeof samplesOrDurations[0] === 'number'
    ? (samplesOrDurations as number[])
    : (samplesOrDurations as TimingSample[]).map((sample) => sample.durationMs)
}
