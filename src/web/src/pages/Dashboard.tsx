import { useTranslation } from 'react-i18next'
import type { ComponentType, ReactNode } from 'react'
import { useAuth } from '../context/AuthContext'
import { useDashboardCounters } from '../hooks/useDashboard'
import Skeleton from '../shared/components/Skeleton'
import { badgeBase, badgeVariants, cardBase } from '../shared/ui/primitives'
import {
  BanknoteIcon,
  ChurchIcon,
  ClipboardIcon,
  UsersIcon,
} from '../components/icons'
import DashboardFallback from './DashboardFallback'
import type { CounterAvailability, DashboardCounters } from '../services/api'

function formatNaira(amount: number): string {
  return '₦' + amount.toLocaleString(undefined, { maximumFractionDigits: 2 })
}

type CounterName = 'members' | 'contributions' | 'churches' | 'projects' | 'announcements'

// Renders plain fallback. Logs full diagnostics to telemetry only.
function fallbackValue(name: CounterName, availability?: CounterAvailability): ReactNode {
  const diagnostics = { name, status: availability?.status ?? 'UNAVAILABLE', reason: availability?.reason ?? null }
  return <DashboardFallback diagnostics={diagnostics} />
}

function counterValue(counters: DashboardCounters | undefined, name: CounterName, formatter?: (value: number) => string): ReactNode {
  const availability = counters?.availability?.[name]
  if (!availability || availability.status !== 'AVAILABLE') return fallbackValue(name, availability)
  const legacy = counters?.[name]
  if (legacy === undefined) return fallbackValue(name, availability)
  return formatter ? formatter(legacy) : legacy.toLocaleString()
}

type Translate = (key: string, options?: Record<string, unknown>) => string

function kpiItems(counters: DashboardCounters | undefined, t: Translate) {
  const names: CounterName[] = ['members', 'contributions', 'churches', 'projects', 'announcements']
  return names.map((name) => ({
    key: name,
    label: t(`dashboard.${name}`),
    value: counterValue(counters, name, name === 'contributions' ? formatNaira : undefined),
  }))
}

function VerseBanner({ message }: { message?: string | null }) {
  const { t } = useTranslation()
  const index = new Date().getDate() % 5
  return (
    <div className="rounded-card border border-accent/20 bg-accent/5 p-5 text-center">
      <div className="text-base italic text-ink-secondary">&ldquo;{message ?? t(`verses.${index}.text`)}&rdquo;</div>
      {!message && <div className="mt-2 text-xs font-semibold text-ink-secondary verse-ref">&mdash; {t(`verses.${index}.ref`)}</div>}
    </div>
  )
}

function KpiGrid({ items }: { items: Array<{ key: string; label: string; value: ReactNode }> }) {
  return (
    <>
      {items.map((item) => (
        <div key={item.key} className="relative min-w-0 max-w-full rounded-card border border-line bg-surface p-5 shadow-card stat-card">
          <div className="min-w-0 max-w-full break-words text-sm font-medium text-ink-secondary stat-card-label">{item.label}</div>
          <div className="mt-3 min-w-0 max-w-full break-words text-3xl font-bold tabular-nums text-ink stat-card-value">{item.value}</div>
        </div>
      ))}
    </>
  )
}

interface ModuleDef {
  titleKey: string
  descKey: string
  Icon: ComponentType<{ size?: number }>
}

// One module card. Uses shared card base, shadow, hover lift, badge.
function ModuleCard({ titleKey, descKey, Icon }: ModuleDef) {
  const { t } = useTranslation()
  return (
    <div className={`${cardBase} module-card min-w-0 max-w-full p-5 transition-transform duration-150 ease-standard hover:-translate-y-0.5 hover:shadow-raised`}>
      <h2 className="min-w-0 max-w-full break-words">
        <span className={`${badgeBase} ${badgeVariants.info} module-badge`}><Icon size={16} /></span> {t(titleKey)}
      </h2>
      <p className="min-w-0 max-w-full break-words">{t(descKey)}</p>
    </div>
  )
}

const MODULES: ModuleDef[] = [
  { titleKey: 'dashboard.members', descKey: 'dashboard.membersDesc', Icon: UsersIcon },
  { titleKey: 'dashboard.contributions', descKey: 'dashboard.contributionsDesc', Icon: BanknoteIcon },
  { titleKey: 'dashboard.churches', descKey: 'dashboard.churchesDesc', Icon: ChurchIcon },
  { titleKey: 'dashboard.projects', descKey: 'dashboard.projectsDesc', Icon: ClipboardIcon },
]

function ModuleGrid() {
  return (
    <>
      {MODULES.map((module) => (
        <ModuleCard key={module.titleKey} {...module} />
      ))}
    </>
  )
}

// Error panel. Shows fallback copy plus retry. Logs scope to telemetry.
function ErrorPanel({ onRetry }: { onRetry: () => void }) {
  const { t } = useTranslation()
  return (
    <div className="col-span-full! p-6!">
      <DashboardFallback diagnostics={{ scope: 'dashboard-counters' }} />
      <button type="button" onClick={onRetry}>{t('search.retry')}</button>
    </div>
  )
}

export default function Dashboard() {
  const { t } = useTranslation()
  const { user } = useAuth()
  const { data: counters, isLoading, isError, refetch } = useDashboardCounters()
  return (
    <div className="min-w-0 max-w-full space-y-6 overflow-x-clip">
      <VerseBanner message={counters?.dailyMessage} />
      <h1 className="page-title min-w-0 max-w-full break-words text-2xl font-semibold tracking-tight text-ink">{t('dashboard.welcome', { username: user?.username })}</h1>
      <p className="mt-1 min-w-0 max-w-full break-words text-sm text-ink-secondary page-subtitle">{t('dashboard.description')}</p>
      <div className="stats-row grid min-w-0 max-w-full gap-4 sm:grid-cols-2 xl:grid-cols-5">
        {isLoading ? (
          <>
            <Skeleton.Card rows={2} />
            <Skeleton.Card rows={2} />
            <Skeleton.Card rows={2} />
            <Skeleton.Card rows={2} />
            <Skeleton.Card rows={2} />
          </>
        ) : isError ? (
          <ErrorPanel onRetry={() => refetch()} />
        ) : (
          <KpiGrid items={kpiItems(counters, t)} />
        )}
      </div>
      {isLoading ? (
        <Skeleton.Table rows={4} cols={4} />
      ) : (
        <div className="grid min-w-0 max-w-full gap-4 sm:grid-cols-2 xl:grid-cols-4">
          <ModuleGrid />
        </div>
      )}
    </div>
  )
}
