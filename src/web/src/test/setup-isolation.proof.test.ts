import { describe, expect, it } from 'vitest'

/**
 * Proof that the shared in-memory `localStorage` stub (see
 * `src/test/setup.ts`) is isolated between tests via a `beforeEach(clear)`.
 *
 * - Test A writes a key and reads it back (stub works).
 * - Test B runs after A and must see an empty store (no leak).
 * - `clear()` itself is asserted to empty the store.
 *
 * On the old shared-Map-without-clear behavior, test B fails because the key
 * written by test A is still present.
 */
describe('localStorage test isolation proof', () => {
  it('test A writes a key and reads it back', () => {
    localStorage.setItem('__isolation_proof__', 'a')
    expect(localStorage.getItem('__isolation_proof__')).toBe('a')
  })

  it('test B starts with an empty store (no leak from test A)', () => {
    expect(localStorage.getItem('__isolation_proof__')).toBeNull()
    expect(localStorage.length).toBe(0)
  })

  it('clear() empties the store', () => {
    localStorage.setItem('__isolation_proof_clear__', 'x')
    expect(localStorage.getItem('__isolation_proof_clear__')).toBe('x')
    localStorage.clear()
    expect(localStorage.getItem('__isolation_proof_clear__')).toBeNull()
    expect(localStorage.length).toBe(0)
  })
})
