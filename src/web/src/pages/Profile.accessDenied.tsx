import { useTranslation } from 'react-i18next'
import { ApiError } from '../shared/utils/error'

// True 403/404 only. Network and 5xx faults stay on load-error path.
export function isAccessDeniedError(err: unknown): boolean {
  if (err instanceof ApiError) return err.status === 403 || err.status === 404
  const shape = err as { status?: number; errorMeta?: { status?: number } } | null
  const status = shape?.status ?? shape?.errorMeta?.status
  return status === 403 || status === 404
}

// Fail-closed denial for the main gate only. Shows exact copy with no retry and no data.
export default function AccessDeniedPanel() {
  const { t } = useTranslation()
  return (
    <div
      className="rounded-md border px-4 py-3 text-sm leading-relaxed border-danger/25 bg-danger-surface text-danger"
      role="alert"
      data-testid="profile-access-denied"
    >
      <h2 className="text-base font-semibold">{t('profile.accessDeniedTitle')}</h2>
      <p className="mt-1">{t('profile.accessDeniedBody')}</p>
    </div>
  )
}
