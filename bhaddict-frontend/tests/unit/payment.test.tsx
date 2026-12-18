import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { cleanup, fireEvent, render, screen } from '@testing-library/react'
import { afterEach, expect, test, vi } from 'vitest'
import { PaymentStatus } from '../../apps/storefront/app/[locale]/orders/[id]/payment/payment-status'
import { renewPayment } from '../../apps/storefront/app/payment-actions'

vi.mock('../../apps/storefront/app/payment-actions', () => ({ renewPayment: vi.fn() }))
afterEach(() => { cleanup(); vi.unstubAllGlobals(); vi.resetAllMocks() })

const expired = { method: 'KHQR', state: 'EXPIRED', amount: 64000, currency: 'KHR' } as const
test('renew uses the same order and renders the returned payment state', async () => {
  vi.stubGlobal('fetch', vi.fn(async () => Response.json(expired)))
  vi.mocked(renewPayment).mockResolvedValue({ ok: true, data: { ...expired, state: 'PAID' } })
  render(<QueryClientProvider client={new QueryClient()}><PaymentStatus id="test-order" locale="en" /></QueryClientProvider>)
  expect(await screen.findByText(/64,000/)).toBeTruthy()
  fireEvent.click(await screen.findByRole('button', { name: 'Get new QR' }))
  expect(await screen.findByText('Paid')).toBeTruthy()
  expect(renewPayment).toHaveBeenCalledWith('test-order')
  expect(screen.queryByRole('button', { name: 'Get new QR' })).toBeNull()
})

test('payment status failures offer a retry', async () => {
  vi.stubGlobal('fetch', vi.fn(async () => new Response(null, { status: 503 })))
  render(<QueryClientProvider client={new QueryClient()}><PaymentStatus id="test-order" locale="en" /></QueryClientProvider>)
  expect(await screen.findByText('Could not check payment status.')).toBeTruthy()
  expect(screen.getByRole('button', { name: 'Try status check again' })).toBeTruthy()
})
