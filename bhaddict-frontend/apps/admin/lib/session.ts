import { cache } from 'react'
import { cookies } from 'next/headers'
import { redirect } from 'next/navigation'
import { adminAccess, adminIdle, idleSeconds } from './cookies'
import { backend } from './backend'

export const adminSession = cache(async () => {
  const cookie = await cookies()
  const access = cookie.get(adminAccess)?.value
  const idle = Number(cookie.get(adminIdle)?.value ?? 0)
  if (!access || Date.now() - idle >= idleSeconds * 1000) return null
  const headers = { Authorization: `Bearer ${access}` }
  const profile = await backend.request('profile', {}, { headers }).catch(() => null)
  if (!profile || profile.data.role === 'CUSTOMER') return null
  return { headers, role: profile.data.role, profile: profile.data }
})

export async function requireAdminSession(locale: string) {
  const session = await adminSession()
  if (!session) redirect(`/${locale}/sign-in`)
  return session
}
