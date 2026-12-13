import { showErrorToast } from '../shared/utils/swal'
import { clearTokens } from '../context/AuthContextSession'
import { classifyRotationError } from './FirstLoginViolations'

export interface RotationContext {
  username: string
  target: string
  rotate: (data: { currentPassword: string; newPassword: string; confirmPassword: string }) => Promise<unknown>
  relogin: (username: string, password: string, options: { reload: boolean }) => Promise<string | null>
  navigate: (to: string, options: { replace: boolean }) => void
  /** Drop the dead temporary session before showing the sign-in-again state. */
  clearSession?: () => void
  t: (key: string) => string
}

export interface RotationOutcome {
  error: string
  violations: string[]
  expired: boolean
  refreshFailed: boolean
}

/** Run rotation then refresh; navigates on a full win, else reports UI state. */
export async function submitRotationForm(
  currentPassword: string,
  newPassword: string,
  confirmPassword: string,
  ctx: RotationContext,
): Promise<RotationOutcome> {
  const empty = { error: '', violations: [], expired: false, refreshFailed: false }
  if (!currentPassword || !newPassword || !confirmPassword) {
    return { ...empty, error: ctx.t('firstLogin.requiredFields') }
  }
  if (newPassword !== confirmPassword) {
    return { ...empty, violations: [ctx.t('firstLogin.violations.MISMATCH')] }
  }
  try {
    await ctx.rotate({ currentPassword, newPassword, confirmPassword })
    const loginError = await ctx.relogin(ctx.username, newPassword, { reload: false })
    if (loginError) {
      // Clear stored tokens at once so no stale session persists, but keep the
      // in-memory user: FirstLoginRoute needs it to render the sign-in-again banner.
      clearTokens()
      showErrorToast(loginError)
      return { ...empty, refreshFailed: true, error: ctx.t('firstLogin.signInAgain') }
    }
  } catch (err) {
    const outcome = classifyRotationError(err, ctx.t)
    if (outcome.kind === 'expired') return { ...empty, expired: true, error: ctx.t('firstLogin.expired') }
    if (outcome.kind === 'ineligible') return { ...empty, error: ctx.t('firstLogin.notEligible') }
    if (outcome.kind === 'violations') return { ...empty, violations: outcome.messages }
    return { ...empty, error: outcome.text }
  }
  ctx.navigate(ctx.target, { replace: true })
  return empty
}
