'use client'

import { formError, type Schemas } from '@bhaddict/api-client'
import { Price } from '@bhaddict/ui'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import QRCode from 'qrcode'
import { useEffect, useRef, useState } from 'react'
import { paymentMessage } from '../../../../../lib/payment-message'
import { renewPayment } from '../../../../payment-actions'

type Payment = Schemas['PaymentView']
const pollingStates = new Set<Payment['state']>(['PENDING', 'FINAL_CHECK', 'REVIEW_REQUIRED'])

function QRImage({ value, label }: { value: string; label: string }) {
  const canvas = useRef<HTMLCanvasElement>(null)
  const [failed, setFailed] = useState(false)
  useEffect(() => {
    if (canvas.current) void QRCode.toCanvas(canvas.current, value, { width: 240, margin: 4 }).catch(() => setFailed(true))
  }, [value])
  return failed ? <p role="alert">{label}</p> : <canvas ref={canvas} role="img" aria-label={label} width={240} height={240} />
}

export function PaymentStatus({ id, locale }: { id: string; locale: string }) {
  const l = (en: string, km: string) => locale === 'km' ? km : en
  const queryClient = useQueryClient()
  const queryKey = ['payment', id]
  const [now, setNow] = useState(Date.now)
  useEffect(() => {
    const timer = setInterval(() => setNow(Date.now()), 1000)
    return () => clearInterval(timer)
  }, [])
  const renewal = useMutation({
    mutationFn: async () => {
      const result = await renewPayment(id)
      if (!result.ok) throw new Error(formError(result, locale))
      return result.data
    },
    onMutate: async () => { await queryClient.cancelQueries({ queryKey }) },
    onSuccess: data => { queryClient.setQueryData(queryKey, data) },
  })
  const payment = useQuery({
    queryKey,
    queryFn: async ({ signal }): Promise<Payment> => {
      const response = await fetch(`/api/orders/${id}/payment`, { cache: 'no-store', signal })
      if (!response.ok) throw new Error(String(response.status))
      return response.json()
    },
    enabled: !renewal.isPending,
    staleTime: 4000,
    refetchInterval: query => !query.state.data || pollingStates.has(query.state.data.state) ? 5000 : false,
    retry: false,
  })
  const data = payment.data
  const expires = data?.expiresAt ? Date.parse(data.expiresAt) : null
  const seconds = expires === null ? null : Math.max(0, Math.ceil((expires - now) / 1000))
  const canRenew = data?.method === 'KHQR' && (data.state === 'EXPIRED' || (data.state === 'PENDING' && seconds === 0))
  return <section className="panel stack justify-items-start">
    {payment.isPending && !data && <p role="status">{l('Checking payment…', 'កំពុងពិនិត្យការទូទាត់…')}</p>}
    {payment.isError && <><p role="alert">{l('Could not check payment status.', 'មិនអាចពិនិត្យស្ថានភាពទូទាត់បាន។')}</p>
      <button disabled={payment.isFetching} onClick={() => void payment.refetch()}>{l('Try status check again', 'ពិនិត្យម្តងទៀត')}</button></>}
    {data && <>
      <Price amount={data.amount} currency={data.currency} locale={locale} />
      <p role="status">{paymentMessage(data.state, locale)}</p>
      {data.state === 'PENDING' && data.qr && seconds !== 0 && <QRImage key={data.qr} value={data.qr} label={l('Scan Bakong KHQR', 'ស្កេន Bakong KHQR')} />}
      {data.state === 'PENDING' && seconds !== null && <p>{l('Time remaining', 'ពេលវេលានៅសល់')} {Math.floor(seconds / 60)}:{String(seconds % 60).padStart(2, '0')}</p>}
      {canRenew && <button className="primary" disabled={renewal.isPending}
        onClick={() => renewal.mutate()}>{l('Get new QR', 'ទទួលលេខកូដ QR ថ្មី')}</button>}
      {renewal.isError && <p role="alert">{renewal.error.message}</p>}
    </>}
  </section>
}
