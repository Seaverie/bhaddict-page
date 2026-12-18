'use client'

import { useRouter } from 'next/navigation'
import { useState, useTransition } from 'react'
import { requestPhone, verifyPhone } from '../../../checkout-actions'
import { formError } from '@bhaddict/api-client'

export function RecoverForm({ locale, id }: { locale: string; id: string }) {
  const router = useRouter()
  const l = (en: string, km: string) => locale === 'km' ? km : en
  const [order, setOrder] = useState(id)
  const [phone, setPhone] = useState('')
  const [challenge, setChallenge] = useState('')
  const [code, setCode] = useState('')
  const [error, setError] = useState('')
  const [pending, start] = useTransition()
  return <form className="panel stack" onSubmit={event => {
    event.preventDefault()
    start(async () => {
      setError('')
      if (challenge) {
        const result = await verifyPhone(challenge, code, order.trim())
        if (result.ok) router.push(`/${locale}/orders/${order.trim()}`)
        else setError(formError(result, locale))
      } else {
        const result = await requestPhone(phone.trim(), true)
        if (result.ok) setChallenge(result.challenge)
        else setError(formError(result, locale))
      }
    })
  }}>
    <label>{l('Order ID', 'លេខសម្គាល់ការបញ្ជាទិញ')}<input value={order} onChange={event => setOrder(event.target.value)} required /></label>
    <label>{l('Order phone', 'លេខទូរស័ព្ទក្នុងការបញ្ជាទិញ')}<input type="tel" value={phone} readOnly={!!challenge} onChange={event => setPhone(event.target.value)} required /></label>
    {challenge && <label>{l('Verification code', 'លេខកូដផ្ទៀងផ្ទាត់')}<input inputMode="numeric" autoComplete="one-time-code"
      value={code} onChange={event => setCode(event.target.value)} required /></label>}
    {error && <p role="alert">{error}</p>}
    <button disabled={pending} className="primary">{challenge ? l('Verify and recover', 'ផ្ទៀងផ្ទាត់') : l('Send code', 'ផ្ញើលេខកូដ')}</button>
  </form>
}
