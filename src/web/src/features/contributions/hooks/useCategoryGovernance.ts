import { useCallback, useEffect, useState, type FormEvent } from 'react'
import { useTranslation } from 'react-i18next'
import { showErrorToast, showSuccessToast } from '../../../shared/utils/swal'
import { adminFetch } from '../api/contributionsAdminApi'
import type { AdminCategory } from '../logic/contributionsAdmin'

function useCategoryList() {
  const { t } = useTranslation()
  const [items, setItems] = useState<AdminCategory[]>([])
  const [loading, setLoading] = useState(true)
  const [error, setError] = useState<string | null>(null)
  const [denied, setDenied] = useState(false)

  const load = useCallback(async () => {
    setLoading(true); setError(null); setDenied(false)
    try {
      const res = await adminFetch('/admin/categories')
      if (res.error) { if (res.status === 403) setDenied(true); else setError(res.error); return }
      setItems(Array.isArray(res.data) ? (res.data as AdminCategory[]) : [])
    } catch { setError(t('common.error')) } finally { setLoading(false) }
  }, [t])

  useEffect(() => { void load() }, [load])
  return { items, loading, error, denied, setDenied, load }
}

type CategoryForm = { name: string; type: AdminCategory['type']; currency: AdminCategory['currency'] }

/** Run a category mutation: denial, error toast, or success toast + reload. */
async function runCategoryMutation(
  successMessage: string,
  list: { load: () => void; setDenied: (v: boolean) => void },
  request: () => Promise<{ data: unknown; error: string | null; status: number }>,
): Promise<boolean> {
  const res = await request()
  if (res.error) {
    if (res.status === 403) list.setDenied(true)
    else showErrorToast(res.error)
    return false
  }
  showSuccessToast(successMessage)
  void list.load()
  return true
}

function useCategoryFormState() {
  const [showForm, setShowForm] = useState(false)
  const [saving, setSaving] = useState(false)
  const [actingId, setActingId] = useState<string | null>(null)
  const [form, setForm] = useState<CategoryForm>({ name: '', type: 'tithe', currency: 'NGN' })

  useEffect(() => {
    if (!showForm) return
    document.getElementById('admin-category-name')?.focus()
    const onKey = (e: KeyboardEvent) => { if (e.key === 'Escape') setShowForm(false) }
    document.addEventListener('keydown', onKey)
    return () => document.removeEventListener('keydown', onKey)
  }, [showForm])

  function resetForm() {
    setShowForm(false)
    setForm({ name: '', type: 'tithe', currency: 'NGN' })
  }

  return { showForm, setShowForm, saving, setSaving, actingId, setActingId, form, setForm, resetForm }
}

async function createCategory(
  successMessage: string,
  list: { load: () => void; setDenied: (v: boolean) => void },
  form: CategoryForm,
  setSaving: (v: boolean) => void,
  resetForm: () => void,
): Promise<void> {
  const name = form.name.trim()
  if (name.length < 2 || name.length > 100) {
    showErrorToast('Name must be 2-100 characters')
    return
  }
  setSaving(true)
  try {
    const created = await runCategoryMutation(
      successMessage,
      list,
      () => adminFetch('/admin/categories', { method: 'POST', body: JSON.stringify({ ...form, name }) }),
    )
    if (created) resetForm()
  } finally {
    setSaving(false)
  }
}

async function toggleCategoryActive(
  successMessage: string,
  list: { load: () => void; setDenied: (v: boolean) => void },
  cat: AdminCategory,
  active: boolean,
  setActingId: (id: string | null) => void,
): Promise<void> {
  setActingId(cat.id)
  try {
    await runCategoryMutation(
      successMessage,
      list,
      () => active
        ? adminFetch(`/admin/categories/${encodeURIComponent(cat.id)}`, { method: 'PUT', body: JSON.stringify({ name: cat.name, type: cat.type, currency: cat.currency, active: true }) })
        : adminFetch(`/admin/categories/${encodeURIComponent(cat.id)}`, { method: 'DELETE' }),
    )
  } finally {
    setActingId(null)
  }
}

function useCategoryMutations(list: { load: () => void; setDenied: (v: boolean) => void }) {
  const { t } = useTranslation()
  const state = useCategoryFormState()
  const message = t('contributions.createSuccess')

  function handleCreate(e: FormEvent) {
    e.preventDefault()
    void createCategory(message, list, state.form, state.setSaving, state.resetForm)
  }

  function setActive(cat: AdminCategory, active: boolean) {
    void toggleCategoryActive(message, list, cat, active, state.setActingId)
  }

  return { ...state, handleCreate, setActive }
}

export function useCategoryGovernance() {
  const list = useCategoryList()
  const mutations = useCategoryMutations(list)
  return { ...list, ...mutations }
}
