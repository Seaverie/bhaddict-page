import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { cleanup, fireEvent, render, screen, within, waitFor } from '@testing-library/react'
import { afterEach, expect, test, vi } from 'vitest'
import { CheckoutForm } from '../../apps/storefront/app/[locale]/checkout/checkout-form'
import { checkoutSchema } from '../../apps/storefront/lib/checkout-schema'
import { placeOrder, quoteOrder, requestPhone, verifyPhone } from '../../apps/storefront/app/checkout-actions'

const { push } = vi.hoisted(() => ({ push: vi.fn() }))
vi.mock('next/navigation', () => ({ useRouter: () => ({ push }) }))
vi.mock('../../apps/storefront/app/checkout-actions', () => ({
  requestPhone: vi.fn(), verifyPhone: vi.fn(), quoteOrder: vi.fn(), placeOrder: vi.fn(),
}))
afterEach(() => { cleanup(); vi.unstubAllGlobals(); vi.resetAllMocks() })

test('checkout offers USD and KHR and requires an address before quoting', async () => {
  vi.stubGlobal('fetch', vi.fn(async () => Response.json([])))
  render(<QueryClientProvider client={new QueryClient()}><CheckoutForm locale="en" addresses={[]} /></QueryClientProvider>)
  expect(screen.getByRole('option', { name: 'KHR' })).toBeTruthy()
  fireEvent.click(screen.getByRole('button', { name: 'Get totals' }))
  expect(await screen.findByRole('alert')).toHaveProperty('textContent', 'Check the delivery address and phone number.')
  expect(screen.queryByRole('button', { name: 'Place order' })).toBeNull()
})

test('checkout rejects a non-locality value and an invalid phone before sending', () => {
  expect(checkoutSchema.safeParse({ address: { provinceId: 'free text', recipientPhone: '123' }, currency: 'KHR', method: 'COD' }).success).toBe(false)
})

test('verified COD checkout retries an unchanged order with the same idempotency key', async () => {
  const ids = [
    'b0080000-0000-4000-8000-000000000001', 'b0080000-0000-4000-8000-000000000002',
    'b0080000-0000-4000-8000-000000000003',
  ]
  vi.stubGlobal('fetch', vi.fn(async (input: string) => {
    const parent = new URL(input, 'http://localhost').searchParams.get('parent')
    const index = parent ? ids.indexOf(parent) + 1 : 0
    return Response.json([{ id: ids[index], nameEn: ['Phnom Penh', 'Daun Penh', 'Wat Phnom'][index] }])
  }))
  vi.mocked(requestPhone).mockResolvedValue({ ok: true, challenge: ids[0] })
  vi.mocked(verifyPhone).mockResolvedValue({ ok: true })
  vi.mocked(quoteOrder).mockResolvedValue({ ok: true, totals: {
    currency: 'USD', khrPerUsd: 4000, subtotalUsd: 14, deliveryUsd: 2, discountUsd: 0, totalUsd: 16, payable: 16, roundingAdjustment: 0,
  } })
  vi.mocked(placeOrder).mockResolvedValueOnce({ ok: false, status: 503 }).mockResolvedValueOnce({ ok: true, id: 'test-order', method: 'COD' })
  render(<QueryClientProvider client={new QueryClient()}><CheckoutForm locale="en" addresses={[]} /></QueryClientProvider>)
  const fill = (name: string, value: string) => fireEvent.change(screen.getByLabelText(name, { exact: true }), { target: { value } })
  fill('Recipient name', 'Fixture')
  fill('Phone', '012345678')
  fireEvent.click(screen.getByRole('button', { name: 'Send code' }))
  await screen.findByLabelText('Verification code')
  fill('Verification code', '123456')
  fireEvent.click(screen.getByRole('button', { name: 'Verify', exact: true }))
  await screen.findByText('Phone verified')
  for (const [index, label] of ['Province', 'District', 'Commune'].entries()) {
    const select = screen.getByLabelText(label)
    await within(select).findByRole('option', { name: ['Phnom Penh', 'Daun Penh', 'Wat Phnom'][index] })
    fireEvent.change(select, { target: { value: ids[index] } })
  }
  fill('Street address', 'Fixture address')
  fireEvent.click(screen.getByRole('button', { name: 'Get totals' }))
  const place = await screen.findByRole('button', { name: 'Place order' })
  fireEvent.click(place)
  await screen.findByText('The service is unavailable right now. Please try again.')
  fireEvent.click(place)
  await waitFor(() => expect(push).toHaveBeenCalledWith('/en/orders/test-order'))
  const attempts = vi.mocked(placeOrder).mock.calls
  expect(attempts).toHaveLength(2)
  expect(attempts[0][1]).toBe('COD')
  expect(attempts[0][2]).toMatch(/^[\da-f-]{36}$/)
  expect(attempts[1][2]).toBe(attempts[0][2])
})

test('send code gives immediate feedback and shows retry, confirmation, and the resend countdown', async () => {
  vi.stubGlobal('fetch', vi.fn(async () => Response.json([])))
  let respond: (value: Awaited<ReturnType<typeof requestPhone>>) => void = () => {}
  vi.mocked(requestPhone).mockImplementationOnce(() => new Promise(resolve => { respond = resolve }))
    .mockResolvedValueOnce({ ok: true, challenge: 'test-challenge' })
  render(<QueryClientProvider client={new QueryClient()}><CheckoutForm locale="en" addresses={[]} /></QueryClientProvider>)
  fireEvent.change(screen.getByLabelText('Phone', { exact: true }), { target: { value: '12345678' } })
  fireEvent.click(screen.getByRole('button', { name: 'Send code' }))
  expect(screen.getByRole('button', { name: 'Sending…' })).toBeTruthy()
  respond({ ok: false, status: 429, code: 'RATE_LIMITED' })
  expect(await screen.findByText(/Too many attempts/)).toBeTruthy()
  fireEvent.click(screen.getByRole('button', { name: 'Retry sending code' }))
  expect(await screen.findByLabelText('Verification code')).toBeTruthy()
  expect(screen.getByRole('button', { name: 'Verify', exact: true })).toBeTruthy()
  expect(screen.getByText(/Code sent to .*5678/)).toBeTruthy()
  expect((screen.getByRole('button', { name: /Resend in/ }) as HTMLButtonElement).disabled).toBe(true)
  expect(requestPhone).toHaveBeenCalledWith('+85512345678')
})
