/**
 * Clipboard and expiry-format helpers for the one-time credential panel.
 * Kept in a `.ts` module so `CredentialReveal.tsx` stays under the
 * Constitution XII function ceiling without changing runtime behavior.
 */

/** Format the credential expiry for display. `Date` renders in locale form. */
export function formatCredentialExpiry(value: string | Date): string {
  if (value instanceof Date) return value.toLocaleString()
  return value
}

/**
 * Write the temporary password to the clipboard.
 * Returns true on success, false when the clipboard is missing or the write
 * throws. The plaintext is never stored, logged, or placed in a URL.
 */
export async function copyTemporaryPassword(text: string): Promise<boolean> {
  try {
    const clipboard = navigator.clipboard
    if (!clipboard?.writeText) return false
    await clipboard.writeText(text)
    return true
  } catch {
    return false
  }
}

/**
 * Drive the copy-status state machine for a password copy attempt.
 * Success sets `copied`; failure raises `copyFailed`.
 */
export async function handleCopyPassword(
  text: string,
  setters: { setCopied: (v: boolean) => void; setCopyFailed: (v: boolean) => void },
): Promise<void> {
  setters.setCopyFailed(false)
  if (await copyTemporaryPassword(text)) setters.setCopied(true)
  else setters.setCopyFailed(true)
}
