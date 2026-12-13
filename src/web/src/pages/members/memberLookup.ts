import { peopleApi, type Person } from '../../services/api'
import { canonicalDigits } from './memberUtils'

/** Phone-keyed lookup used to reconcile a lost create before any retry. */
export async function findExistingMemberByPhone(tel: string): Promise<Person | null> {
  const digits = canonicalDigits(tel)
  if (!digits) return null
  try {
    const res = await peopleApi.list({ search: digits, size: 5 })
    if (res.error) return null
    return res.data?.content?.find((candidate) => canonicalDigits(candidate.tel) === digits) ?? null
  } catch {
    return null
  }
}
