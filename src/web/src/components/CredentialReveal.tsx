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
    <div className="dialog-overlay">
      <section
        className="dialog credential-reveal"
        role="dialog"
        aria-modal="true"
        aria-labelledby="credential-reveal-title"
      >
        <h3 id="credential-reveal-title">{t('credentials.title')}</h3>
        <p>{t('credentials.description')}</p>

        <dl className="credential-reveal-fields">
          <dt>{t('credentials.username')}</dt>
          <dd>{username}</dd>
          <dt>{t('credentials.temporaryPassword')}</dt>
          <dd>
            <code className="credential-reveal-password">{temporaryPassword}</code>
            <button type="button" className="btn btn-secondary btn-sm" onClick={copyPassword}>
              {copied ? t('credentials.copied') : t('credentials.copy')}
            </button>
          </dd>
          <dt>{t('credentials.expiresAt', { date: formatExpiry(expiresAt) })}</dt>
        </dl>

        <p className="credential-reveal-warning" role="alert">
          {t('credentials.shownOnce')}
        </p>
        {copyFailed && <p className="form-error">{t('credentials.copyFailed')}</p>}

        <div className="dialog-actions">
          <button type="button" className="btn btn-primary" onClick={dismiss}>
            {t('credentials.dismiss')}
          </button>
        </div>
      </section>
    </div>
  )
}
