import Link from 'next/link'
import { redirect } from 'next/navigation'
import type { ReactNode } from 'react'
import { storefrontSession } from '../../../lib/session'

export default async function AccountLayout({ children, params }: { children: ReactNode; params: Promise<{ locale: string }> }) {
  const { locale } = await params
  if (!(await storefrontSession()).access) redirect(`/${locale}/login`)
  const km = locale === 'km'
  return <section className="stack">
    <nav className="row" aria-label={km ? 'គណនី' : 'Account'}>
      {[
        ['', km ? 'ប្រវត្តិរូប' : 'Profile'],
        ['/addresses', km ? 'អាសយដ្ឋាន' : 'Addresses'],
        ['/orders', km ? 'ការបញ្ជាទិញ' : 'Orders'],
        ['/wishlist', km ? 'បញ្ជីចំណូលចិត្ត' : 'Wishlist'],
      ].map(([path, label]) => <Link className="button" key={path} href={`/${locale}/account${path}`}>{label}</Link>)}
    </nav>
    {children}
  </section>
}
