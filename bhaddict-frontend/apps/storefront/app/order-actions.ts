import type * as Requests from '../lib/order-requests'
import { post } from '../lib/post'

export const actOnOrder: typeof Requests.actOnOrder = (...args) => post('/api/order', ['actOnOrder', ...args], { ok: false, status: 503 })
export const exchangeOptions: typeof Requests.exchangeOptions = (...args) => post('/api/order', ['exchangeOptions', ...args], null)
