import { useEffect, useState } from 'react'
import {
  buildQueueUrl,
  clampQueueSize,
  loadQueue,
  QueueUnauthorizedError,
  type NormalizedQueue,
  type QueueControls,
  type QueueQuery,
  type QueueRow,
} from '../logic/verificationQueue'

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
