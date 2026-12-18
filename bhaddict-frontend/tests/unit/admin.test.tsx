import { cleanup, render, screen } from '@testing-library/react'
import { afterEach, expect, test, vi } from 'vitest'
import { AdminNav } from '../../apps/admin/app/admin-nav'
import { MutationForm } from '../../apps/admin/app/mutation-form'
import { canAct } from '../../apps/admin/lib/access'
import { actionForm, mutationInput } from '../../apps/admin/lib/admin-schema'
import { orderFilters } from '../../apps/admin/lib/filters'

vi.mock('../../apps/admin/app/idle-guard', () => ({ IdleGuard: () => null }))
vi.mock('../../apps/admin/lib/mutation-client', () => ({ performAdminAction: vi.fn() }))
vi.mock('next/navigation', () => ({ useRouter: () => ({ replace: vi.fn(), refresh: vi.fn() }) }))
vi.mock('next-intl', () => ({ useLocale: () => 'en' }))
afterEach(cleanup)

test('staff navigation and actions exclude admin-only privileges', () => {
  render(<AdminNav locale="en" role="STAFF" />)
  expect(screen.getByRole('link', { name: 'Orders' })).toBeTruthy()
  expect(screen.queryByRole('link', { name: 'Payments to review' })).toBeNull()
  expect(canAct('STAFF', 'adminCancel')).toBe(false)
  expect(canAct('STAFF', 'collect')).toBe(true)
})

test('sensitive mutations require password and explicit confirmation', () => {
  render(<MutationForm spec={actionForm('changeRole')} label="Change role" />)
  expect((screen.getByLabelText('Confirm your password') as HTMLInputElement).required).toBe(true)
  expect((screen.getByLabelText('Confirm this action') as HTMLInputElement).required).toBe(true)
})

test('order date filters send inclusive and exclusive Phnom Penh timestamps', () => {
  expect(orderFilters({ status: 'PREPARING', from: '2026-12-16', to: '2026-12-16', page: '2', search: 'BH-123' }).query)
    .toEqual({ status: 'PREPARING', createdFrom: '2026-12-16T00:00:00+07:00', createdBefore: '2026-12-17T00:00:00+07:00', page: 2, search: 'BH-123' })
})

test('admin refund input includes the server idempotency header', () => {
  const uuid = 'b0070000-0000-4000-8000-000000000001'
  const data = new FormData()
  data.set('orderId', uuid)
  data.set('amount', '5.25')
  data.set('reason', 'Returned parcel')
  expect(mutationInput('approve', {}, data, uuid)).toMatchObject({
    header: { 'Idempotency-Key': uuid }, body: { orderId: uuid, amount: 5.25, reason: 'Returned parcel' },
  })
})
