import { expect, test, vi } from 'vitest'
import { markDelivered } from '../../apps/admin/app/admin-actions'
import { backend } from '../../apps/admin/lib/backend'
import { shipmentForOrder } from '../../apps/admin/lib/order-shipment'

vi.mock('../../apps/admin/lib/order-shipment', () => ({ shipmentForOrder: vi.fn(), rememberShipment: vi.fn() }))
vi.mock('../../apps/admin/lib/session', () => ({ adminSession: vi.fn(async () => ({ role: 'STAFF', headers: {} })) }))
vi.mock('../../apps/admin/lib/backend', () => ({ backend: { request: vi.fn(async () => ({})) } }))

test('marking delivery uses the shipment linked to the order and records the required intermediate step', async () => {
  const orderId = 'b0070000-0000-4000-8000-000000000001'
  const id = 'b0070000-0000-4000-8000-000000000002'
  vi.mocked(shipmentForOrder).mockResolvedValue({ id, orderId, status: 'SHIPPED', carrier: 'Courier', trackingNumber: 'TEST-1', events: [] })
  expect(await markDelivered(orderId)).toEqual({ ok: true })
  expect(backend.request).toHaveBeenNthCalledWith(1, 'event', expect.objectContaining({
    path: { id }, body: expect.objectContaining({ status: 'OUT_FOR_DELIVERY' }),
  }), { headers: {} })
  expect(backend.request).toHaveBeenNthCalledWith(2, 'event', expect.objectContaining({
    path: { id }, body: expect.objectContaining({ status: 'DELIVERED' }),
  }), { headers: {} })
})
