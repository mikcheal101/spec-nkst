import { expect, type Page } from '@playwright/test'

/**
 * Credentials are supplied only by the runtime/CI environment. Getters keep
 * the existing `SUPER_ADMIN.username/password` call sites working while making
 * a missing environment value fail immediately with an actionable message.
 */
function requiredCredential(name: 'PROFILE_E2E_USERNAME' | 'PROFILE_E2E_PASSWORD'): string {
  const value = process.env[name]
  if (!value || !value.trim()) {
    throw new Error(
      `Missing ${name}. Run "npm run prepare:e2e" from src/web to generate credentials, or set PROFILE_E2E_USERNAME/PROFILE_E2E_PASSWORD as environment variables or CI secrets.`,
    )
  }
  return value
}

export const SUPER_ADMIN = {
  get username(): string {
    return requiredCredential('PROFILE_E2E_USERNAME')
  },
  get password(): string {
    return requiredCredential('PROFILE_E2E_PASSWORD')
  },
}

/** Sign in through the real login form and wait for the dashboard. */
export async function loginAsSuperAdmin(page: Page) {
  const username = SUPER_ADMIN.username
  await page.goto('/login')
  await page.getByLabel('Username').fill(username)
  await page.getByLabel('Password').fill(SUPER_ADMIN.password)
  await page.getByRole('button', { name: 'Sign In' }).click()
  await expect(page).toHaveURL(/\/dashboard/, { timeout: 30000 })
  await expect(page.getByRole('heading', { name: /welcome,/i })).toBeVisible()
}

/** Sign out using the sidebar action. */
export async function logout(page: Page) {
  // The footer item renders an icon alongside the label, so an exact text match
  // never resolves; target the footer control itself.
  await page.locator('.sidebar-footer .sidebar-item').filter({ hasText: /logout/i }).click()
  await expect(page).toHaveURL(/\/login/, { timeout: 15000 })
  // The auth guard may still be finishing its client-side redirect; let the
  // login document settle so a following navigation is not interrupted.
  await page.waitForLoadState('networkidle')
}

export const unique = (prefix: string) =>
  `${prefix} ${Date.now().toString(36)}${Math.floor(Math.random() * 1000)}`.toUpperCase()

export const uniqueMixed = (prefix: string) =>
  `${prefix}-${Date.now().toString(36)}${Math.floor(Math.random() * 1000)}`
