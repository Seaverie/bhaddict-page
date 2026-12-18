import { test, expect, vi } from 'vitest'
import { ApiError, createApiClient, formError } from '@bhaddict/api-client'
import { saveAddress } from '../../apps/storefront/lib/account-requests'
import { api } from '../../apps/storefront/lib/catalog'
import { storefrontSession } from '../../apps/storefront/lib/session'

vi.mock('../../apps/storefront/lib/catalog', () => ({ api: { request: vi.fn() } }))
vi.mock('../../apps/storefront/lib/session', () => ({ storefrontSession: vi.fn() }))

test.each(['012345678', '12345678', '+85512345678'])('address accepts %s without OTP and sends the international format', async phone => {
  vi.mocked(storefrontSession).mockResolvedValue({ access: 'fixture', headers: {}, store: {} as never, guestCart: undefined })
  vi.mocked(api.request).mockResolvedValue({ status: 201, data: undefined, headers: new Headers() })
  const id = 'b0080000-0000-4000-8000-000000000001'
  const result = await saveAddress({ recipientName: 'Test', recipientPhone: phone, addressLine: 'Test', provinceId: id, districtId: id, communeId: id })
  expect(result.ok).toBe(true)
  expect(api.request).toHaveBeenLastCalledWith('createAddress', { body: expect.objectContaining({ recipientPhone: '+85512345678' }) }, { headers: {} })
})

test('backend errors retain their safe code and field names for English and Khmer without exposing raw details', async () => {
  const api = createApiClient({ baseUrl: 'http://localhost', fetcher: async () =>
    Response.json({ code: 'INVALID_REQUEST', message: 'private detail', fieldErrors: [{ field: 'recipientPhone' }] }, { status: 400 }) })
  const error = await api.request('locations', {}).catch((caught: unknown) => caught)
  expect(error).toBeInstanceOf(ApiError)
  expect(formError(error as ApiError, 'en')).toBe('Enter a valid Cambodian mobile number.')
  expect(formError(error as ApiError, 'km')).toBe('សូមបញ្ចូលលេខទូរស័ព្ទកម្ពុជាដែលត្រឹមត្រូវ។')
})
