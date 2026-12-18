'use client'

import { useRouter } from 'next/navigation'
import { useState, useTransition } from 'react'
import { saveProfile, signOut } from '../../account-actions'
import { formError } from '@bhaddict/api-client'

export function ProfileForm({ profile, locale }: { profile: { displayName: string; language: string; phoneEnding?: string }; locale: string }) {
  const router = useRouter()
  const [pending, start] = useTransition()
  const [status, setStatus] = useState<{ text: string; ok: boolean }>()
  const l = (en: string, km: string) => locale === 'km' ? km : en
  return <form className="panel stack" onSubmit={event => {
    event.preventDefault()
    const body = new FormData(event.currentTarget)
    start(async () => {
      const result = await saveProfile(String(body.get('name')), String(body.get('language')))
      setStatus({ ok: result.ok, text: result.ok ? l('Saved', 'បានរក្សាទុក') : formError(result, locale) })
    })
  }}>
    <label>{l('Display name', 'ឈ្មោះបង្ហាញ')}<input name="name" defaultValue={profile.displayName} maxLength={120} /></label>
    <label>{l('Language', 'ភាសា')}<select name="language" defaultValue={profile.language}><option value="en">English</option><option value="km">ខ្មែរ</option></select></label>
    {profile.phoneEnding && <p>{l('Verified phone', 'ទូរស័ព្ទដែលបានផ្ទៀងផ្ទាត់')} •••• {profile.phoneEnding}</p>}
    <div className="row"><button className="primary" disabled={pending}>{l('Save', 'រក្សាទុក')}</button>
      <button type="button" disabled={pending} onClick={() => start(async () => {
        await signOut()
        router.replace(`/${locale}/login`)
        router.refresh()
      })}>{l('Sign out', 'ចាកចេញ')}</button></div>
    {status && <p role={status.ok ? 'status' : 'alert'}>{status.text}</p>}
  </form>
}
