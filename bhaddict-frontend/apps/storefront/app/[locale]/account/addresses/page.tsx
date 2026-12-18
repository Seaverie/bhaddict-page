import { api } from '../../../../lib/catalog'
import { storefrontSession } from '../../../../lib/session'
import { Addresses } from './addresses'

export default async function AddressesPage({ params }: { params: Promise<{ locale: string }> }) {
  const { locale } = await params
  const { headers } = await storefrontSession()
  const addresses = await api.request('addresses', {}, { headers }).catch(() => null)
  return <section className="stack">
    <h1>{locale === 'km' ? 'អាសយដ្ឋាន' : 'Addresses'}</h1>
    {addresses ? <Addresses items={addresses.data} locale={locale} />
      : <p role="alert">{locale === 'km' ? 'មិនអាចផ្ទុកបាន។' : 'Could not load addresses.'}</p>}
  </section>
}
