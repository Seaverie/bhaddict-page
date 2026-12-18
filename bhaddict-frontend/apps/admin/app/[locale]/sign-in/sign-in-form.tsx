'use client'

import { useRouter } from 'next/navigation'
import { useState, useTransition } from 'react'
import { formError } from '@bhaddict/api-client'

export function SignInForm({ locale }: { locale: string }) {
  const router = useRouter()
  const km = locale === 'km'
  const [pending, start] = useTransition()
  const [error, setError] = useState('')
  return <form className="panel stack" onSubmit={event => {
    event.preventDefault()
    const { email, password } = Object.fromEntries(new FormData(event.currentTarget))
    start(async () => {
      setError('')
      try {
        const response = await fetch('/api/sign-in', {
          method: 'POST', headers: { 'Content-Type': 'application/json' },
          body: JSON.stringify({ email, password }),
        })
        const result = response.ok ? await response.json() : { ok: false, status: response.status }
        if (result.ok) { router.replace(`/${locale}`); router.refresh() }
        else setError(formError(result, locale))
      } catch { setError(formError({ status: 503 }, locale)) }
    })
  }}>
    <label>{km ? 'អ៊ីមែល' : 'Email'}<input name="email" type="email" autoComplete="username" required /></label>
    <label>{km ? 'ពាក្យសម្ងាត់' : 'Password'}<input name="password" type="password" minLength={12} autoComplete="current-password" required /></label>
    <button className="primary" disabled={pending}>{km ? 'ចូលគណនី' : 'Sign in'}</button>
    {error && <p role="alert">{error}</p>}
  </form>
}
