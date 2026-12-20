import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { useAuth } from '../context/AuthContext'
import { AuditLogPanel } from '../features/audit'
import { DocumentIcon, SettingsIconVariant, ShieldIcon, UsersIcon } from '../components/icons'
import RolesPanel from './settings/RolesPanel'
import UsersPanel from './settings/UsersPanel'
import ConfigPanel from './settings/ConfigPanel'

type SettingsTab = 'roles' | 'users' | 'config' | 'audit'

const TAB_ACTIVE = 'settings-tab is-active inline-flex items-center gap-2 rounded-md bg-accent/10 px-3 py-2 text-sm font-medium text-accent-strong focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-accent focus-visible:ring-offset-2'
const TAB_IDLE = 'settings-tab inline-flex items-center gap-2 rounded-md px-3 py-2 text-sm font-medium text-ink-secondary transition-colors hover:bg-surface-muted focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-accent focus-visible:ring-offset-2'

function tabClass(active: SettingsTab | null, key: SettingsTab) {
  return key === active ? TAB_ACTIVE : TAB_IDLE
}

/** Tabs the principal may mount, in display order. Re-derived on every render. */
function allowedTabs(canViewRoles: boolean, canManageUsers: boolean, canManageConfig: boolean, canViewAudit: boolean): SettingsTab[] {
  const tabs: SettingsTab[] = []
  if (canViewRoles) tabs.push('roles')
  if (canManageUsers) tabs.push('users')
  if (canManageConfig) tabs.push('config')
  if (canViewAudit) tabs.push('audit')
  return tabs
}

function TabButton({ active, tab, onSelect, icon, label }: {
  active: SettingsTab | null
  tab: SettingsTab
  onSelect: (tab: SettingsTab) => void
  icon: React.ReactNode
  label: string
}) {
  return (
    <button type="button" className={tabClass(active, tab)} aria-current={active === tab ? true : undefined} onClick={() => onSelect(tab)}>
      {icon}
      {label}
    </button>
  )
}

function SettingsTabs({ active, onChange, canViewRoles, canManageUsers, canManageConfig, canViewAudit }: {
  active: SettingsTab | null
  onChange: (tab: SettingsTab) => void
  canViewRoles: boolean
  canManageUsers: boolean
  canManageConfig: boolean
  canViewAudit: boolean
}) {
  const { t } = useTranslation()
  return (
    <div className="flex min-w-0 max-w-full flex-wrap gap-1 border-b border-line pb-2 settings-tabs">
      {canViewRoles && <TabButton active={active} tab="roles" onSelect={onChange} icon={<ShieldIcon size={16} />} label={t('settings.roles')} />}
      {canManageUsers && <TabButton active={active} tab="users" onSelect={onChange} icon={<UsersIcon size={16} />} label={t('settings.manageUsers')} />}
      {canManageConfig && <TabButton active={active} tab="config" onSelect={onChange} icon={<SettingsIconVariant size={16} />} label={t('settings.systemConfig')} />}
      {canViewAudit && <TabButton active={active} tab="audit" onSelect={onChange} icon={<DocumentIcon size={16} />} label="Audit Logs" />}
    </div>
  )
}

export default function Settings() {
  const { t } = useTranslation()
  const { hasPermission } = useAuth()
  const canManageUsers = hasPermission(['USERS:READ']) || hasPermission(['USERS:UPDATE']) || hasPermission(['ROLES:READ']) || hasPermission(['ROLES:UPDATE']) || hasPermission(['SETTINGS:UPDATE'])
  const canManageConfig = hasPermission(['SETTINGS:READ']) || hasPermission(['SETTINGS:UPDATE']) || hasPermission(['CONFIG:READ']) || hasPermission(['CONFIG:UPDATE'])
  const canViewAudit = hasPermission(['AUDIT:READ'])
  const canViewRoles = hasPermission(['ROLES:VIEW']) || hasPermission(['ROLES:READ']) || hasPermission(['ROLES:UPDATE']) || hasPermission(['ROLES:DELETE'])
  // Re-derive the tab set on every render so a permission refresh can both
  // grant and revoke access. A selected tab that is no longer allowed falls
  // back to the first allowed one (audit-only principals land on audit).
  const tabs = allowedTabs(canViewRoles, canManageUsers, canManageConfig, canViewAudit)
  const [selectedTab, setSelectedTab] = useState<SettingsTab | null>(null)
  const activeTab = selectedTab !== null && tabs.includes(selectedTab) ? selectedTab : tabs[0] ?? null

  return (
    <div className="page min-w-0 max-w-full space-y-6 overflow-x-clip">
      <div className="page-header flex flex-wrap items-start justify-between gap-4">
        <div>
          <h1 className="page-title text-2xl font-semibold tracking-tight text-ink">{t('settings.title')}</h1>
          <p className="mt-1 text-sm text-ink-secondary page-subtitle">{t('settings.description')}</p>
        </div>
      </div>

      <SettingsTabs active={activeTab} onChange={setSelectedTab} canViewRoles={canViewRoles} canManageUsers={canManageUsers} canManageConfig={canManageConfig} canViewAudit={canViewAudit} />

      <div className="pt-4">
        {activeTab === 'roles' && <RolesPanel />}
        {activeTab === 'users' && <UsersPanel />}
        {activeTab === 'config' && <ConfigPanel />}
        {activeTab === 'audit' && <AuditLogPanel />}
      </div>
    </div>
  )
}
