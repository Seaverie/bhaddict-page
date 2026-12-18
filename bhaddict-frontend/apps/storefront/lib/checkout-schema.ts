import { z } from 'zod'
import { normalizePhone } from './phone'

export const addressSchema = z.object({
  recipientName: z.string().trim().min(1).max(120),
  recipientPhone: z.string().transform(value => normalizePhone(value) ?? value).pipe(z.string().regex(/^\+855[1-9]\d{7,8}$/)),
  provinceId: z.uuid(), districtId: z.uuid(), communeId: z.uuid(),
  addressLine: z.string().trim().min(1).max(300),
})
export const quoteSchema = z.object({
  currency: z.enum(['USD', 'KHR']),
  address: addressSchema,
  coupon: z.string().trim().max(40).optional(),
})
export const checkoutSchema = quoteSchema.extend({ method: z.enum(['COD', 'KHQR']) })
