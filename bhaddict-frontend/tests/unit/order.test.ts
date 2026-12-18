import { expect, test, vi } from 'vitest'
import { actOnOrder } from '../../apps/storefront/lib/order-requests'
import { api } from '../../apps/storefront/lib/catalog'
import { orderSession, storeGuestOrder } from '../../apps/storefront/lib/order-session'

vi.mock('../../apps/storefront/lib/catalog', () => ({ api: { request: vi.fn() } }))
vi.mock('../../apps/storefront/lib/order-session', () => ({ orderSession: vi.fn(), storeGuestOrder: vi.fn() }))

test('a rotating order response updates the secure credential used on the next action', async () => {
  const id = 'b0070000-0000-4000-8000-000000000001'
  let credential = 'initial'
  vi.mocked(orderSession).mockImplementation(async () => ({ header: { 'X-Guest-Order': credential }, headers: {} }))
  vi.mocked(storeGuestOrder).mockImplementation(async (_id, token) => { credential = token })
  vi.mocked(api.request).mockResolvedValueOnce({ status: 200, data: undefined, headers: new Headers({ 'X-Guest-Order': 'replacement' }) })
  vi.mocked(api.request).mockResolvedValueOnce({ status: 200, data: undefined, headers: new Headers() })
  expect((await actOnOrder(id, { kind: 'address' })).ok).toBe(true)
  expect((await actOnOrder(id, { kind: 'invoice' })).ok).toBe(true)
  expect(api.request).toHaveBeenLastCalledWith('invoice', { path: { id }, header: { 'X-Guest-Order': 'replacement' } }, { headers: {} })
})
