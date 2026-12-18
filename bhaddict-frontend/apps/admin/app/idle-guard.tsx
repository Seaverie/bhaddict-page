'use client'

import { useRouter } from 'next/navigation'
import { useEffect, useRef } from 'react'
import { extendStaffSession, staffLogout } from './session-actions'

export function IdleGuard({ locale }: { locale: string }) {
  const router = useRouter()
  const last = useRef(0)
  async function logout() {
    await staffLogout()
    router.replace(`/${locale}/sign-in`)
    router.refresh()
  }
  useEffect(() => {
    let deadline: ReturnType<typeof setTimeout>
    function activity() {
      clearTimeout(deadline)
      deadline = setTimeout(() => void logout(), 15 * 60_000)
      if (Date.now() - last.current > 60_000) {
        last.current = Date.now()
        void extendStaffSession()
      }
    }
    for (const event of ['pointerdown', 'keydown']) window.addEventListener(event, activity)
    activity()
    return () => {
      clearTimeout(deadline)
      for (const event of ['pointerdown', 'keydown']) window.removeEventListener(event, activity)
    }
  }, [locale, router])
  return <button onClick={() => void logout()}>{locale === 'km' ? 'ចាកចេញ' : 'Sign out'}</button>
}
