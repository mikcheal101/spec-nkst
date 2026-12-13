import type { ReactNode } from 'react'

// Shared icon input wrapper for profile forms.
export function InputWrap({ icon, children }: { icon: ReactNode; children: ReactNode }) {
  return (
    <div className="relative flex items-center">
      <span className="pointer-events-none absolute left-3 top-1/2 flex -translate-y-1/2 text-ink-muted">{icon}</span>
      {children}
    </div>
  )
}
