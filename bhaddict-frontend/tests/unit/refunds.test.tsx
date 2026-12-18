import { cleanup, fireEvent, render, screen } from '@testing-library/react'
import { afterEach, expect, test, vi } from 'vitest'
import Refunds from '../../apps/admin/app/[locale]/(work)/refunds/page'
import AdminOrder from '../../apps/admin/app/[locale]/(work)/orders/[id]/page'
import { backend } from '../../apps/admin/lib/backend'

vi.mock('../../apps/admin/lib/backend', () => ({ backend: { request: vi.fn() } }))
vi.mock('../../apps/admin/lib/session', () => ({ requireAdminSession: async () => ({ headers: {}, role: 'ADMIN' }) }))
vi.mock('../../apps/admin/lib/order-shipment', () => ({ shipmentForOrder: async () => null }))
vi.mock('../../apps/admin/app/mutation-form', () => ({ MutationForm: ({ label }: { label: string }) => <button>{label}</button> }))
vi.mock('../../apps/admin/app/order-tools', () => ({ QuickOrderAction: () => null }))
afterEach(() => { cleanup(); vi.resetAllMocks() })

const id = 'b0070000-0000-4000-8000-000000000001'
const pending = {
  id, orderId: id, currency: 'USD', amount: 15, reason: 'Order cancelled',
  approvedAt: null, settledAt: null, status: 'PENDING_APPROVAL',
}

test('array-based refund pages link to later cases and find a pending case by order ID', async () => {
  vi.mocked(backend.request).mockResolvedValueOnce({ status: 200, headers: new Headers(),
    data: Array.from({ length: 50 }, (_, i) => ({ ...pending, id: `refund-${i}` })),
  })
  vi.mocked(backend.request).mockResolvedValueOnce({ status: 200, headers: new Headers(), data: [pending] })
  const params = Promise.resolve({ locale: 'en' })
  const view = render(await Refunds({ params, searchParams: Promise.resolve({}) }))
  expect(screen.getByRole('link', { name: 'Next' }).getAttribute('href')).toBe('?page=1')
  view.rerender(await Refunds({ params, searchParams: Promise.resolve({ page: '1' }) }))
  expect(backend.request).toHaveBeenLastCalledWith('refunds', { query: { page: 1 } }, { headers: {} })
  fireEvent.change(screen.getByRole('searchbox'), { target: { value: id } })
  expect(screen.getByRole('link', { name: id }).getAttribute('href')).toBe(`/en/orders/${id}`)
  expect(screen.getByText('Order cancelled')).toBeTruthy()
  expect(screen.getByRole('button', { name: 'Approve this refund' })).toBeTruthy()
  expect(screen.queryByRole('button', { name: 'Record refund settlement' })).toBeNull()
})

test.each([
  ['REFUND_PENDING', 'Refund pending'],
  ['PARTIALLY_REFUNDED', 'Partially refunded'],
  ['REFUNDED', 'Refunded'],
])('admin order displays %s', async (paymentState, label) => {
  vi.mocked(backend.request).mockResolvedValue({ status: 200, headers: new Headers(), data: {
    id, number: 'BH-REFUND', status: 'CANCELLED', paymentMethod: 'COD', paymentState,
    items: [], history: [], totals: { payable: 15, currency: 'USD' },
  } } as never)
  render(await AdminOrder({ params: Promise.resolve({ locale: 'en', id }) }))
  expect(screen.getByText(label)).toBeTruthy()
  expect(screen.getByRole('link', { name: 'View refunds' }).getAttribute('href')).toBe('/en/refunds')
})
