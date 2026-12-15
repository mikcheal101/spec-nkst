import { useEffect, useState } from 'react'

export const PAGE_SIZE = 20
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

export function resolveChurchId(tierChurchId: string | number | null): string {
  if (tierChurchId !== null && tierChurchId !== undefined) {
    const text = String(tierChurchId).trim()
    if (text) return text
  }
  return readStoredChurchId() ?? '1'
}

function buildQueueUrl(query: Omit<QueueQuery, 'retry'>): string {
  const params = new URLSearchParams()
  if (STATE_ALLOWLIST.has(query.state)) params.set('state', query.state)
  if (DATE_PATTERN.test(query.from)) params.set('from', `${query.from}T00:00:00Z`)
  if (DATE_PATTERN.test(query.to)) params.set('to', `${query.to}T23:59:59Z`)
  params.set('page', String(Math.max(1, Math.floor(query.page) || 1)))
  params.set('size', String(query.size))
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

async function loadQueue(url: string, size: number, signal: AbortSignal): Promise<NormalizedQueue> {
  const token = readAccessToken()
  const init: RequestInit = token
    ? { signal, headers: { Authorization: `Bearer ${token}` } }
    : { signal }
  const response = await fetch(url, init)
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

function startQueueLoad(query: QueueQuery, controls: QueueControls): () => void {
  let active = true
  const controller = new AbortController()
  if (!query.churchId) {
    applyQueueFailure(controls)
    return () => undefined
  }
  controls.setLoading(true)
  controls.setFailed(false)
  loadQueue(buildQueueUrl(query), query.size, controller.signal).then((result) => {
    if (active) applyQueueResult(controls, result)
  }).catch(() => {
    if (active && !controller.signal.aborted) applyQueueFailure(controls)
  })
  return () => {
    active = false
    controller.abort()
  }
}

export function useVerificationQueue(query: QueueQuery): NormalizedQueue & { loading: boolean; failed: boolean } {
  const [rows, setRows] = useState<QueueRow[]>([])
  const [totalElements, setTotalElements] = useState(0)
  const [totalPages, setTotalPages] = useState(1)
  const [loading, setLoading] = useState(true)
  const [failed, setFailed] = useState(false)
  const { churchId, state, from, to, page, size, retry } = query
  useEffect(() => startQueueLoad(
    { churchId, state, from, to, page, size, retry },
    { setRows, setTotalElements, setTotalPages, setLoading, setFailed },
  ), [churchId, state, from, to, page, size, retry])
  return { rows, totalElements, totalPages, loading, failed }
}
