import { expect, test, vi } from 'vitest'
import { requestPhone, verifyPhone } from '../../apps/storefront/lib/checkout-requests'
import { api } from '../../apps/storefront/lib/catalog'
import { storefrontSession } from '../../apps/storefront/lib/session'

vi.mock('../../apps/storefront/lib/catalog', () => ({ api: { request: vi.fn() } }))
vi.mock('../../apps/storefront/lib/session', () => ({
  storefrontSession: vi.fn(), cartCookie: 'cart', secureCookie: { httpOnly: true }, accessCookie: 'access',
}))
vi.mock('next/headers', () => ({ cookies: vi.fn() }))

test('guest checkout binds both phone requests to the backend cart credential', async () => {
  const challengeId = 'b0070000-0000-4000-8000-000000000001'
  const store = { get: vi.fn(), set: vi.fn(), delete: vi.fn() }
  vi.mocked(storefrontSession).mockResolvedValue({ store: store as never, access: undefined, headers: {}, guestCart: 'fixture-cart' })
  vi.mocked(api.request).mockResolvedValueOnce({ data: { challengeId }, status: 202, headers: new Headers() })
  vi.mocked(api.request).mockResolvedValueOnce({ data: { phone: '012345678', checkoutProof: 'fixture-proof' }, status: 200, headers: new Headers() })
  await requestPhone('012345678')
  await verifyPhone(challengeId, '123456')
  expect(api.request).toHaveBeenNthCalledWith(1, 'requestPhone', { body: { phone: '+85512345678', guestSession: 'fixture-cart' } }, { headers: {} })
  expect(api.request).toHaveBeenNthCalledWith(2, 'verifyPhone', { body: { challengeId, code: '123456', guestSession: 'fixture-cart' } }, { headers: {} })
  expect(store.set).toHaveBeenCalledWith('__Host-bh-phone-proof', 'fixture-proof', expect.objectContaining({ httpOnly: true }))
})
