/** Normalize blank email input to null. Trim surrounding whitespace. Skip format validation. */
export function normalizeEmailToNull(value: string | null | undefined): string | null {
  if (value === null || value === undefined) return null
  const trimmed = value.trim()
  if (!trimmed) return null
  return trimmed
}
