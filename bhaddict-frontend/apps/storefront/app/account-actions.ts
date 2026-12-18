import type * as Requests from '../lib/account-requests'
import { post } from '../lib/post'

export const signIn: typeof Requests.signIn = (...args) => post('/api/account', ['signIn', ...args], { ok: false, status: 503 })
export const signOut: typeof Requests.signOut = (...args) => post('/api/account', ['signOut', ...args], undefined)
export const beginReset: typeof Requests.beginReset = (...args) => post('/api/account', ['beginReset', ...args], { ok: false, status: 503 })
export const finishReset: typeof Requests.finishReset = (...args) => post('/api/account', ['finishReset', ...args], { ok: false, status: 503 })
export const saveProfile: typeof Requests.saveProfile = (...args) => post('/api/account', ['saveProfile', ...args], { ok: false, status: 503 })
export const saveAddress: typeof Requests.saveAddress = (...args) => post('/api/account', ['saveAddress', ...args], { ok: false, status: 503 })
export const deleteAddress: typeof Requests.deleteAddress = (...args) => post('/api/account', ['deleteAddress', ...args], { ok: false, status: 503 })
export const removeWish: typeof Requests.removeWish = (...args) => post('/api/account', ['removeWish', ...args], { ok: false, status: 503 })
