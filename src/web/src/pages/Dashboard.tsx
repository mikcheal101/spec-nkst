import { useTranslation } from 'react-i18next'
import type { ReactNode } from 'react'
import { useAuth } from '../context/AuthContext'
import { useDashboardCounters } from '../hooks/useDashboard'
import Skeleton from '../shared/components/Skeleton'
import {
  UsersIcon,
  BanknoteIcon,
  ChurchIcon,
  ClipboardIcon,
} from '../components/icons'

function formatNaira(amount: number): string {
  return '₦' + amount.toLocaleString(undefined, { maximumFractionDigits: 2 })
}

export default function Dashboard() {
  const { t } = useTranslation()
  const { user } = useAuth()
  const { data: counters, isLoading, isError, refetch } = useDashboardCounters()

  function unavailableValue(status = 'UNAVAILABLE', reason?: string | null) {
    const reasonLabel = reason ? t(`dashboard.unavailableReasons.${reason}`) : ''
    return (
      <span className="text-sm font-medium text-warning stat-card-unavailable" data-status={status}>
        {t('dashboard.unavailable')}{reasonLabel ? `: ${reasonLabel}` : ''}
      </span>
    )
  }

  function counterValue(
    name: 'members' | 'contributions' | 'churches' | 'projects' | 'announcements',
    legacy: number | undefined,
    formatter?: (value: number) => string,
  ) {
    const availability = counters?.availability?.[name]
    if (!availability || availability.status !== 'AVAILABLE') {
      return unavailableValue(availability?.status, availability?.reason)
    }
    if (legacy === undefined) {
      return unavailableValue()
    }
    return formatter ? formatter(legacy) : legacy.toLocaleString()
  }

  const kpis: Array<{
    key: 'members' | 'contributions' | 'churches' | 'projects' | 'announcements'
    label: string
    value: ReactNode
  }> = [
    {
      key: 'members',
      label: t('dashboard.members'),
      value: counterValue('members', counters?.members),
    },
    {
      key: 'contributions',
      label: t('dashboard.contributions'),
      value: counterValue('contributions', counters?.contributions, formatNaira),
    },
    {
      key: 'churches',
      label: t('dashboard.churches'),
      value: counterValue('churches', counters?.churches),
    },
    {
      key: 'projects',
      label: t('dashboard.projects'),
      value: counterValue('projects', counters?.projects),
    },
    {
      key: 'announcements',
      label: t('dashboard.announcements'),
      value: counterValue('announcements', counters?.announcements),
    },
  ]

  return (
    <div className="min-w-0 max-w-full space-y-6 overflow-x-clip">
      <div className="rounded-card border border-accent/20 bg-accent/5 p-5 text-center">
        <div className="text-base italic text-ink-secondary">&ldquo;{counters?.dailyMessage ?? t('verses.' + (new Date().getDate() % 5) + '.text')}&rdquo;</div>
        {!counters?.dailyMessage && <div className="mt-2 text-xs font-semibold text-ink-secondary verse-ref">&mdash; {t('verses.' + (new Date().getDate() % 5) + '.ref')}</div>}
      </div>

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
          <div role="alert" className="text-sm font-medium text-warning stat-card-unavailable col-span-full! p-6!" >
            {t('dashboard.unavailable')}{' '}
            <button type="button" onClick={() => refetch()}>{t('search.retry')}</button>
          </div>
        ) : (
          <>
            {kpis.map((kpi) => (
              <div
                key={kpi.key}
                className="relative min-w-0 max-w-full rounded-card border border-line bg-surface p-5 shadow-card stat-card"
              >
                <div className="min-w-0 max-w-full break-words text-sm font-medium text-ink-secondary stat-card-label">{kpi.label}</div>
                <div className="mt-3 min-w-0 max-w-full break-words text-3xl font-bold tabular-nums text-ink stat-card-value">{kpi.value}</div>
              </div>
            ))}
          </>
        )}
      </div>

      {isLoading ? (
        <Skeleton.Table rows={4} cols={4} />
      ) : (
        <div className="grid min-w-0 max-w-full gap-4 sm:grid-cols-2 xl:grid-cols-4">
          <div className="min-w-0 max-w-full rounded-card border border-line bg-surface p-5 shadow-card">
            <h2 className="min-w-0 max-w-full break-words"><UsersIcon size={16} /> {t('dashboard.members')}</h2>
            <p className="min-w-0 max-w-full break-words">{t('dashboard.membersDesc')}</p>
          </div>
          <div className="min-w-0 max-w-full rounded-card border border-line bg-surface p-5 shadow-card">
            <h2 className="min-w-0 max-w-full break-words"><BanknoteIcon size={16} /> {t('dashboard.contributions')}</h2>
            <p className="min-w-0 max-w-full break-words">{t('dashboard.contributionsDesc')}</p>
          </div>
          <div className="min-w-0 max-w-full rounded-card border border-line bg-surface p-5 shadow-card">
            <h2 className="min-w-0 max-w-full break-words"><ChurchIcon size={16} /> {t('dashboard.churches')}</h2>
            <p className="min-w-0 max-w-full break-words">{t('dashboard.churchesDesc')}</p>
          </div>
          <div className="min-w-0 max-w-full rounded-card border border-line bg-surface p-5 shadow-card">
            <h2 className="min-w-0 max-w-full break-words"><ClipboardIcon size={16} /> {t('dashboard.projects')}</h2>
            <p className="min-w-0 max-w-full break-words">{t('dashboard.projectsDesc')}</p>
          </div>
        </div>
      )}

    </div>
  )
}