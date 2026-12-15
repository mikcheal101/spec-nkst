import { useEffect, useState } from 'react'
import CredentialRevealPanel from './CredentialRevealPanel'
import { handleCopyPassword } from './credentialClipboard'

export interface CredentialRevealProps {
  open: boolean
  username: string
  temporaryPassword: string
  expiresAt: string | Date
  onDismiss: () => void
}

/**
 * One-time credential panel. The plaintext is received as a prop for the single render that
 * needs it and is never written to storage, logs, or a URL. Copy uses the clipboard only.
 * When the clipboard is missing, the panel shows a manual-copy instruction.
 * Copy and close never touch the creator session.
 */
export default function CredentialReveal({
  open,
  username,
  temporaryPassword,
  expiresAt,
  onDismiss,
}: CredentialRevealProps) {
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

  return (
    <div className="fixed inset-0 z-50 flex items-center justify-center bg-ink/50 p-4">
      <CredentialRevealPanel
        username={username}
        temporaryPassword={temporaryPassword}
        expiresAt={expiresAt}
        copied={copied}
        copyFailed={copyFailed}
        onCopy={() => void handleCopyPassword(temporaryPassword, { setCopied, setCopyFailed })}
        onDismiss={() => { setDismissed(true); onDismiss() }}
      />
    </div>
  )
}
