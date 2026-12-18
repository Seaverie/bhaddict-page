import { z } from 'zod'
import { failed } from '@bhaddict/api-client'
import { actions, canAct, sensitive, type Action } from './access'
import { actionForm, mutationInput } from './admin-schema'
import { backend } from './backend'
import { adminSession } from './session'
import { rememberShipment } from './order-shipment'

export async function performAdminAction(action: Action, path: Record<string, string>, form: FormData, requestId: string) {
  const session = await adminSession()
  if (!session || !actions.includes(action) || !canAct(session.role, action)) return failed(undefined, { status: session ? 403 : 401 })
  try {
    const metadata = actionForm(action)
    if (metadata.confirmation && form.get('__confirm') !== 'yes') return failed(undefined, { status: 400 })
    const input = mutationInput(action, path, form, requestId)
    if (sensitive.has(action)) {
      const password = z.string().min(12).max(72).parse(form.get('__password'))
      const { data } = await backend.request('login', { body: { email: session.profile.email, password } })
      try {
        const { data: current } = await backend.request('profile', {}, { headers: { Authorization: `Bearer ${data.accessToken}` } })
        if (current.id !== session.profile.id || current.role !== session.role) return failed(undefined, { status: 403 })
      } finally {
        await backend.request('logout', { body: { refreshToken: data.refreshToken } }).catch(() => undefined)
      }
    }
    // The OpenAPI operation schema validates and converts every submitted field above.
    const result = await backend.request(action, input as never, { headers: session.headers })
    if (action === 'ship' && result.data && 'id' in result.data) {
      await rememberShipment(path.id, String(result.data.id))
    }
    return { ok: true as const }
  } catch (error) { return failed(error, { status: error instanceof z.ZodError ? 400 : 503 }) }
}
