import type { Schemas } from '@bhaddict/api-client'

type Payment = Schemas['PaymentView']

export function paymentMessage(state: Payment['state'], locale: string) {
  const labels: Record<Payment['state'], [string, string]> = {
    PENDING: ['Waiting for payment', 'កំពុងរង់ចាំការទូទាត់'],
    FINAL_CHECK: ['Checking payment', 'កំពុងពិនិត្យការទូទាត់'],
    REVIEW_REQUIRED: ['Payment pending review', 'ការទូទាត់កំពុងរង់ចាំការពិនិត្យ'],
    PAID: ['Paid', 'បានទូទាត់'],
    EXPIRED: ['QR expired', 'លេខកូដ QR ផុតកំណត់'],
    CANCELLED: ['Cancelled', 'បានបោះបង់'],
    REJECTED: ['Payment rejected', 'ការទូទាត់ត្រូវបានបដិសេធ'],
    COD_DUE: ['Cash due at delivery', 'បង់ប្រាក់ពេលទទួលទំនិញ'],
    COD_UNCOLLECTED: ['Cash not collected', 'មិនបានប្រមូលប្រាក់'],
    REFUND_PENDING: ['Refund pending', 'កំពុងរង់ចាំការសងប្រាក់'],
    PARTIALLY_REFUNDED: ['Partially refunded', 'បានសងប្រាក់មួយផ្នែក'],
    REFUNDED: ['Refunded', 'បានសងប្រាក់'],
  }
  return labels[state][locale === 'km' ? 1 : 0]
}

