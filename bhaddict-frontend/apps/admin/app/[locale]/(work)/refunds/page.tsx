import Link from 'next/link'
import { notFound } from 'next/navigation'
import { Price } from '@bhaddict/ui'
import type { Schemas } from '@bhaddict/api-client'
import { backend } from '../../../../lib/backend'
import { requireAdminSession } from '../../../../lib/session'
import { actionForm } from '../../../../lib/admin-schema'
import { BrowseTable } from '../../../browse-table'
import { MutationForm } from '../../../mutation-form'

// The current backend also returns pending cases, which have no approval date.
type RefundCase = Omit<Schemas['RefundView'], 'approvedAt'> & {
  approvedAt?: string | null
  status?: 'PENDING_APPROVAL' | 'APPROVED' | 'SETTLED'
}
const pageSize = 50
const labels = {
  PENDING_APPROVAL: ['Awaiting approval', 'កំពុងរង់ចាំការអនុម័ត'],
  APPROVED: ['Awaiting settlement', 'កំពុងរង់ចាំការសងប្រាក់'],
  SETTLED: ['Refunded', 'បានសងប្រាក់'],
} as const

export default async function Refunds({ params, searchParams }: {
  params: Promise<{ locale: string }>; searchParams: Promise<{ page?: string }>
}) {
  const { locale } = await params
  const { headers, role } = await requireAdminSession(locale)
  if (role !== 'ADMIN') notFound()
  const raw = (await searchParams).page
  const page = /^\d{1,5}$/.test(raw ?? '') ? Math.min(Number(raw), 10000) : 0
  const cases: RefundCase[] | null = await backend.request('refunds', { query: { page } }, { headers })
    .then(result => result.data, () => null)
  const km = locale === 'km'
  return <>
    <h1>{km ? 'ការសងប្រាក់' : 'Refunds'}</h1>
    <MutationForm label="Approve refund" spec={actionForm('approve')} />
    {cases === null ? <p role="alert">{km ? 'មិនអាចផ្ទុកការសងប្រាក់បានទេ។' : 'Could not load refunds. Refresh to try again.'}</p>
      : <BrowseTable key={page} columns={['Order', 'Amount', 'Status', 'Reason', 'Actions']} rows={cases.map(refund => {
        const state = refund.status && Object.hasOwn(labels, refund.status) ? refund.status
          : refund.settledAt ? 'SETTLED' : refund.approvedAt ? 'APPROVED' : 'PENDING_APPROVAL'
        const status = labels[state][km ? 1 : 0]
        return { id: refund.id, search: `${refund.orderId} ${refund.id} ${status} ${refund.reason} ${refund.reference ?? ''}`, group: status, cells: [
          <Link href={`/${locale}/orders/${refund.orderId}`}>{refund.orderId}</Link>,
          <Price amount={refund.amount} currency={refund.currency} locale={locale} />,
          <span className="status-badge">{status}</span>,
          refund.reason,
          state === 'PENDING_APPROVAL'
            ? <MutationForm label="Approve this refund" spec={actionForm('approve')}
              values={{ orderId: refund.orderId, amount: refund.amount, reason: refund.reason, returnId: refund.returnId ?? undefined }} />
            : state === 'APPROVED'
              ? <MutationForm label="Record refund settlement" spec={actionForm('settle', { id: refund.id })} />
              : refund.reference ?? '—',
        ] }
      })} />}
    <div className="row">
      {page > 0 && <Link className="button" href={`?page=${page - 1}`}>Previous</Link>}
      {cases?.length === pageSize && page < 10000 && <Link className="button" href={`?page=${page + 1}`}>Next</Link>}
    </div>
  </>
}
