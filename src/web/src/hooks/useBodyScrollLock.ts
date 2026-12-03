import { useEffect } from 'react'

/**
 * Locks page scrolling while a modal surface is open and restores the exact
 * inline `overflow` value that was present before the lock. The cleanup runs
 * on unlock and on unmount, so a closed or torn-down dialog never leaves the
 * document body permanently locked.
 */
export function useBodyScrollLock(locked: boolean) {
  useEffect(() => {
    if (!locked) return
    const body = document.body
    const previousOverflow = body.style.overflow
    body.style.overflow = 'hidden'
    return () => {
      body.style.overflow = previousOverflow
    }
  }, [locked])
}
