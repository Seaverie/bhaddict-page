import { BackendDebug } from '@bhaddict/ui/backend-debug'
import { NextIntlClientProvider } from 'next-intl'
import Link from 'next/link'
import { notFound } from 'next/navigation'
import { connection } from 'next/server'
import type { ReactNode } from 'react'
import { Wordmark } from '@bhaddict/ui'
import { Providers } from '../../providers'

export default async function LocaleLayout({ children, params }: {
  children: ReactNode; params: Promise<{ locale: string }>
}) {
  await connection()
  const { locale } = await params
  if (locale !== 'en' && locale !== 'km') notFound()
  return <html lang={locale}><body>
    <Providers><NextIntlClientProvider locale={locale} messages={{}} timeZone="Asia/Phnom_Penh">
      <header className="bar"><nav className="shell" aria-label={locale === 'km' ? 'ម៉ឺនុយ' : 'Main navigation'}>
        <Link href={`/${locale}`}><Wordmark admin /></Link>
        <div className="row"><Link href="/en" lang="en">English</Link><Link href="/km" lang="km">ខ្មែរ</Link></div>
      </nav></header>
      <main className="shell">{children}</main>
      {process.env.NODE_ENV === 'development' && process.env.BHADDICT_DEV_API_LOG === '1' && <BackendDebug />}
    </NextIntlClientProvider></Providers>
  </body></html>
}
