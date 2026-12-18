import { cookies } from 'next/headers'
import { z } from 'zod'
import { failed } from '@bhaddict/api-client'
import { backend } from './backend'
import { adminAccess, adminCookie, adminIdle, adminRefresh, idleSeconds } from './cookies'

function touch(store: Awaited<ReturnType<typeof cookies>>) {
  store.set(adminIdle, String(Date.now()), { ...adminCookie, maxAge: idleSeconds })
}

export async function staffLogin(input: unknown) {
  const credentials = z.object({ email: z.email().max(254), password: z.string().min(12).max(72) }).safeParse(input)
  if (!credentials.success) return failed(undefined, { status: 400 })
  try {
    const { data } = await backend.request('login', { body: credentials.data })
    const headers = { Authorization: `Bearer ${data.accessToken}` }
    const profile = await backend.request('profile', {}, { headers })
    if (profile.data.role === 'CUSTOMER') {
      await backend.request('logout', { body: { refreshToken: data.refreshToken } }, { headers })
      return failed(undefined, { status: 403 })
    }
    const store = await cookies()
    store.set(adminAccess, data.accessToken, { ...adminCookie, maxAge: data.expiresIn })
    store.set(adminRefresh, data.refreshToken, { ...adminCookie, maxAge: 60 * 60 * 24 * 30 })
    touch(store)
    return { ok: true as const }
  } catch (error) { return failed(error) }
}

