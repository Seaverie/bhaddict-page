import { ApiError } from '@bhaddict/api-client'
import { expect, test, vi } from 'vitest'
import { addToCart } from '../../apps/storefront/app/catalog-actions'
import { api } from '../../apps/storefront/lib/catalog'
import { storefrontSession } from '../../apps/storefront/lib/session'

vi.mock('../../apps/storefront/lib/catalog', () => ({ api: { request: vi.fn() } }))
vi.mock('../../apps/storefront/lib/session', () => ({ storefrontSession: vi.fn(), cartCookie: 'cart', secureCookie: { httpOnly: true } }))
vi.mock('next/cache', () => ({ revalidatePath: vi.fn() }))

test('add to cart replaces an expired guest cart and preserves the selected variant', async () => {
  let guestCart: string | undefined = 'fixture-stale'
  const store = { delete: vi.fn(() => { guestCart = undefined }), set: vi.fn() }
  vi.mocked(storefrontSession).mockImplementation(async () => ({ guestCart, store: store as never, access: undefined, headers: {} }))
  vi.mocked(api.request).mockRejectedValueOnce(new ApiError(404, 'CART_NOT_FOUND'))
    .mockResolvedValueOnce({ status: 200, data: { items: [], guestCartToken: 'fixture-new' }, headers: new Headers() })
  const variantId = 'b0060000-0000-4000-8000-000000000001'
  expect((await addToCart(variantId)).ok).toBe(true)
  expect(api.request).toHaveBeenNthCalledWith(2, 'put', {
    path: { variantId }, header: { 'X-Guest-Cart': undefined }, body: { quantity: 1 },
  }, { headers: {} })
  expect(store.set).toHaveBeenCalledWith('cart', 'fixture-new', expect.objectContaining({ httpOnly: true }))
})
