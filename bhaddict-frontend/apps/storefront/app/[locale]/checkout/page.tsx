import Link from 'next/link'
import { api } from '../../../lib/catalog'
import { storefrontSession } from '../../../lib/session'
import { CheckoutForm } from './checkout-form'

export default async function CheckoutPage({ params }: { params: Promise<{ locale: string }> }) {
  const { locale } = await params
  const { access, headers } = await storefrontSession()
  const saved = access ? await api.request('addresses', {}, { headers }).catch(() => null) : null
  return <div className="stack">
    <h1>{locale === 'km' ? 'ទូទាត់' : 'Checkout'}</h1>
    {!access && <Link href={`/${locale}/login?next=checkout`}>{locale === 'km' ? 'ចូលគណនី ឬបន្តជាភ្ញៀវ' : 'Sign in or continue as a guest'}</Link>}
    <CheckoutForm locale={locale} addresses={saved?.data ?? []} />
  </div>
}
