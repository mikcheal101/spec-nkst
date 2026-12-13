import { useEffect } from 'react'
import { useTranslation } from 'react-i18next'
import { alertBase, alertVariants } from '../shared/ui/primitives'

interface DashboardFallbackProps {
  guidanceKey?: string
  diagnostics?: unknown
}

// Shows plain fallback copy. Writes diagnostics to telemetry only.
export default function DashboardFallback(props: DashboardFallbackProps) {
  const { guidanceKey = 'dashboard.fallbackGuidance', diagnostics } = props
  const { t } = useTranslation()
  useEffect(() => {
    if (diagnostics !== undefined) console.error('[dashboard-fallback]', diagnostics)
  }, [diagnostics])
  return (
    <div role="alert" className={`${alertBase} ${alertVariants.warning} dashboard-fallback stat-card-unavailable`}>
      <p className="font-medium">{t('dashboard.fallbackUnavailable')}</p>
      <p className="mt-1">{t(guidanceKey)}</p>
    </div>
  )
}
