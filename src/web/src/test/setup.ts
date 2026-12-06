import '@testing-library/jest-dom/vitest'
import { beforeEach } from 'vitest'

// Node >= 22.4 defines a native global `localStorage` accessor that returns
// `undefined` (emitting `ExperimentalWarning: localStorage is not available
// because --localstorage-file was not provided`) unless Node is started with
// `--localstorage-file`. The accessor is configurable, but its presence stops
// the jsdom test environment from installing its own working
// `window.localStorage`, so bare `localStorage.clear()/getItem()/setItem()`
// throws `TypeError: Cannot read properties of undefined`. jsdom's
// `sessionStorage` is unaffected (Node provides no such global).
// Replace the broken accessor with an in-memory Web Storage stub, sharing one
// instance between `globalThis` and `window`. Only applied when the existing
// global is missing or non-functional, so Node versions with a working
// jsdom `localStorage` (e.g. Node 20) keep their original implementation.
const existing = (() => {
  try {
    return (globalThis as any).localStorage
  } catch {
    return undefined
  }
})()
if (!existing || typeof existing.getItem !== 'function') {
  const data = new Map<string, string>()
  const stub = {
    get length() {
      return data.size
    },
    key(index: number) {
      return [...data.keys()][index] ?? null
    },
    getItem(key: string) {
      const k = String(key)
      return data.has(k) ? (data.get(k) as string) : null
    },
    setItem(key: string, value: string) {
      data.set(String(key), String(value))
    },
    removeItem(key: string) {
      data.delete(String(key))
    },
    clear() {
      data.clear()
    },
  }
  try {
    Object.defineProperty(globalThis, 'localStorage', {
      configurable: true,
      enumerable: true,
      writable: true,
      value: stub,
    })
  } catch {
    ;(globalThis as any).localStorage = stub
  }
  try {
    if (typeof window !== 'undefined') {
      Object.defineProperty(window, 'localStorage', {
        configurable: true,
        enumerable: true,
        writable: true,
        value: (globalThis as any).localStorage,
      })
    }
  } catch {
    ;(window as any).localStorage = (globalThis as any).localStorage
  }
}

// The stub above shares a single in-memory Map across all tests in the file
// (and jsdom's own storage behaves the same way). Clear it before each test
// so no test can observe keys written by an earlier test.
beforeEach(() => {
  try {
    localStorage.clear()
  } catch {
    // Ignore: jsdom/Node variants where storage is momentarily unavailable.
  }
})
