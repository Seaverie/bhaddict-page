import Link from 'next/link'
import { notFound } from 'next/navigation'
import { z } from 'zod'
import { PaymentStatus } from './payment-status'

export default async function PaymentPage({ params }: { params: Promise<{ locale: string; id: string }> }) {
  const { locale, id } = await params
  if (!z.uuid().safeParse(id).success) notFound()
  return <div className="stack">
    <h1>{locale === 'km' ? 'ទូទាត់តាម KHQR' : 'Pay with KHQR'}</h1>
    <PaymentStatus id={id} locale={locale} />
    <Link href={`/${locale}/orders/${id}`}>{locale === 'km' ? 'មើលការបញ្ជាទិញ' : 'View order'}</Link>
  </div>
}
