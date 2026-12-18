'use client'

import Link from 'next/link'
import { useRouter } from 'next/navigation'
import { useState, useTransition } from 'react'
import { beginReset, finishReset, signIn } from '../../account-actions'
import { formError } from '@bhaddict/api-client'

export function AuthForm({ locale, mode, checkout }: { locale: string; mode: 'login' | 'register' | 'password-reset'; checkout: boolean }) {
  const router = useRouter()
  const l = (en: string, km: string) => locale === 'km' ? km : en
  const [pending, start] = useTransition()
  const [challenge, setChallenge] = useState('')
  const [error, setError] = useState('')
  const [merged, setMerged] = useState<number>()
  const reset = mode === 'password-reset'
  return <form className="panel stack" onSubmit={event => {
    event.preventDefault()
    const data = new FormData(event.currentTarget)
    const email = String(data.get('email') ?? '')
    const password = String(data.get('password') ?? '')
    start(async () => {
      setError('')
      if (reset && !challenge) {
        const result = await beginReset(email)
        if (result.ok) setChallenge(result.challenge)
        else setError(formError(result, locale))
      } else if (reset) {
        const result = await finishReset(challenge, String(data.get('token') ?? ''), password, String(data.get('code') ?? ''))
        if (result.ok) router.replace(`/${locale}/login${checkout ? '?next=checkout' : ''}`)
        else setError(formError(result, locale))
      } else {
        const result = await signIn({ email, password }, mode === 'register')
        if (!result.ok) setError(formError(result, locale))
        else if (result.mergeIssues.length) setMerged(result.mergeIssues.length)
        else { router.replace(`/${locale}/${checkout ? 'checkout' : 'account'}`); router.refresh() }
      }
    })
  }}>
    {!challenge && <label>{l('Email', 'អ៊ីមែល')}<input name="email" type="email" autoComplete="email" required /></label>}
    {reset && challenge && <label>{l('Code from email', 'លេខកូដពីអ៊ីមែល')}<input name="token" type="password" required /></label>}
    {reset && challenge && <label>{l('6-digit verification code', '????????????????? ? ?????')}<input name="code" inputMode="numeric" autoComplete="one-time-code" pattern="[0-9]{6}" required /></label>}
    {(!reset || challenge) && <label>{l('Password', 'ពាក្យសម្ងាត់')}<input name="password" type="password" minLength={12} maxLength={72}
      required autoComplete={mode === 'login' ? 'current-password' : 'new-password'} /></label>}
    {error && <p role="alert">{error}</p>}
    {merged === undefined ? <button className="primary" disabled={pending}>{reset && !challenge ? l('Send reset email', 'ផ្ញើអ៊ីមែល') : l('Continue', 'បន្ត')}</button> :
      <p role="status">{l('Some cart quantities changed during sign-in.', 'បរិមាណទំនិញខ្លះបានផ្លាស់ប្តូរ។')} <Link href={`/${locale}/cart`}>{l('Review cart', 'ពិនិត្យកន្ត្រក')}</Link></p>}
  </form>
}
