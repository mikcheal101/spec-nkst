import { useState } from 'react'
import { useMemberTier } from '../../../hooks/useMemberTier'
import { useVerificationQueue } from '../hooks/useVerificationQueue'
import {
  EXPIRED_SESSION_MESSAGE,
  PAGE_SIZE,
  resolveChurchId,
  type QueueRow,
} from '../logic/verificationQueue'

interface FilterBarProps {
  stateFilter: string
  from: string
  to: string
  onState: (value: string) => void
  onFrom: (value: string) => void
  onTo: (value: string) => void
}

function QueueFilterBar(props: FilterBarProps) {
  return (
    <div role="toolbar" aria-label="Verification queue filters">
      <label>
        State
        <select data-testid="queue-state-filter" aria-label="State" value={props.stateFilter} onChange={(event) => props.onState(event.target.value)}>
          <option value="">All states</option>
          <option value="pending_verification">Pending</option>
          <option value="verified">Approved</option>
          <option value="rejected">Rejected</option>
        </select>
      </label>
      <label>
        From
        <input data-testid="queue-from-filter" aria-label="From" type="date" value={props.from} onChange={(event) => props.onFrom(event.target.value)} />
      </label>
      <label>
        To
        <input data-testid="queue-to-filter" aria-label="To" type="date" value={props.to} onChange={(event) => props.onTo(event.target.value)} />
      </label>
    </div>
  )
}

function QueueRows(props: { rows: QueueRow[] }) {
  return (
    <ul aria-label="Verification submissions">
      {props.rows.map((row) => (
        <li key={row.id}>
          <span>{row.memberName}</span>
          {row.state ? <span> {row.state}</span> : null}
          {row.submittedAt ? <span> {row.submittedAt}</span> : null}
        </li>
      ))}
    </ul>
  )
}

function QueuePager(props: { page: number; totalPages: number; loading: boolean; onPrev: () => void; onNext: () => void }) {
  const prevDisabled = props.loading || props.page <= 1
  const nextDisabled = props.loading || (props.totalPages > 0 && props.page >= props.totalPages)
  return (
    <nav aria-label="Verification queue pages">
      <button type="button" data-testid="queue-prev-page" disabled={prevDisabled} onClick={props.onPrev}>
        Previous
      </button>
      <button type="button" data-testid="queue-next-page" disabled={nextDisabled} onClick={props.onNext}>
        Next
      </button>
    </nav>
  )
}

function QueueStateViews(props: { loading: boolean; failed: boolean; sessionExpired: boolean; rows: QueueRow[]; onRetry: () => void }) {
  return (
    <>
      {props.loading ? (
        <p data-testid="queue-loading" role="status">
          Loading review queue…
        </p>
      ) : null}
      {props.failed && !props.loading ? (
        <div data-testid="queue-error" role="alert">
          {props.sessionExpired ? (
            <p data-testid="queue-expired">
              {EXPIRED_SESSION_MESSAGE} <a href="/login">Log in again</a>
            </p>
          ) : (
            <p>Failed to load the review queue.</p>
          )}
          <button type="button" data-testid="queue-retry" onClick={props.onRetry}>
            Retry
          </button>
        </div>
      ) : null}
      {!props.loading && !props.failed && props.rows.length === 0 ? (
        <p data-testid="queue-empty">No submissions found for this church scope.</p>
      ) : null}
      {!props.loading && !props.failed && props.rows.length > 0 ? <QueueRows rows={props.rows} /> : null}
    </>
  )
}

/** Church-scoped verification review queue with state/date filters and paging. */
export function VerificationReviewQueue() {
  const tier = useMemberTier()
  const churchId = resolveChurchId(tier.churchId)
  const [stateFilter, setStateFilter] = useState('')
  const [from, setFrom] = useState('')
  const [to, setTo] = useState('')
  const [page, setPage] = useState(1)
  const [retry, setRetry] = useState(0)
  const queue = useVerificationQueue({ churchId, state: stateFilter, from, to, page, size: PAGE_SIZE, retry })
  const selectState = (value: string) => {
    setStateFilter(value)
    setPage(1)
  }
  const changeFrom = (value: string) => {
    setFrom(value)
    setPage(1)
  }
  return (
    <section aria-label="Verification review queue">
      <h1>Verification review queue</h1>
      <QueueFilterBar stateFilter={stateFilter} from={from} to={to} onState={selectState} onFrom={changeFrom} onTo={(value) => { setTo(value); setPage(1) }} />
      <p data-testid="queue-totals">
        Showing {queue.rows.length} of {queue.totalElements} submissions
      </p>
      <QueueStateViews loading={queue.loading} failed={queue.failed} sessionExpired={queue.sessionExpired} rows={queue.rows} onRetry={() => setRetry((value) => value + 1)} />
      <QueuePager page={page} totalPages={queue.totalPages} loading={queue.loading} onPrev={() => setPage((value) => Math.max(1, value - 1))} onNext={() => setPage((value) => value + 1)} />
    </section>
  )
}
