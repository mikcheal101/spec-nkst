/**
 * T011 [US1] Web unit test for the verification review queue (TDD: red first).
 *
 * Planned component contract (implemented by T014 in
 * `src/web/src/features/members/components/VerificationReviewQueue.tsx`):
 * - Named export `VerificationReviewQueue`, rendered with no props (the
 *   component resolves the clerk's church scope from the session itself).
 * - Fetches the scoped queue via global `fetch` with query params
 *   `state`, `from`, `to`, `page`, `size`; JSON shape
 *   `{ content: Array<{ id, memberName, state, submittedAt }>, totalElements, totalPages }`.
 * - DOM contract (queried role-first, `data-testid` as fallback):
 *   `queue-state-filter`, `queue-from-filter`, `queue-to-filter`,
 *   `queue-totals` (mentions the scoped total), `queue-prev-page` /
 *   `queue-next-page` (also reachable as Previous/Next buttons),
 *   `queue-loading`, `queue-empty`, `queue-error` (+ Retry button).
 */
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { fireEvent, render, screen, waitFor } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { resetMemberTier, setMemberTier } from '../../../hooks/useMemberTier'
import { VerificationReviewQueue } from '../components/VerificationReviewQueue'

interface QueueRow {
  id: string
  memberName: string
  state: string
  submittedAt: string
}

interface QueuePage {
  content: QueueRow[]
  totalElements: number
  totalPages: number
}

function row(id: string, memberName: string, state = 'PENDING'): QueueRow {
  return { id, memberName, state, submittedAt: '2026-12-01' }
}

function page(content: QueueRow[], totalElements: number, totalPages: number): QueuePage {
  return { content, totalElements, totalPages }
}

function stubFetch(handler: (url: string) => QueuePage): { calls: string[] } {
  const calls: string[] = []
  vi.spyOn(globalThis, 'fetch').mockImplementation(async (input: string | URL | Request) => {
    const url = typeof input === 'string' ? input : input instanceof URL ? input.href : input.url
    calls.push(url)
    return new Response(JSON.stringify(handler(url)), {
      headers: { 'Content-Type': 'application/json' },
    })
  })
  return { calls }
}

function stubFetchFailure(error: Error): { calls: string[] } {
  const calls: string[] = []
  vi.spyOn(globalThis, 'fetch').mockImplementation(async (input: string | URL | Request) => {
    calls.push(typeof input === 'string' ? input : input instanceof URL ? input.href : input.url)
    throw error
  })
  return { calls }
}

function getStateFilter(): HTMLElement {
  return (
    screen.queryByTestId('queue-state-filter') ??
    screen.getByRole('combobox', { name: /state/i })
  )
}

function getFromFilter(): HTMLElement {
  return screen.queryByTestId('queue-from-filter') ?? screen.getByLabelText(/from/i)
}

function getToFilter(): HTMLElement {
  return screen.queryByTestId('queue-to-filter') ?? screen.getByLabelText(/to/i)
}

function getTotals(): HTMLElement {
  return screen.queryByTestId('queue-totals') ?? screen.getByText(/of\s+\d+/i)
}

function getNextButton(): HTMLElement {
  return screen.queryByTestId('queue-next-page') ?? screen.getByRole('button', { name: /next/i })
}

function getPrevButton(): HTMLElement {
  return (
    screen.queryByTestId('queue-prev-page') ?? screen.getByRole('button', { name: /prev/i })
  )
}

function getLoading(): HTMLElement | null {
  return (
    screen.queryByTestId('queue-loading') ??
    screen.queryByRole('progressbar') ??
    screen.queryByRole('status')
  )
}

function getEmpty(): HTMLElement | null {
  return screen.queryByTestId('queue-empty') ?? screen.queryByText(/no .*submission/i)
}

function getError(): HTMLElement | null {
  return (
    screen.queryByTestId('queue-error') ??
    screen.queryByText(/failed to load|something went wrong|error loading/i)
  )
}

