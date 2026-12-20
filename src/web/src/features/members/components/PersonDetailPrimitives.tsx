export function Card({ icon, title, children }: { icon: React.ReactNode; title: string; children: React.ReactNode }) {
  return (
    <div className="bg-surface border border-line rounded-control overflow-hidden">
      <div className="flex items-center gap-2 px-4 py-3 border-b border-line bg-page">
        <span className="text-accent-strong flex shrink-0">{icon}</span>
        <span className="text-label font-semibold uppercase tracking-overline text-ink-secondary">
          {title}
        </span>
      </div>
      <div className="px-4 py-3">
        {children}
      </div>
    </div>
  )
}

export function Field({ label, value }: { label: string; value: React.ReactNode }) {
  return (
    <div className="px-0 py-1.5">
      <div className="text-label font-medium text-ink-muted uppercase tracking-section mb-0.5">
        {label}
      </div>
      <div className="text-sm text-ink font-medium">
        {value}
      </div>
    </div>
  )
}

export function Divider() {
  return <div className="h-px bg-line my-1 mx-0"/>
}

export function Muted({ text }: { text: string }) {
  return <span className="text-ink-muted italic font-normal">{text}</span>
}

export function StatusBadge({ active, label }: { active: boolean; label: string }) {
  return (
    <span className="inline-flex items-center gap-1.5 rounded-full px-2 py-0.5 text-xs font-semibold" style={{
      background: active ? 'color-mix(in srgb, var(--color-success) 12%, transparent)' : 'color-mix(in srgb, var(--color-ink-muted) 10%, transparent)',
      color: active ? 'var(--color-success)' : 'var(--color-ink-muted)',
      border: `1px solid ${active ? 'color-mix(in srgb, var(--color-success) 20%, transparent)' : 'color-mix(in srgb, var(--color-ink-muted) 15%, transparent)'}`,
    }}>
      <span className="inline-block h-1.25 w-1.25 rounded-full" style={{
        background: active ? 'var(--color-success)' : 'var(--color-ink-muted)',
      }} />
      {label}
    </span>
  )
}
