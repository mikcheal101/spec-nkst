import { useState, type FormEvent } from 'react'
import { useTranslation } from 'react-i18next'
import { showErrorToast, showSuccessToast } from '../../shared/utils/swal'
import { useAuth } from '../../context/AuthContext'
import { useConfig, useSystemConfigurations, useUpdateConfig, useUpsertSystemConfiguration } from '../../hooks/useConfig'
import type { SystemConfig, SystemConfigurationEntry } from '../../services/api'
import Skeleton from '../../shared/components/Skeleton'

export default function ConfigPanel() {
  const { t } = useTranslation()
  const { hasPermission } = useAuth()
  const { data: configData, isLoading } = useConfig()
  const updateMut = useUpdateConfig()
  const { data: sysConfigs = [], isLoading: sysLoading, error: sysError } = useSystemConfigurations()
  const upsertMut = useUpsertSystemConfiguration()
  const [form, setForm] = useState<SystemConfig>({ churchName: '', churchAddress: '', defaultCurrency: 'NGN' })
  const [dirty, setDirty] = useState(false)
  const [loaded, setLoaded] = useState(false)
  const [newKey, setNewKey] = useState('')
  const [newValue, setNewValue] = useState('')
  const [newDesc, setNewDesc] = useState('')
  const canUpdate = hasPermission(['SETTINGS:UPDATE'])

  if (configData && !loaded) {
    setForm(configData)
    setLoaded(true)
  }

  function handleSubmit(e: FormEvent) {
    e.preventDefault()
    updateMut.mutate(form, {
      onSuccess: () => { showSuccessToast(t('common.success')); setDirty(false) },
      onError: (err) => showErrorToast(err instanceof Error ? err.message : 'Update failed'),
    })
  }

  async function handleUpsert(e: FormEvent) {
    e.preventDefault()
    if (!newKey.trim()) return
    try {
      await upsertMut.mutateAsync({ key: newKey.trim(), value: newValue, description: newDesc || undefined })
      showSuccessToast('Configuration saved')
      setNewKey(''); setNewValue(''); setNewDesc('')
    } catch (err) {
      showErrorToast(err instanceof Error ? err.message : 'Save failed')
    }
  }

  if (isLoading || sysLoading) return <Skeleton.Card rows={3} />

  return (
    <div className="rounded-card border border-line bg-surface shadow-card settings-panel">
      <form onSubmit={handleSubmit} className="space-y-4 settings-config-form mb-8!" >
        <h2 className="mb-3">Basic Configuration</h2>
        <div className="flex flex-col gap-1.5"><label htmlFor="settings-church-name">Church Name</label><input id="settings-church-name" value={form.churchName} onChange={(e) => { setForm({ ...form, churchName: e.target.value }); setDirty(true) }} /></div>
        <div className="flex flex-col gap-1.5"><label htmlFor="settings-church-address">Church Address</label><textarea id="settings-church-address" value={form.churchAddress} onChange={(e) => { setForm({ ...form, churchAddress: e.target.value }); setDirty(true) }} rows={3} /></div>
        <div className="flex flex-col gap-1.5"><label htmlFor="settings-default-currency">Default Currency</label>
          <select id="settings-default-currency" value={form.defaultCurrency} onChange={(e) => { setForm({ ...form, defaultCurrency: e.target.value }); setDirty(true) }}>
            <option value="NGN">NGN — Nigerian Naira</option>
            <option value="USD">USD — US Dollar</option>
          </select>
        </div>
        <div className="flex min-w-0 max-w-full flex-wrap justify-end gap-2 settings-config-bar">
          <button type="submit" className="inline-flex items-center justify-center gap-1.5 rounded-md border border-transparent px-4 py-2.5 text-sm font-medium leading-tight transition-colors duration-150 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-accent focus-visible:ring-offset-2 disabled:cursor-not-allowed disabled:opacity-55 bg-accent text-on-accent hover:bg-accent-hover active:bg-accent-strong" disabled={updateMut.isPending || !dirty || !canUpdate}>{updateMut.isPending ? 'Saving…' : 'Save Changes'}</button>
          {!dirty && <span className="text-xs text-ink-muted settings-config-hint">No changes to save</span>}
        </div>
      </form>

      <div className="space-y-4 settings-config-form">
        <h2 className="mb-3">System Configuration Entries</h2>
        {sysError && <div className="rounded-md border px-4 py-3 text-sm leading-relaxed border-danger/25 bg-danger-surface text-danger alert-error mb-4!" >{sysError instanceof Error ? sysError.message : 'Failed to load configurations'}</div>}
        <div className="min-w-0 max-w-full overflow-x-auto settings-table-wrap mb-4!" >
          <table className="w-full border-collapse text-sm settings-table">
            <thead><tr><th>Key</th><th>Value</th><th>Description</th><th>Updated</th></tr></thead>
            <tbody>
              {(sysConfigs as SystemConfigurationEntry[]).length === 0 && <tr><td colSpan={4} className="p-4 text-ink-muted">No configuration entries</td></tr>}
              {(sysConfigs as SystemConfigurationEntry[]).map((c) => (
                <tr key={c.configKey}><td><code>{c.configKey}</code></td><td className="max-w-xs overflow-hidden text-ellipsis">{c.configValue}</td><td>{c.description || '—'}</td><td>{c.updatedAt ? new Date(c.updatedAt).toLocaleString() : '—'}</td></tr>
              ))}
            </tbody>
          </table>
        </div>
        {canUpdate && (
          <form onSubmit={handleUpsert} className="space-y-4">
            <div className="grid gap-4 sm:grid-cols-2">
              <div className="flex flex-col gap-1.5"><label htmlFor="settings-config-key">Key</label><input id="settings-config-key" value={newKey} onChange={(e)=>setNewKey(e.target.value)} required /></div>
              <div className="flex flex-col gap-1.5"><label htmlFor="settings-config-value">Value</label><input id="settings-config-value" value={newValue} onChange={(e)=>setNewValue(e.target.value)} required /></div>
            </div>
            <div className="flex flex-col gap-1.5"><label htmlFor="settings-config-description">Description</label><input id="settings-config-description" value={newDesc} onChange={(e)=>setNewDesc(e.target.value)} /></div>
            <button type="submit" className="inline-flex items-center justify-center gap-1.5 rounded-md border border-transparent px-4 py-2.5 text-sm font-medium leading-tight transition-colors duration-150 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-accent focus-visible:ring-offset-2 disabled:cursor-not-allowed disabled:opacity-55 bg-accent text-on-accent hover:bg-accent-hover active:bg-accent-strong" disabled={upsertMut.isPending}>{upsertMut.isPending ? 'Saving…' : 'Save Configuration'}</button>
          </form>
        )}
      </div>
    </div>
  )
}