afterEach(() => {
  vi.restoreAllMocks()
  resetMemberTier()
})

beforeEach(() => {
  // Seed the session tier scope: resolveChurchId('') fails fast with no
  // fetch, so every render below runs against an explicit church scope.
  setMemberTier({ churchId: '1' })
})

describe('VerificationReviewQueue (US1, T011)', () => {
  it('renders state/date filters, scoped rows, totals, and paging controls', async () => {
    stubFetch(() => page([row('v1', 'Adaeze Okafor'), row('v2', 'Emeka Nwosu')], 2, 1))
    render(<VerificationReviewQueue />)

    expect(getStateFilter()).toBeInTheDocument()
    expect(getFromFilter()).toBeInTheDocument()
    expect(getToFilter()).toBeInTheDocument()
    expect(await screen.findByText('Adaeze Okafor')).toBeInTheDocument()
    expect(screen.getByText('Emeka Nwosu')).toBeInTheDocument()
    expect(getTotals().textContent ?? '').toContain('2')
    expect(getPrevButton()).toBeInTheDocument()
    expect(getNextButton()).toBeInTheDocument()
  })

  it('refetches with the selected state and shows only that slice', async () => {
    const { calls } = stubFetch((url) =>
      url.includes('state=verified')
        ? page([row('v9', 'Grace Adeyemi', 'verified')], 1, 1)
        : page([row('v1', 'Adaeze Okafor'), row('v2', 'Emeka Nwosu')], 2, 1),
    )
    const user = userEvent.setup()
    render(<VerificationReviewQueue />)
    await screen.findByText('Adaeze Okafor')

    await user.selectOptions(getStateFilter(), 'verified')

    await waitFor(() => expect(calls.some((url) => url.includes('state=verified'))).toBe(true))
    expect((getStateFilter() as HTMLSelectElement).value).toBe('verified')
    expect(await screen.findByText('Grace Adeyemi')).toBeInTheDocument()
    expect(screen.queryByText('Adaeze Okafor')).not.toBeInTheDocument()
    expect(getTotals().textContent ?? '').toContain('1')
  })

  it('refetches with the chosen date range', async () => {
    const { calls } = stubFetch(() => page([row('v1', 'Adaeze Okafor')], 1, 1))
    render(<VerificationReviewQueue />)
    await screen.findByText('Adaeze Okafor')

    fireEvent.change(getFromFilter(), { target: { value: '2026-12-01' } })
    fireEvent.change(getToFilter(), { target: { value: '2026-12-10' } })

    await waitFor(() =>
      expect(
        calls.some((url) => url.includes('from=2026-12-01') && url.includes('to=2026-12-10')),
      ).toBe(true),
    )
  })

  it('pages through the scoped set while totals stay fixed', async () => {
    const { calls } = stubFetch((url) =>
      url.includes('page=2')
        ? page([row('v3', 'Chiamaka Eze')], 3, 2)
        : page([row('v1', 'Adaeze Okafor'), row('v2', 'Emeka Nwosu')], 3, 2),
    )
    const user = userEvent.setup()
    render(<VerificationReviewQueue />)
    await screen.findByText('Adaeze Okafor')
    expect(getTotals().textContent ?? '').toContain('3')

    await user.click(getNextButton())

    await waitFor(() => expect(calls.some((url) => url.includes('page=2'))).toBe(true))
    expect(await screen.findByText('Chiamaka Eze')).toBeInTheDocument()
    expect(screen.queryByText('Adaeze Okafor')).not.toBeInTheDocument()
    expect(getTotals().textContent ?? '').toContain('3')

    await user.click(getPrevButton())
    expect(await screen.findByText('Adaeze Okafor')).toBeInTheDocument()
  })

  it('shows a loading state while the queue is fetching', async () => {
    let resolveQueue: (value: QueuePage) => void = () => undefined
    const pending = new Promise<QueuePage>((resolve) => {
      resolveQueue = resolve
    })
    vi.spyOn(globalThis, 'fetch').mockImplementation(async () => {
      const body = await pending
      return new Response(JSON.stringify(body), {
        headers: { 'Content-Type': 'application/json' },
      })
    })
    render(<VerificationReviewQueue />)

    expect(getLoading()).not.toBeNull()

    resolveQueue(page([row('v1', 'Adaeze Okafor')], 1, 1))
    expect(await screen.findByText('Adaeze Okafor')).toBeInTheDocument()
  })

  it('shows an empty state when the scoped set has no rows', async () => {
    stubFetch(() => page([], 0, 0))
    render(<VerificationReviewQueue />)

    await waitFor(() => expect(getEmpty()).not.toBeNull())
    expect(screen.queryByText('Adaeze Okafor')).not.toBeInTheDocument()
  })

  it('omits state and submittedAt spans when the row lacks them', async () => {
    const bare = { id: 'v-bare', memberName: 'No Meta' } as unknown as QueueRow
    stubFetch(() => page([bare], 1, 1))
    render(<VerificationReviewQueue />)

    await screen.findByText('No Meta')
    expect(screen.getByText('No Meta').closest('li')?.textContent?.trim()).toBe('No Meta')
  })

  it('renders mixed rows with and without optional spans', async () => {
    const bare = { id: 'v-bare', memberName: 'No Meta' } as unknown as QueueRow
    stubFetch(() => page([row('v1', 'Adaeze Okafor'), bare], 2, 1))
    render(<VerificationReviewQueue />)

    await screen.findByText('Adaeze Okafor')
    await screen.findByText('No Meta')
    expect(screen.getByText('Adaeze Okafor').closest('li')?.textContent ?? '').toContain('2026-12-01')
    expect(screen.getByText('No Meta').closest('li')?.textContent?.trim()).toBe('No Meta')
  })

  it('disables both pager buttons on a single page with exact totals text', async () => {
    stubFetch(() => page([row('v1', 'Adaeze Okafor')], 1, 1))
    render(<VerificationReviewQueue />)

    await screen.findByText('Adaeze Okafor')
    expect(getPrevButton()).toBeDisabled()
    expect(getNextButton()).toBeDisabled()
    expect(getTotals().textContent ?? '').toBe('Showing 1 of 1 submissions')
  })

  it('enables next but not prev on the first of several pages', async () => {
    stubFetch(() => page([row('v1', 'Adaeze Okafor')], 2, 2))
    render(<VerificationReviewQueue />)

    await screen.findByText('Adaeze Okafor')
    expect(getPrevButton()).toBeDisabled()
    expect(getNextButton()).not.toBeDisabled()
  })

  it('disables paging while the queue is loading', async () => {
    let resolveQueue: (value: QueuePage) => void = () => undefined
    const pending = new Promise<QueuePage>((resolve) => {
      resolveQueue = resolve
    })
    vi.spyOn(globalThis, 'fetch').mockImplementation(async () => {
      const body = await pending
      return new Response(JSON.stringify(body), {
        headers: { 'Content-Type': 'application/json' },
      })
    })
    render(<VerificationReviewQueue />)

    expect(getLoading()).not.toBeNull()
    expect(getPrevButton()).toBeDisabled()
    expect(getNextButton()).toBeDisabled()

    resolveQueue(page([row('v1', 'Adaeze Okafor')], 1, 1))
    expect(await screen.findByText('Adaeze Okafor')).toBeInTheDocument()
  })

  it('shows an error state with retry when loading fails', async () => {
    stubFetchFailure(new Error('network down'))
    render(<VerificationReviewQueue />)

    await waitFor(() => expect(getError()).not.toBeNull())
    const retry =
      screen.queryByTestId('queue-retry') ?? screen.getByRole('button', { name: /retry|try again/i })

    vi.restoreAllMocks()
    stubFetch(() => page([row('v1', 'Adaeze Okafor')], 1, 1))
    await userEvent.setup().click(retry)

    expect(await screen.findByText('Adaeze Okafor')).toBeInTheDocument()
  })
})
