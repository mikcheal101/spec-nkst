import { useState } from 'react'

interface StepUpModalProps {
  open: boolean
  loading: boolean
  onClose: () => void
  onConfirm: (password: string) => Promise<void>
}

export default function StepUpModal({ open, loading, onClose, onConfirm }: StepUpModalProps) {
  const [password, setPassword] = useState('')
  if (!open) return null
  return (
    <div className="fixed inset-0 z-50 flex items-center justify-center bg-ink/50 p-4 dialog-overlay" onClick={onClose}>
      <div className="w-full max-w-lg rounded-card border border-line bg-surface p-6 shadow-overlay" role="dialog" aria-modal="true" aria-label="Step-up Confirmation" onClick={(e) => e.stopPropagation()}>
        <h3>Step-up Confirmation</h3>
        <p className="text-sm text-ink-muted mb-4">Confirm your password to continue.</p>
        <form onSubmit={async (e) => { e.preventDefault(); await onConfirm(password); setPassword('') }} className="space-y-4 dialog-form">
          <div className="flex flex-col gap-1.5"><label htmlFor="settings-step-up-password">Password</label><input id="settings-step-up-password" type="password" value={password} onChange={(e)=>setPassword(e.target.value)} required /></div>
          <div className="mt-6 flex min-w-0 max-w-full flex-wrap justify-end gap-2">
            <button type="button" className="inline-flex items-center justify-center gap-1.5 rounded-md border border-transparent px-4 py-2.5 text-sm font-medium leading-tight transition-colors duration-150 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-accent focus-visible:ring-offset-2 disabled:cursor-not-allowed disabled:opacity-55 border-line-strong bg-transparent text-ink-secondary hover:border-ink-muted hover:bg-surface-muted" onClick={onClose} disabled={loading}>Cancel</button>
            <button type="submit" className="inline-flex items-center justify-center gap-1.5 rounded-md border border-transparent px-4 py-2.5 text-sm font-medium leading-tight transition-colors duration-150 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-accent focus-visible:ring-offset-2 disabled:cursor-not-allowed disabled:opacity-55 bg-accent text-on-accent hover:bg-accent-hover active:bg-accent-strong" disabled={loading || !password}>{loading ? 'Confirming…' : 'Confirm'}</button>
          </div>
        </form>
      </div>
    </div>
  )
}
