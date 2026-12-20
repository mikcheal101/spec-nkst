import { ApiError } from '../../../shared/utils/error'

/** Coded error text: `CODE: message` so 400/422/409 states stay identifiable. */
export function codedMessage(err: unknown): string {
  const base = err instanceof Error ? err.message : 'Request failed'
  return err instanceof ApiError && err.code ? `${err.code}: ${base}` : base
}
