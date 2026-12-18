import type * as Requests from '../lib/checkout-requests'
import { post } from '../lib/post'

export const requestPhone: typeof Requests.requestPhone = (...args) => post('/api/checkout', ['requestPhone', ...args], { ok: false, status: 503 })
export const verifyPhone: typeof Requests.verifyPhone = (...args) => post('/api/checkout', ['verifyPhone', ...args], { ok: false, status: 503 })
export const quoteOrder: typeof Requests.quoteOrder = (...args) => post('/api/checkout', ['quoteOrder', ...args], { ok: false, status: 503 })
export const placeOrder: typeof Requests.placeOrder = (...args) => post('/api/checkout', ['placeOrder', ...args], { ok: false, status: 503 })
