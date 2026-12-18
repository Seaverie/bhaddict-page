import type { Operations, Schemas } from '@bhaddict/api-client'
import { z } from 'zod'

export const statuses = [
  'AWAITING_PAYMENT', 'CONFIRMED', 'PREPARING', 'SHIPPED', 'OUT_FOR_DELIVERY',
  'DELIVERED', 'DELIVERY_FAILED', 'RETURN_TO_SENDER', 'CANCELLED', 'EXPIRED', 'REVIEW_REQUIRED', 'REJECTED',
] as const satisfies readonly Schemas['OrderResponse']['status'][]

export function businessDate(date = new Date()) {
  return new Intl.DateTimeFormat('sv-SE', { timeZone: 'Asia/Phnom_Penh', year: 'numeric', month: '2-digit', day: '2-digit' }).format(date)
}

export function nextDate(day: string) {
  return new Date(Date.parse(`${day}T00:00:00Z`) + 86_400_000).toISOString().slice(0, 10)
}

const filterSchema = z.object({
  status: z.enum(statuses).optional().catch(undefined),
  from: z.iso.date().optional().catch(undefined),
  to: z.iso.date().optional().catch(undefined),
  search: z.string().trim().regex(/^[\w-]{1,80}$/).optional().catch(undefined),
  page: z.coerce.number().int().min(0).max(10000).catch(0).default(0),
})

export function orderFilters(raw: Record<string, unknown>) {
  const value = filterSchema.parse(raw)
  const query: Operations['adminOrders']['input']['query'] = {
    page: value.page, status: value.status, search: value.search,
    createdFrom: value.from && `${value.from}T00:00:00+07:00`,
    createdBefore: value.to && `${nextDate(value.to)}T00:00:00+07:00`,
  }
  return { value, query }
}
