'use server'

import { failed } from '@bhaddict/api-client'
import { z } from 'zod'
import { api } from '../lib/catalog'
import { orderSession } from '../lib/order-session'

export async function renewPayment(id: string) {
  if (!z.uuid().safeParse(id).success) return { ok: false as const, status: 400 }
  const { headers, header } = await orderSession(id)
  try {
    const { data } = await api.request('renew', { path: { id }, header }, { headers })
    return { ok: true as const, data }
  } catch (error) {
    return failed(error)
  }
}
