'use client'

import { formError, type Schemas } from '@bhaddict/api-client'
import { Price } from '@bhaddict/ui'
import { useQuery } from '@tanstack/react-query'
import { useRouter } from 'next/navigation'
import { useEffect, useRef, useState } from 'react'
import { useForm } from 'react-hook-form'
import { z } from 'zod'
import { placeOrder, quoteOrder, requestPhone, verifyPhone } from '../../checkout-actions'
import { checkoutSchema } from '../../../lib/checkout-schema'
import { normalizePhone } from '../../../lib/phone'

type Fields = z.infer<typeof checkoutSchema>
type Address = Schemas['AddressResponse']

function useLocations(parent: string, enabled: boolean) {
  return useQuery({
    queryKey: ['locations', parent],
    enabled,
    queryFn: async ({ signal }): Promise<Schemas['LocationResponse'][]> => {
      const response = await fetch(`/api/locations?${new URLSearchParams(parent ? { parent } : {})}`, { signal })
      if (!response.ok) throw new Error('Locations unavailable')
      return response.json()
    },
  })
}

export function CheckoutForm({ locale, addresses }: { locale: string; addresses: Address[] }) {
  const router = useRouter()
  const km = locale === 'km'
  const l = (en: string, kh: string) => km ? kh : en
  const form = useForm<Fields>({ defaultValues: {
    address: { recipientName: '', recipientPhone: '', provinceId: '', districtId: '', communeId: '', addressLine: '' },
    method: 'COD', currency: 'USD', coupon: '',
  } })
  const province = form.watch('address.provinceId')
  const district = form.watch('address.districtId')
  const phone = form.watch('address.recipientPhone')
  const provinces = useLocations('', true)
  const districts = useLocations(province, Boolean(province))
  const communes = useLocations(district, Boolean(district))
  const [challenge, setChallenge] = useState('')
  const [code, setCode] = useState('')
  const [verifiedPhone, setVerifiedPhone] = useState('')
  const [sentPhone, setSentPhone] = useState('')
  const [remaining, setRemaining] = useState(0)
  const [resendAt, setResendAt] = useState(0)
  const [otpError, setOtpError] = useState('')
  const [sending, setSending] = useState(false)
  const [verifying, setVerifying] = useState(false)
  const currentChallenge = sentPhone === normalizePhone(phone) ? challenge : ''
  const [error, setError] = useState('')
  const [busy, setBusy] = useState(false)
  const [pricing, setPricing] = useState<{ signature: string; totals: Schemas['OrderTotals'] }>()
  const attempt = useRef<{ signature: string; key: string }>(null)
  const active = useRef(false)
  const inputs = form.watch()
  const signature = JSON.stringify(inputs)
  const displayed = pricing?.signature === signature ? pricing.totals : undefined

  const phoneVerified = displayed?.phoneVerified === true || (!!verifiedPhone && verifiedPhone === normalizePhone(phone))

  useEffect(() => {
    if (!resendAt) return
    const timer = setInterval(() => setRemaining(Math.max(0, Math.ceil((resendAt - Date.now()) / 1000))), 250)
    return () => clearInterval(timer)
  }, [resendAt])

  async function run(task: () => Promise<void>) {
    if (active.current) return
    active.current = true
    setBusy(true)
    setError('')
    try { await task() }
    catch { setError(l('Something went wrong. Try again.', 'មានបញ្ហា។ សូមព្យាយាមម្តងទៀត។')) }
    finally { active.current = false; setBusy(false) }
  }

  function submit(mode: 'quote' | 'place') {
    void form.handleSubmit(values => run(async () => {
      const checked = checkoutSchema.safeParse(values)
      if (!checked.success) {
        setError(l('Check the delivery address and phone number.', 'សូមពិនិត្យអាសយដ្ឋាន និងលេខទូរស័ព្ទ។'))
        return
      }
      const { method, ...quote } = checked.data
      if (mode === 'quote') {
        const result = await quoteOrder(quote)
        if (result.ok) setPricing({ signature, totals: result.totals })
        else setError(formError(result, locale))
        return
      }
      if (!displayed || !phoneVerified) return
      if (attempt.current?.signature !== signature) attempt.current = { signature, key: crypto.randomUUID() }
      const result = await placeOrder(quote, method, attempt.current.key)
      if (result.ok) router.push(`/${locale}/orders/${result.id}${result.method === 'KHQR' ? '/payment' : ''}`)
      else {
        if ('code' in result && result.code === 'PHONE_PROOF_REQUIRED') {
          setVerifiedPhone(''); setChallenge(''); setRemaining(0)
          setPricing({ signature, totals: { ...displayed, phoneVerified: false } })
        }
        setError(formError(result, locale))
      }
    }))()
  }

  const locationFields = [
    { key: 'provinceId', label: l('Province', 'ខេត្ត'), data: provinces, enabled: true, reset: () => { form.setValue('address.districtId', ''); form.setValue('address.communeId', '') } },
    { key: 'districtId', label: l('District', 'ស្រុក'), data: districts, enabled: !!province, reset: () => form.setValue('address.communeId', '') },
    { key: 'communeId', label: l('Commune', 'ឃុំ'), data: communes, enabled: !!district, reset: () => {} },
  ] as const

  return <form className="stack" onSubmit={event => { event.preventDefault(); submit(displayed ? 'place' : 'quote') }}>
    <fieldset className="panel stack" disabled={busy}>
      <legend>{l('Delivery address', 'អាសយដ្ឋានដឹកជញ្ជូន')}</legend>
      {addresses.length > 0 && <label>{l('Saved address', 'អាសយដ្ឋានដែលបានរក្សាទុក')}<select onChange={event => {
        const saved = addresses.find(item => item.id === event.target.value)
        if (saved) form.setValue('address', {
          recipientName: saved.recipientName, recipientPhone: saved.recipientPhone, addressLine: saved.addressLine,
          provinceId: saved.province.id, districtId: saved.district.id, communeId: saved.commune.id,
        })
      }}><option value="">{l('Enter an address', 'បញ្ចូលអាសយដ្ឋាន')}</option>
        {addresses.map(item => <option key={item.id} value={item.id}>{item.addressLine}</option>)}
      </select></label>}
      <label>{l('Recipient name', 'ឈ្មោះអ្នកទទួល')}<input autoComplete="name" {...form.register('address.recipientName')} /></label>
      <label>{l('Phone', 'ទូរស័ព្ទ')}<input type="tel" autoComplete="tel" {...form.register('address.recipientPhone', { onChange: () => {
        setChallenge(''); setCode(''); setVerifiedPhone(''); setOtpError(''); setResendAt(0); setRemaining(0)
      } })} /></label>
      <div className="row">
        <button type="button" disabled={phoneVerified || (!!currentChallenge && remaining > 0)} onClick={() => void run(async () => {
          setOtpError('')
          const normalized = normalizePhone(phone)
          if (!normalized) { setOtpError(formError({ status: 400, code: 'INVALID_PHONE' }, locale)); return }
          setSending(true)
          try {
            const result = await requestPhone(normalized)
            if (result.ok) {
              setChallenge(result.challenge); setCode(''); setSentPhone(normalized)
              setRemaining(30); setResendAt(Date.now() + 30_000)
            } else setOtpError(formError(result.status === 400 && !result.code ? { ...result, code: 'INVALID_PHONE' } : result, locale))
          } catch { setOtpError(formError({ status: 503 }, locale)) }
          finally { setSending(false) }
        })}>{sending ? l('Sending…', 'កំពុងផ្ញើ…') : currentChallenge && remaining > 0
          ? l(`Resend in ${remaining}s`, `ផ្ញើម្តងទៀតក្នុង ${remaining} វិនាទី`)
          : otpError && !currentChallenge ? l('Retry sending code', 'ព្យាយាមផ្ញើលេខកូដម្តងទៀត')
            : currentChallenge ? l('Resend code', 'ផ្ញើលេខកូដម្តងទៀត') : l('Send code', 'ផ្ញើលេខកូដ')}</button>
        {phoneVerified && <span role="status">{l('Phone verified', 'បានផ្ទៀងផ្ទាត់លេខទូរស័ព្ទ')}</span>}
      </div>
      {otpError && <p role="alert">{otpError}</p>}
      {currentChallenge && !phoneVerified && <div className="stack">
        <p role="status">{l('Code sent to', 'បានផ្ញើលេខកូដទៅ')} •••• {sentPhone.slice(-4)}</p>
        <div className="row items-end">
        <label>{l('Verification code', 'លេខកូដផ្ទៀងផ្ទាត់')}<input inputMode="numeric" autoComplete="one-time-code" value={code} onChange={event => setCode(event.target.value)} /></label>
        <button type="button" onClick={() => void run(async () => {
          setOtpError('')
          setVerifying(true)
          try {
            const result = await verifyPhone(currentChallenge, code.trim())
            if (result.ok) setVerifiedPhone(normalizePhone(phone) ?? '')
            else setOtpError(formError(result.status === 400 && !result.code ? { ...result, code: 'INVALID_CHALLENGE' } : result, locale))
          } catch { setOtpError(formError({ status: 503 }, locale)) }
          finally { setVerifying(false) }
        })}>{verifying ? l('Verifying…', 'កំពុងផ្ទៀងផ្ទាត់…') : l('Verify', 'ផ្ទៀងផ្ទាត់')}</button>
        </div>
      </div>}
      {locationFields.map(({ key, label, data, enabled, reset }) => <label key={key}>{label}
        <select disabled={!enabled || data.isPending} {...form.register(`address.${key}`, { onChange: reset })}>
          <option value="">{data.isFetching ? l('Loading…', 'កំពុងផ្ទុក…') : l('Select', 'ជ្រើសរើស')}</option>
          {data.data?.map(item => <option key={item.id} value={item.id}>{km ? item.nameKm : item.nameEn}</option>)}
        </select>
        {data.isError && <span role="alert">{l('Locations unavailable.', 'មិនអាចផ្ទុកទីតាំងបាន។')}</span>}
      </label>)}
      <label>{l('Street address', 'អាសយដ្ឋានផ្លូវ')}<input autoComplete="street-address" {...form.register('address.addressLine')} /></label>
    </fieldset>
    <fieldset className="panel stack" disabled={busy}>
      <legend>{l('Payment', 'ការទូទាត់')}</legend>
      <label>{l('Coupon', 'ប័ណ្ណបញ្ចុះតម្លៃ')}<input {...form.register('coupon')} /></label>
      <label>{l('Currency', 'រូបិយប័ណ្ណ')}<select {...form.register('currency')}><option>USD</option><option>KHR</option></select></label>
      <label>{l('Payment method', 'វិធីទូទាត់')}<select {...form.register('method')}><option value="COD">{l('Cash on delivery', 'បង់ប្រាក់ពេលទទួលទំនិញ')}</option><option value="KHQR">Bakong KHQR</option></select></label>
      {displayed && <dl className="stack">
        <div className="row"><dt>{l('Subtotal', 'តម្លៃទំនិញ')}</dt><dd><Price amount={displayed.subtotalUsd} locale={locale} /></dd></div>
        <div className="row"><dt>{l('Delivery', 'ថ្លៃដឹកជញ្ជូន')}</dt><dd><Price amount={displayed.deliveryUsd} locale={locale} /></dd></div>
        <div className="row"><dt>{l('Discount', 'បញ្ចុះតម្លៃ')}</dt><dd><Price amount={displayed.discountUsd} locale={locale} /></dd></div>
        <div className="row"><dt>{l('Payable', 'ត្រូវបង់')}</dt><dd><Price amount={displayed.payable} currency={displayed.currency} locale={locale} /></dd></div>
        {displayed.currency === 'KHR' && <div className="row"><dt>{l('Order total in USD', 'តម្លៃសរុបជាដុល្លារ')}</dt>
          <dd><Price amount={displayed.totalUsd} locale={locale} /></dd></div>}
      </dl>}
      {error && <p role="alert">{error}</p>}
      {displayed ? <button className="primary" disabled={!phoneVerified}>{l('Place order', 'បញ្ជាទិញ')}</button>
        : <button className="primary">{l('Get totals', 'មើលតម្លៃសរុប')}</button>}
    </fieldset>
  </form>
}
