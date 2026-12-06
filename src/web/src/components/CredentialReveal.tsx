import { useEffect, useState } from 'react'
import { useTranslation } from 'react-i18next'

export interface CredentialRevealProps {
  open: boolean
  username: string
  temporaryPassword: string
  expiresAt: string | Date
  onDismiss: () => void
}

function formatExpiry(value: string | Date): string {
  if (value instanceof Date) return value.toLocaleString()
  return value
}

/**
 * One-time credential panel. The plaintext is received as a prop for the single render that
 * needs it and is never written to storage, logs, or a URL.
 */
export default function CredentialReveal({
  open,
  username,
  temporaryPassword,
  expiresAt,
  onDismiss,
}: CredentialRevealProps) {
  const { t } = useTranslation()
  const [copied, setCopied] = useState(false)
  const [copyFailed, setCopyFailed] = useState(false)
  const [dismissed, setDismissed] = useState(false)

  useEffect(() => {
    if (!open) return
    setCopied(false)
    setCopyFailed(false)
    setDismissed(false)
  }, [open, temporaryPassword])

  if (!open || dismissed) return null

  async function copyPassword() {
    setCopyFailed(false)
    try {
      await navigator.clipboard.writeText(temporaryPassword)
      setCopied(true)
    } catch {
      setCopyFailed(true)
    }
  }

  function dismiss() {
    setDismissed(true)
    onDismiss()
  }

  return (
    <div className="fixed inset-0 z-50 flex items-center justify-center bg-ink/50 p-4">
      <section
        className="credential-reveal w-full max-w-lg rounded-card border border-line bg-surface p-6 shadow-overlay border-warning/30 bg-warning-surface/50 p-4"
        role="dialog"
        aria-modal="true"
        aria-labelledby="credential-reveal-title"
      >
        <h3 id="credential-reveal-title">{t('credentials.title')}</h3>
        <p>{t('credentials.description')}</p>

        <dl className="mt-3 space-y-2">
          <dt>{t('credentials.username')}</dt>
          <dd>{username}</dd>
          <dt>{t('credentials.temporaryPassword')}</dt>
          <dd>
            <code className="font-mono text-sm text-ink">{temporaryPassword}</code>
            <button type="button" className="inline-flex items-center justify-center gap-1.5 rounded-md border border-transparent px-4 py-2.5 text-sm font-medium leading-tight transition-colors duration-150 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-accent focus-visible:ring-offset-2 disabled:cursor-not-allowed disabled:opacity-55 border-line-strong bg-surface text-ink-secondary hover:bg-surface-muted px-3 py-1.5 text-xs" onClick={copyPassword}>
              {copied ? t('credentials.copied') : t('credentials.copy')}
            </button>
          </dd>
          <dt>{t('credentials.expiresAt', { date: formatExpiry(expiresAt) })}</dt>
        </dl>

        <p className="text-xs font-medium text-warning" role="alert">
          {t('credentials.shownOnce')}
        </p>
        {copyFailed && <p className="text-xs font-medium text-danger">{t('credentials.copyFailed')}</p>}

        <div className="mt-6 flex justify-end gap-2">
          <button type="button" className="inline-flex items-center justify-center gap-1.5 rounded-md border border-transparent px-4 py-2.5 text-sm font-medium leading-tight transition-colors duration-150 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-accent focus-visible:ring-offset-2 disabled:cursor-not-allowed disabled:opacity-55 bg-accent text-on-accent hover:bg-accent-hover active:bg-accent-strong" onClick={dismiss}>
            {t('credentials.dismiss')}
          </button>
        </div>
      </section>
    </div>
  )
}
