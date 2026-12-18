import { cookies } from 'next/headers'
import { accessCookie, cartCookie } from './session-cookies'
export { accessCookie, cartCookie, refreshCookie, secureCookie } from './session-cookies'

export async function storefrontSession() {
  const store = await cookies()
  const access = store.get(accessCookie)?.value
  const headers: HeadersInit = access ? { Authorization: `Bearer ${access}` } : {}
  const guestCart = access ? undefined : store.get(cartCookie)?.value
  return { store, access, headers, guestCart }
}
