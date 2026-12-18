import type { performAdminAction as mutate } from './admin-mutation'

export const performAdminAction: typeof mutate = async (action, path, form, requestId) => {
  form.set('__operation', JSON.stringify({ action, path, requestId }))
  try {
    const response = await fetch('/api/update', { method: 'POST', body: form })
    return response.ok ? await response.json() : { ok: false, status: response.status }
  } catch { return { ok: false, status: 503 } }
}
