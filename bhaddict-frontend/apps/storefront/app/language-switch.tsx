'use client'

import Link from 'next/link'
import { usePathname } from 'next/navigation'

export function LanguageSwitch({ locale }: { locale: string }) {
  const path = usePathname().replace(/^\/(en|km)(?=\/|$)/, '')
  return <>
    <Link href={`/en${path}`} lang="en" aria-current={locale === 'en' ? 'true' : undefined}>English</Link>
    <Link href={`/km${path}`} lang="km" aria-current={locale === 'km' ? 'true' : undefined}>ខ្មែរ</Link>
  </>
}
