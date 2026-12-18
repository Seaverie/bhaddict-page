import { BackendDebug } from '@bhaddict/ui/backend-debug'
import { NextIntlClientProvider } from 'next-intl'
import Link from 'next/link'
import { notFound } from 'next/navigation'
import { connection } from 'next/server'
import type { ReactNode } from 'react'
import { Wordmark } from '@bhaddict/ui'
import { Providers } from '../../providers'
import { messages } from '../../lib/messages'
import { LanguageSwitch } from '../language-switch'

export default async function LocaleLayout({ children, params }: {
  children: ReactNode; params: Promise<{ locale: string }>
}) {
  await connection()
  const { locale } = await params
  if (locale !== 'en' && locale !== 'km') notFound()
  return <html lang={locale}><body>
    <Providers><NextIntlClientProvider locale={locale} messages={messages(locale)} timeZone="Asia/Phnom_Penh">
      <header className="bar"><nav className="shell" aria-label={locale === 'km' ? 'ម៉ឺនុយ' : 'Main navigation'}>
        <Link href={`/${locale}`}><Wordmark /></Link>
        <div className="row">
          <Link href={`/${locale}/products`}>{messages(locale).shop}</Link>
          <Link href={`/${locale}/cart`}>{messages(locale).cart}</Link>
          <Link href={`/${locale}/account`}>{locale === 'km' ? 'គណនី' : 'Account'}</Link>
          <Link href={`/${locale}/orders/recover`}>{locale === 'km' ? 'តាមដាន' : 'Track order'}</Link>
          <LanguageSwitch locale={locale} />
        </div>
      </nav></header>
      <main className="shell">{children}</main>
      <footer className="bar"><nav className="shell" aria-label={locale === 'km' ? 'ជំនួយ' : 'Help'}>
        <Link href={`/${locale}/contact`}>{locale === 'km' ? 'ទំនាក់ទំនង' : 'Contact'}</Link>
        <Link href={`/${locale}/policies/delivery`}>{locale === 'km' ? 'ដឹកជញ្ជូន' : 'Delivery'}</Link>
        <Link href={`/${locale}/policies/returns`}>{locale === 'km' ? 'ការត្រឡប់' : 'Returns'}</Link>
        <Link href={`/${locale}/policies/privacy`}>{locale === 'km' ? 'ឯកជនភាព' : 'Privacy'}</Link>
        <Link href={`/${locale}/policies/terms`}>{locale === 'km' ? 'លក្ខខណ្ឌ' : 'Terms'}</Link>
      </nav></footer>
      {process.env.NODE_ENV === 'development' && process.env.BHADDICT_DEV_API_LOG === '1' && <BackendDebug />}
    </NextIntlClientProvider></Providers>
  </body></html>
}
