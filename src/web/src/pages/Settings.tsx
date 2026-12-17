import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { useAuth } from '../context/AuthContext'
import { AuditLogPanel } from '../features/audit'
import { DocumentIcon, SettingsIconVariant, ShieldIcon, UsersIcon } from '../components/icons'
import RolesPanel from './settings/RolesPanel'
import UsersPanel from './settings/UsersPanel'
import ConfigPanel from './settings/ConfigPanel'

export default function Settings() {
  const { t } = useTranslation()
  const { hasPermission } = useAuth()
  const [activeTab, setActiveTab] = useState<'roles' | 'users' | 'config' | 'audit'>('roles')

  const canManageUsers = hasPermission(['USERS:READ']) || hasPermission(['USERS:UPDATE']) || hasPermission(['ROLES:READ']) || hasPermission(['ROLES:UPDATE']) || hasPermission(['SETTINGS:UPDATE'])
  const canManageConfig = hasPermission(['SETTINGS:READ']) || hasPermission(['SETTINGS:UPDATE']) || hasPermission(['CONFIG:READ']) || hasPermission(['CONFIG:UPDATE'])
  const canViewAudit = hasPermission(['AUDIT:READ']) || hasPermission(['SETTINGS:READ']) || hasPermission(['ROLES:READ']) || hasPermission(['USERS:READ'])
  const tabClass = (key: typeof activeTab) => key === activeTab
    ? 'settings-tab is-active inline-flex items-center gap-2 rounded-md bg-accent/10 px-3 py-2 text-sm font-medium text-accent-strong focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-accent focus-visible:ring-offset-2'
    : 'settings-tab inline-flex items-center gap-2 rounded-md px-3 py-2 text-sm font-medium text-ink-secondary transition-colors hover:bg-surface-muted focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-accent focus-visible:ring-offset-2'

  return (
    <div className="page min-w-0 max-w-full space-y-6 overflow-x-clip">
      <div className="page-header flex flex-wrap items-start justify-between gap-4">
        <div>
          <h1 className="page-title text-2xl font-semibold tracking-tight text-ink">{t('settings.title')}</h1>
          <p className="mt-1 text-sm text-ink-secondary page-subtitle">{t('settings.description')}</p>
        </div>
      </div>

      <div className="flex min-w-0 max-w-full flex-wrap gap-1 border-b border-line pb-2 settings-tabs">
        <button type="button" className={tabClass('roles')} aria-current={activeTab === 'roles' ? true : undefined} onClick={() => setActiveTab('roles')}>
          <ShieldIcon size={16} />
          {t('settings.roles')}
        </button>
        {canManageUsers && (
          <button type="button" className={tabClass('users')} aria-current={activeTab === 'users' ? true : undefined} onClick={() => setActiveTab('users')}>
            <UsersIcon size={16} />
            {t('settings.manageUsers')}
          </button>
        )}
        {canManageConfig && (
          <button type="button" className={tabClass('config')} aria-current={activeTab === 'config' ? true : undefined} onClick={() => setActiveTab('config')}>
            <SettingsIconVariant size={16} />
            {t('settings.systemConfig')}
          </button>
        )}

        {canViewAudit && (
          <button type="button" className={tabClass('audit')} aria-current={activeTab === 'audit' ? true : undefined} onClick={() => setActiveTab('audit')}>
            <DocumentIcon size={16} />
            Audit Logs
          </button>
        )}
      </div>

      <div className="pt-4">
        {activeTab === 'roles' && <RolesPanel />}
        {activeTab === 'users' && canManageUsers && <UsersPanel />}
        {activeTab === 'config' && canManageConfig && <ConfigPanel />}
        {activeTab === 'audit' && canViewAudit && <AuditLogPanel />}
      </div>
    </div>
  )
}
