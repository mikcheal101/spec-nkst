export type ClassValue =
  | string
  | number
  | false
  | null
  | undefined
  | ClassValue[]
  | Record<string, boolean | null | undefined>

/**
 * Tiny class-name composer. Truthy strings and numbers are kept, arrays are
 * flattened, object keys are kept when their value is truthy, and falsy values
 * are ignored. It deliberately has no merge semantics: conflicting utilities
 * are resolved by using one variant per element (see `primitives.ts`).
 */
export function cx(...values: ClassValue[]): string {
  const out: string[] = []

  for (const value of values) {
    if (!value) continue
    if (typeof value === 'string' || typeof value === 'number') {
      out.push(String(value))
      continue
    }
    if (Array.isArray(value)) {
      const nested = cx(...value)
      if (nested) out.push(nested)
      continue
    }
    for (const [key, enabled] of Object.entries(value)) {
      if (enabled) out.push(key)
    }
  }

  return out.join(' ')
}
