'use server'

import { cookies } from 'next/headers'
import { backend } from '../lib/backend'
import { adminAccess, adminCookie, adminIdle, adminRefresh, idleSeconds } from '../lib/cookies'
import { adminSession } from '../lib/session'

function touch(store: Awaited<ReturnType<typeof cookies>>) {
  store.set(adminIdle, String(Date.now()), { ...adminCookie, maxAge: idleSeconds })
}

export async function staffLogout() {
  const store = await cookies()
  const refreshToken = store.get(adminRefresh)?.value
  if (refreshToken) await backend.request('logout', { body: { refreshToken } }).catch(() => undefined)
  for (const cookie of [adminAccess, adminRefresh, adminIdle]) store.delete(cookie)
}

export async function extendStaffSession() {
  if (await adminSession()) touch(await cookies())
}
