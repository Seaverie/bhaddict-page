'use server'

import { z } from 'zod'
import { failed } from '@bhaddict/api-client'
import { backend } from '../lib/backend'
import { adminSession } from '../lib/session'
import { shipmentForOrder } from '../lib/order-shipment'

export async function markDelivered(orderId: string) {
  const session = await adminSession()
  if (!session || !z.uuid().safeParse(orderId).success) return failed(undefined, { status: session ? 400 : 401 })
  try {
    const shipment = await shipmentForOrder(orderId, session.headers)
    if (!shipment) return failed(undefined, { status: 404 })
    if (shipment.status === 'DELIVERED') return { ok: true as const }
    const path = { id: shipment.id }
    if (shipment.status === 'SHIPPED') await backend.request('event', { path, body: {
      status: 'OUT_FOR_DELIVERY', detail: 'Out for delivery',
    } }, { headers: session.headers })
    else if (shipment.status !== 'OUT_FOR_DELIVERY') return failed(undefined, { status: 409, code: 'SHIPMENT_CONFLICT' })
    await backend.request('event', { path, body: { status: 'DELIVERED', detail: 'Delivered to customer' } }, { headers: session.headers })
    return { ok: true as const }
  } catch (error) { return failed(error) }
}

