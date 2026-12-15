import { useEffect, useState } from 'react'

export const PAGE_SIZE = 20
/** Contract cap: the queue query builder clamps page size into 1..100. */
export const MAX_PAGE_SIZE = 100
/** Shown when a 401 expires the session; render with a link to /login. */
export const EXPIRED_SESSION_MESSAGE = 'Your session has expired. Please log in again.'
const DATE_PATTERN = /^\d{4}-\d{2}-\d{2}$/
const STATE_ALLOWLIST = new Set([
  'pending_verification',
  'verified',
  'rejected',
])

export interface QueueRow {
  id: string
  memberName: string
  state: string
  submittedAt: string
}

export interface NormalizedQueue {
  rows: QueueRow[]
  totalElements: number
  totalPages: number
}

export interface QueueQuery {
  churchId: string
  state: string
  from: string
  to: string
  page: number
  size: number
  retry: number
}

interface QueueControls {
  setRows: (rows: QueueRow[]) => void
  setTotalElements: (value: number) => void
  setTotalPages: (value: number) => void
  setLoading: (value: boolean) => void
  setFailed: (value: boolean) => void
  setSessionExpired: (value: boolean) => void
}

function readStoredChurchId(): string | null {
  try {
    const storages: Array<Storage | undefined> = [
      typeof sessionStorage === 'undefined' ? undefined : sessionStorage,
      typeof localStorage === 'undefined' ? undefined : localStorage,
    ]
    const keys = ['churchId', 'activeChurchId', 'church_id', 'selectedChurchId']
    for (const store of storages) {
      for (const key of keys) {
        const value = store?.getItem(key)?.trim()
        if (value) return value
      }
    }
  } catch {
    return null
  }
  return null
}

/**
 * Tier-first church scope: the authenticated session's tier.churchId is the
 * source of truth. Stored keys are an untrusted hint (a stale value from a
 * previous session must never widen scope), so a non-blank tier id always
 * wins over stored values. Returns '' when neither yields an id so callers
 * fail fast instead of requesting a default church.
 */
export function resolveChurchId(tierChurchId: string | number | null): string {
  if (tierChurchId !== null && tierChurchId !== undefined) {
    const text = String(tierChurchId).trim()
    if (text) return text
  }
  return readStoredChurchId() ?? ''
}

function clampQueueSize(size: number): number {
  if (!Number.isFinite(size)) return 1
  return Math.min(MAX_PAGE_SIZE, Math.max(1, Math.floor(size)))
}

function buildQueueUrl(query: Omit<QueueQuery, 'retry'>): string {
  const params = new URLSearchParams()
  if (STATE_ALLOWLIST.has(query.state)) params.set('state', query.state)
  if (DATE_PATTERN.test(query.from)) params.set('from', `${query.from}T00:00:00Z`)
  if (DATE_PATTERN.test(query.to)) params.set('to', `${query.to}T23:59:59Z`)
  params.set('page', String(Math.max(1, Math.floor(query.page) || 1)))
  params.set('size', String(clampQueueSize(query.size)))
  return `/api/v1/churches/${encodeURIComponent(query.churchId)}/verifications?${params.toString()}`
}

function normalizeRow(raw: unknown, index: number): QueueRow {
  const record = (raw !== null && typeof raw === 'object' ? raw : {}) as Record<string, unknown>
  const idRaw = record.id ?? record.memberId ?? record.submissionId
  const id = typeof idRaw === 'string' || typeof idRaw === 'number' ? String(idRaw) : `row-${index}`
  const nameRaw = record.memberName ?? record.member_name
  const memberName = typeof nameRaw === 'string' && nameRaw.trim() ? nameRaw : `Member ${id}`
  const stateRaw = record.state ?? record.status
  const state = typeof stateRaw === 'string' ? stateRaw : ''
  const atRaw = record.submittedAt ?? record.submitted_at
  return { id, memberName, state, submittedAt: typeof atRaw === 'string' ? atRaw : '' }
}

