import { useTranslation } from 'react-i18next'
import { useAuth } from '../context/AuthContext'
import { useDashboardCounters } from '../hooks/useDashboard'
import Skeleton from '../shared/components/Skeleton'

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
      <span className="stat-card-unavailable" data-status={status}>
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

  return (
    <div className="dashboard">
      <div className="verse-card">
        <div className="verse-text">&ldquo;{counters?.dailyMessage ?? t('verses.' + (new Date().getDate() % 5) + '.text')}&rdquo;</div>
        {!counters?.dailyMessage && <div className="verse-ref">&mdash; {t('verses.' + (new Date().getDate() % 5) + '.ref')}</div>}
      </div>

      <h2 className="page-title">{t('dashboard.welcome', { username: user?.username })}</h2>
      <p className="page-subtitle">{t('dashboard.description')}</p>

      <div className="stats-row">
        {isLoading ? (
          <>
            <Skeleton.Card rows={2} />
            <Skeleton.Card rows={2} />
            <Skeleton.Card rows={2} />
            <Skeleton.Card rows={2} />
            <Skeleton.Card rows={2} />
          </>
        ) : isError ? (
          <div role="alert" className="stat-card-unavailable" style={{ gridColumn: '1 / -1', padding: '1.5rem' }}>
            {t('dashboard.unavailable')}{' '}
            <button type="button" onClick={() => refetch()}>{t('search.retry')}</button>
          </div>
        ) : (
          <>
            <div className="stat-card">
              <div className="stat-card-header">
                <div className="stat-card-icon green">👥</div>
              </div>
              <div className="stat-card-value">{counterValue('members', counters?.members)}</div>
              <div className="stat-card-label">{t('dashboard.members')}</div>
            </div>
            <div className="stat-card">
              <div className="stat-card-header">
                <div className="stat-card-icon blue">💰</div>
              </div>
              <div className="stat-card-value">{counterValue('contributions', counters?.contributions, formatNaira)}</div>
              <div className="stat-card-label">{t('dashboard.contributions')}</div>
            </div>
            <div className="stat-card">
              <div className="stat-card-header">
                <div className="stat-card-icon amber">⛪</div>
              </div>
              <div className="stat-card-value">{counterValue('churches', counters?.churches)}</div>
              <div className="stat-card-label">{t('dashboard.churches')}</div>
            </div>
            <div className="stat-card">
              <div className="stat-card-header">
                <div className="stat-card-icon purple">📋</div>
              </div>
              <div className="stat-card-value">{counterValue('projects', counters?.projects)}</div>
              <div className="stat-card-label">{t('dashboard.projects')}</div>
            </div>
            <div className="stat-card">
              <div className="stat-card-header">
                <div className="stat-card-icon teal">📢</div>
              </div>
              <div className="stat-card-value">{counterValue('announcements', counters?.announcements)}</div>
              <div className="stat-card-label">{t('dashboard.announcements')}</div>
            </div>
          </>
        )}
      </div>

      {isLoading ? (
        <Skeleton.Table rows={4} cols={4} />
      ) : (
        <div className="dashboard-cards">
          <div className="card">
            <h3>👥 {t('dashboard.members')}</h3>
            <p>{t('dashboard.membersDesc')}</p>
          </div>
          <div className="card">
            <h3>💰 {t('dashboard.contributions')}</h3>
            <p>{t('dashboard.contributionsDesc')}</p>
          </div>
          <div className="card">
            <h3>⛪ {t('dashboard.churches')}</h3>
            <p>{t('dashboard.churchesDesc')}</p>
          </div>
          <div className="card">
            <h3>📋 {t('dashboard.projects')}</h3>
            <p>{t('dashboard.projectsDesc')}</p>
          </div>
        </div>
      )}

    </div>
  )
}