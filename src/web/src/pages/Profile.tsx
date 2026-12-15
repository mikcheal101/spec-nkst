import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { useAuth } from '../context/AuthContext'
import { useProfile } from '../hooks/useAuth'
import type { ProfileResponse } from '../services/api'
import LoadingSpinner from '../shared/components/LoadingSpinner'
import AccessDeniedPanel, { isAccessDeniedError } from './Profile.accessDenied'
import AccountProfileSection from './Profile.accountSection'
import PersonalForm from './Profile.personalForm'
import SecurityForm from './Profile.securityForm'

const TABS = ['personalInfo', 'security'] as const
type Tab = (typeof TABS)[number]

interface ProfileQuery {
  data: ProfileResponse | undefined
  isLoading: boolean
  isError: boolean
  error: unknown
  refetch: () => void
}

// Load-error state for network and 5xx faults. Retry stays available here.
function LoadError({ message, onRetry }: { message: string; onRetry: () => void }) {
  const { t } = useTranslation()
  return (
    <div className="rounded-md border px-4 py-3 text-sm leading-relaxed border-danger/25 bg-danger-surface text-danger alert-danger" role="alert" data-testid="profile-load-error">
      <div>{message}</div>
      <button type="button" className="inline-flex items-center justify-center gap-1.5 rounded-md border border-transparent px-4 py-2.5 text-sm font-medium leading-tight transition-colors duration-150 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-accent focus-visible:ring-offset-2 disabled:cursor-not-allowed disabled:opacity-55 border-line-strong bg-transparent text-ink-secondary hover:border-ink-muted hover:bg-surface-muted mt-3!" onClick={() => void onRetry()}>{t('common.retry') || 'Retry'}</button>
    </div>
  )
}

// Personal tab: main profile state only. Secondary section errors never reach this switch.
function PersonalTab({ query }: { query: ProfileQuery }) {
  const { t } = useTranslation()
  if (query.isLoading) {
    return (
      <div className="flex justify-center px-0 py-12" data-testid="profile-personal-loader" role="status">
        <LoadingSpinner size={36} />
      </div>
    )
  }
  if (query.isError && isAccessDeniedError(query.error)) return <AccessDeniedPanel />
  if (query.isError) {
    const message = query.error instanceof Error ? query.error.message : t('common.error')
    return <LoadError message={message} onRetry={query.refetch} />
  }
  return <PersonalForm profile={query.data} refetch={query.refetch} />
}

// Tab switcher for the profile card.
function TabBar({ tab, onTab }: { tab: Tab; onTab: (tab: Tab) => void }) {
  const { t } = useTranslation()
  return (
    <div className="flex flex-wrap gap-1 border-b border-line pb-2">
      {TABS.map((key) => (
        <button key={key} className={`inline-flex items-center rounded-md px-3 py-2 text-sm font-medium text-ink-secondary transition-colors hover:bg-surface-muted ${tab === key ? ' bg-accent text-on-accent' : ''}`} onClick={() => onTab(key)}>
          {t(`profile.tab.${key}`)}
        </button>
      ))}
    </div>
  )
}

// Identity card with avatar, name, and role line.
function IdentityCard() {
  const { t } = useTranslation()
  const { user } = useAuth()
  return (
    <div className="mb-6 flex min-w-0 flex-wrap items-center gap-6">
      <div className="w-20 h-20 rounded-full bg-accent-strong flex items-center justify-center text-hero text-white font-bold shrink-0">
        {user?.username?.charAt(0).toUpperCase() || 'U'}
      </div>
      <div className="min-w-0 flex-1">
        <h2 className="m-0 break-words text-xl">{user?.username}</h2>
        <p className="mt-1 break-words text-ink-secondary text-sm">
          {user?.roles?.join(', ') || (user?.churchId ? t('profile.churchAdmin') : t('profile.superAdmin'))}
        </p>
      </div>
    </div>
  )
}

// Account settings page shell with header, identity card, and tabs.
export default function Profile() {
  const { t } = useTranslation()
  const { user } = useAuth()
  const [tab, setTab] = useState<Tab>('personalInfo')
  const { data: profile, isLoading, isError, error, refetch } = useProfile()
  const showAccount = !!user?.securityState && !user.securityStateGated && !user.mustChangePassword
  const query: ProfileQuery = { data: profile, isLoading, isError, error, refetch: () => { void refetch() } }
  return (
    <div className="page min-w-0 max-w-full space-y-6 overflow-x-clip">
      <div className="page-header flex flex-wrap items-start justify-between gap-4">
        <div>
          <h1 className="page-title text-2xl font-semibold tracking-tight text-ink">{t('profile.title')}</h1>
          <p className="mt-1 text-sm text-ink-secondary page-subtitle">{t('profile.description')}</p>
        </div>
      </div>
      <div className="rounded-card border border-line bg-surface p-5 shadow-card">
        <IdentityCard />
        <TabBar tab={tab} onTab={setTab} />
        {tab === 'personalInfo' && (
          <>
            {showAccount && <AccountProfileSection />}
            <PersonalTab query={query} />
          </>
        )}
        {tab === 'security' && <SecurityForm />}
      </div>
    </div>
  )
}
