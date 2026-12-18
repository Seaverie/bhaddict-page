import type { Schemas } from '@bhaddict/api-client'

export const orderLabels: Record<Schemas['OrderResponse']['status'], string> = {
  AWAITING_PAYMENT: 'Waiting for payment', CONFIRMED: 'New', PREPARING: 'Preparing',
  SHIPPED: 'Shipped', OUT_FOR_DELIVERY: 'Out for delivery', DELIVERED: 'Delivered',
  DELIVERY_FAILED: 'Delivery failed', RETURN_TO_SENDER: 'Returning to shop', CANCELLED: 'Cancelled',
  EXPIRED: 'Expired', REVIEW_REQUIRED: 'Needs review', REJECTED: 'Rejected',
}
