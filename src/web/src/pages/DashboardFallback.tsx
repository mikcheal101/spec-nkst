import { useEffect } from 'react'
import { useTranslation } from 'react-i18next'
import { alertBase, alertVariants } from '../shared/ui/primitives'

interface DashboardFallbackProps {
  guidanceKey?: string
  diagnostics?: unknown
}

// Machine status values the stats UI contract accepts.
const STATUSES = ['UNAVAILABLE', 'TIMEOUT', 'ERROR', 'DEGRADED']

// Reads machine status from diagnostics. Defaults to UNAVAILABLE.
function statusOf(diagnostics: unknown): string {
  const status = (diagnostics as { status?: unknown } | null)?.status
  return typeof status === 'string' && STATUSES.includes(status) ? status : 'UNAVAILABLE'
}

// Shows fallback copy. Uses English default until locales add keys. Writes diagnostics to telemetry only.
export default function DashboardFallback(props: DashboardFallbackProps) {
  const { guidanceKey = 'dashboard.fallbackGuidance', diagnostics } = props
  const { t } = useTranslation()
  useEffect(() => {
    if (diagnostics !== undefined) console.error('[dashboard-fallback]', diagnostics)
  }, [diagnostics])
  return (
    <div role="alert" data-status={statusOf(diagnostics)} className={`${alertBase} ${alertVariants.warning} dashboard-fallback stat-card-unavailable`}>
      <p className="font-medium">{t('dashboard.fallbackUnavailable', { defaultValue: 'Unable to load' })}</p>
      <p className="mt-1">{t(guidanceKey, { defaultValue: 'Please contact your technical team if this persists.' })}</p>
    </div>
  )
}
