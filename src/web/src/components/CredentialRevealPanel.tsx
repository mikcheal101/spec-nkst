import { useTranslation } from 'react-i18next'
import { formatCredentialExpiry } from './credentialClipboard'

export interface CredentialPanelProps {
  username: string
  temporaryPassword: string
  expiresAt: string | Date
  copied: boolean
  copyFailed: boolean
  onCopy: () => void
  onDismiss: () => void
}

/**
 * Presentational body of the one-time credential dialog. Owns no state; the
 * caller supplies copy status and callbacks. Split out of `CredentialReveal`
 * so neither function exceeds the 35-line ceiling.
 */
export default function CredentialRevealPanel({
  username,
  temporaryPassword,
  expiresAt,
  copied,
  copyFailed,
  onCopy,
  onDismiss,
}: CredentialPanelProps) {
  const { t } = useTranslation()
  return (
    <section
      className="credential-reveal w-full max-w-lg rounded-card border border-line bg-surface p-6 text-ink shadow-overlay"
      role="dialog"
      aria-modal="true"
      aria-labelledby="credential-reveal-title"
    >
      <h3 id="credential-reveal-title">{t('credentials.title')}</h3>
      <p>{t('credentials.description')}</p>
      <CredentialFields
        username={username}
        temporaryPassword={temporaryPassword}
        expiresAt={expiresAt}
        copied={copied}
        onCopy={onCopy}
      />
      <p className="text-xs font-medium text-warning" role="alert">
        {t('credentials.shownOnce')}
      </p>
      {copyFailed && <p className="text-xs font-medium text-danger">{t('credentials.copyFailed')}</p>}
      <CredentialActions onDismiss={onDismiss} />
    </section>
  )
}

function CredentialActions({ onDismiss }: { onDismiss: () => void }) {
  const { t } = useTranslation()
  return (
    <div className="mt-6 flex justify-end gap-2">
      <button type="button" className="inline-flex items-center justify-center gap-1.5 rounded-md border border-transparent px-4 py-2.5 text-sm font-medium leading-tight transition-colors duration-150 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-accent focus-visible:ring-offset-2 disabled:cursor-not-allowed disabled:opacity-55 bg-accent text-on-accent hover:bg-accent-hover active:bg-accent-strong" onClick={onDismiss}>
        {t('credentials.dismiss')}
      </button>
    </div>
  )
}

function CredentialFields({ username, temporaryPassword, expiresAt, copied, onCopy }: {
  username: string
  temporaryPassword: string
  expiresAt: string | Date
  copied: boolean
  onCopy: () => void
}) {
  const { t } = useTranslation()
  return (
    <dl className="mt-3 space-y-2">
      <dt>{t('credentials.username')}</dt>
      <dd>{username}</dd>
      <dt>{t('credentials.temporaryPassword')}</dt>
      <dd data-testid="credential-password-row" className="flex flex-wrap items-center gap-4">
        <code className="min-w-0 flex-1 break-all font-mono text-sm text-ink">{temporaryPassword}</code>
        <button type="button" className="inline-flex items-center justify-center gap-1.5 rounded-md border border-transparent px-4 py-2.5 text-sm font-medium leading-tight transition-colors duration-150 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-accent focus-visible:ring-offset-2 disabled:cursor-not-allowed disabled:opacity-55 border-line-strong bg-surface text-ink-secondary hover:bg-surface-muted px-3 py-1.5 text-xs" onClick={onCopy}>
          {copied ? t('credentials.copied') : t('credentials.copy')}
        </button>
      </dd>
      <dt>{t('credentials.expiresAt', { date: formatCredentialExpiry(expiresAt) })}</dt>
    </dl>
  )
}
