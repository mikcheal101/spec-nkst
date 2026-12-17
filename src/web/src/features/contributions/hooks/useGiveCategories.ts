import { useCallback, useEffect, useState } from 'react'
import { fetchContributionCategories, hasContributionBase } from '../api/contributionClient'
import { codedMessage } from '../logic/contributionErrors'
import type { GiveCategory } from '../logic/contributionsAdmin'

/** Member category discovery state for the give dialog. */
export function useGiveCategories() {
  const [categories, setCategories] = useState<GiveCategory[]>([])
  const [catLoading, setCatLoading] = useState(false)
  const [catError, setCatError] = useState<string | null>(null)
  const [online, setOnline] = useState(typeof navigator === 'undefined' || navigator.onLine)
  useEffect(() => {
    const update = () => setOnline(navigator.onLine)
    window.addEventListener('online', update); window.addEventListener('offline', update)
    return () => { window.removeEventListener('online', update); window.removeEventListener('offline', update) }
  }, [])
  const loadCategories = useCallback(() => {
    if (!hasContributionBase()) return
    if (typeof navigator !== 'undefined' && !navigator.onLine) { setCatError('OFFLINE: You are offline. Reconnect and retry; no duplicate will be created.'); return }
    setCatLoading(true); setCatError(null)
    fetchContributionCategories().then((d) => setCategories(d ?? [])).catch((err) => setCatError(codedMessage(err))).finally(() => setCatLoading(false))
  }, [codedMessage])
  useEffect(() => { loadCategories() }, [loadCategories])
  return { categories, catLoading, catError, online, loadCategories }
}
