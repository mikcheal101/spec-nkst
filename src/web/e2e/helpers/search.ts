import { expect, type Page } from '@playwright/test'

/**
 * Interactive indexing is asynchronous: the durable outbox row is committed
 * before the post-commit worker refreshes Elasticsearch. Poll the real search API
 * (bounded, well inside the user-visible 2 s window) before asserting that a
 * created record is discoverable.
 */
export async function waitForChurchInGlobalSearch(page: Page, name: string) {
  const token = await page.evaluate(() => localStorage.getItem('accessToken') || '')
  const baseURL = new URL(page.url()).origin
  await expect
    .poll(
      async () => {
        const response = await page.request.get(
          `${baseURL}/api/v1/search?q=${encodeURIComponent(name)}`,
          { headers: { Authorization: `Bearer ${token}` } },
        )
        if (!response.ok()) return false
        const body = (await response.json()) as {
          groups?: Array<{ results?: Array<{ title?: string }> }>
        }
        return (body.groups ?? []).some((group) =>
          (group.results ?? []).some((result) => result.title === name),
        )
      },
      { timeout: 5000, intervals: [100, 200, 500] },
    )
    .toBe(true)
}
