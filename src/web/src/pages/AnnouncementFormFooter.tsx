// Cancel and save actions for the announcement form.
import { useTranslation } from 'react-i18next'
import type { Announcement } from './AnnouncementsTable'

interface AnnouncementFormFooterProps {
  editing: Announcement | null
  saving: boolean
  onClose: () => void
}

export default function AnnouncementFormFooter({ editing, saving, onClose }: AnnouncementFormFooterProps) {
  const { t } = useTranslation()
  return (
    <footer className="flex justify-end gap-2 border-t border-line px-6 py-4">
      <button type="button" className="inline-flex items-center justify-center gap-1.5 rounded-md border border-transparent px-4 py-2.5 text-sm font-medium leading-tight transition-colors duration-150 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-accent focus-visible:ring-offset-2 disabled:cursor-not-allowed disabled:opacity-55 border-line-strong bg-transparent text-ink-secondary hover:border-ink-muted hover:bg-surface-muted" onClick={onClose} disabled={saving}>{t('common.cancel')}</button>
      <button type="submit" className="inline-flex items-center justify-center gap-1.5 rounded-md border border-transparent px-4 py-2.5 text-sm font-medium leading-tight transition-colors duration-150 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-accent focus-visible:ring-offset-2 disabled:cursor-not-allowed disabled:opacity-55 bg-accent text-on-accent hover:bg-accent-hover active:bg-accent-strong" disabled={saving}>
        {saving && <span className="inline-block h-4 w-4 animate-spin rounded-full border-2 border-current border-t-transparent mf-spinner mr-1.5!"  />}
        {saving ? t('common.loading') : (editing ? 'Save Changes' : t('common.save'))}
      </button>
    </footer>
  )
}
