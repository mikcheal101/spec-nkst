import { useTranslation } from 'react-i18next'
import { useNotificationTemplates } from '../hooks/useNotifications'
import LoadingScreen from '../shared/components/LoadingScreen'

interface NotificationItem {
  id: string
  title: string
  message: string
  read: boolean
  type: string
  createdAt: string
}

export default function Notifications() {
  const { t } = useTranslation()
  const { data: templatesData, isLoading } = useNotificationTemplates()
  const notifications: NotificationItem[] = Array.isArray(templatesData) ? templatesData as NotificationItem[] : []

  function markAllRead() {
    // optimistic local only
  }

  if (isLoading) return <LoadingScreen message={t('common.loading')} />

  return (
    <div className="page space-y-6">
      <div className="page-header flex flex-wrap items-start justify-between gap-4">
        <div>
          <h2 className="page-title text-2xl font-semibold tracking-tight text-ink">{t('notifications.title')}</h2>
          <p className="mt-1 text-sm text-ink-secondary page-subtitle">{t('notifications.description')}</p>
        </div>
        {notifications.some((n) => !n.read) && (
          <button className="inline-flex items-center justify-center gap-1.5 rounded-md border border-transparent px-4 py-2.5 text-sm font-medium leading-tight transition-colors duration-150 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-accent focus-visible:ring-offset-2 disabled:cursor-not-allowed disabled:opacity-55 border-line-strong bg-transparent text-ink-secondary hover:border-ink-muted hover:bg-surface-muted" onClick={markAllRead}>{t('notifications.markAllRead')}</button>
        )}
      </div>

      {notifications.length === 0 ? (
        <div className="rounded-card border border-dashed border-line bg-surface p-10 text-center text-sm text-ink-muted">{t('notifications.noNotifications')}</div>
      ) : (
        <div className="space-y-2">
          {notifications.map((n) => (
            <div key={n.id} className={`flex items-start justify-between gap-4 rounded-card border border-line bg-surface p-4 shadow-card notification-item ${n.read ? '' : ' unread'}`}>
              <div className="min-w-0 space-y-1">
                <div className="text-sm font-semibold text-ink">{n.title}</div>
                <div className="text-sm text-ink-secondary">{n.message}</div>
                <div className="text-xs text-ink-muted">{new Date(n.createdAt).toLocaleString()}</div>
              </div>
              {!n.read && <span className="mt-1.5 h-2.5 w-2.5 shrink-0 rounded-full bg-accent notification-dot" />}
            </div>
          ))}
        </div>
      )}
    </div>
  )
}
