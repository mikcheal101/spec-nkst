interface LoadingScreenProps {
  message: string
}

/**
 * Shared full-surface loading state for route guards and pages that have no
 * shell yet (first-login, onboarding, notifications).
 */
export default function LoadingScreen({ message }: LoadingScreenProps) {
  return (
    <div
      role="status"
      aria-live="polite"
      className="flex min-h-screen items-center justify-center bg-page px-4 text-lg text-ink-secondary"
    >
      {message}
    </div>
  )
}