function normalizeQueuePayload(json: unknown, size: number): NormalizedQueue {
  const record = (json !== null && typeof json === 'object' ? json : {}) as Record<string, unknown>
  const rawRows = Array.isArray(record.content) ? record.content : Array.isArray(record.items) ? record.items : []
  const rows = rawRows.map((item, index) => normalizeRow(item, index))
  const totalRaw = typeof record.totalElements === 'number' ? record.totalElements : typeof record.total === 'number' ? record.total : rows.length
  const totalElements = Number.isFinite(totalRaw) && totalRaw >= 0 ? Math.floor(totalRaw) : rows.length
  const pagesRaw = typeof record.totalPages === 'number' ? record.totalPages : Math.ceil(totalElements / Math.max(size, 1))
  const totalPages = Number.isFinite(pagesRaw) && pagesRaw >= 0 ? Math.floor(pagesRaw) : 0
  return { rows, totalElements, totalPages }
}

function readAccessToken(): string | null {
  try {
    const token = typeof localStorage === 'undefined' ? null : localStorage.getItem('accessToken')?.trim()
    return token ? token : null
  } catch {
    return null
  }
}

/** Thrown when the queue API reports 401: the session has expired. */
export class QueueUnauthorizedError extends Error {
  constructor() {
    super('Queue request unauthorized: session expired')
    this.name = 'QueueUnauthorizedError'
  }
}

async function loadQueue(url: string, size: number, signal: AbortSignal): Promise<NormalizedQueue> {
  const token = readAccessToken()
  const init: RequestInit = token
    ? { signal, headers: { Authorization: `Bearer ${token}` } }
    : { signal }
  const response = await fetch(url, init)
  if (response.status === 401) {
    try {
      if (typeof localStorage !== 'undefined') localStorage.removeItem('accessToken')
    } catch {
      /* storage unavailable: nothing to purge */
    }
    throw new QueueUnauthorizedError()
  }
  if (!response.ok) throw new Error(`Queue request failed with status ${response.status}`)
  return normalizeQueuePayload(await response.json(), size)
}

function applyQueueResult(controls: QueueControls, result: NormalizedQueue): void {
  controls.setRows(result.rows)
  controls.setTotalElements(result.totalElements)
  controls.setTotalPages(result.totalPages)
  controls.setLoading(false)
}

function applyQueueFailure(controls: QueueControls): void {
  controls.setRows([])
  controls.setTotalElements(0)
  controls.setTotalPages(0)
  controls.setLoading(false)
  controls.setFailed(true)
}

function applyQueueUnauthorized(controls: QueueControls): void {
  applyQueueFailure(controls)
  controls.setSessionExpired(true)
}

function startQueueLoad(query: QueueQuery, controls: QueueControls): () => void {
  let active = true
  const controller = new AbortController()
  if (!query.churchId) {
    applyQueueFailure(controls)
    return () => undefined
  }
  controls.setLoading(true)
  controls.setFailed(false)
  controls.setSessionExpired(false)
  const size = clampQueueSize(query.size)
  loadQueue(buildQueueUrl({ ...query, size }), size, controller.signal).then((result) => {
    if (active) applyQueueResult(controls, result)
  }).catch((error: unknown) => {
    if (!active || controller.signal.aborted) return
    if (error instanceof QueueUnauthorizedError) applyQueueUnauthorized(controls)
    else applyQueueFailure(controls)
  })
  return () => {
    active = false
    controller.abort()
  }
}

/**
 * Church-scoped review queue. On 401 the stale accessToken is purged and
 * `sessionExpired` is set (rows cleared, failed:true). Consumers render
 * EXPIRED_SESSION_MESSAGE with a link to /login when it is true.
 */
export function useVerificationQueue(query: QueueQuery): NormalizedQueue & { loading: boolean; failed: boolean; sessionExpired: boolean } {
  const [rows, setRows] = useState<QueueRow[]>([])
  const [totalElements, setTotalElements] = useState(0)
  const [totalPages, setTotalPages] = useState(1)
  const [loading, setLoading] = useState(true)
  const [failed, setFailed] = useState(false)
  const [sessionExpired, setSessionExpired] = useState(false)
  const { churchId, state, from, to, page, size, retry } = query
  useEffect(() => startQueueLoad(
    { churchId, state, from, to, page, size, retry },
    { setRows, setTotalElements, setTotalPages, setLoading, setFailed, setSessionExpired },
  ), [churchId, state, from, to, page, size, retry])
  return { rows, totalElements, totalPages, loading, failed, sessionExpired }
}
