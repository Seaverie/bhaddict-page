'use client'

import { useEffect, useState } from 'react'

export function BackendDebug() {
  const [open, setOpen] = useState(false)
  const [lines, setLines] = useState<string[]>([])
  useEffect(() => {
    if (!open) return
    const controller = new AbortController()
    async function refresh() {
      try {
        const response = await fetch('/api/dev/backend-errors', { cache: 'no-store', signal: controller.signal })
        if (response.ok) setLines(await response.json() as string[])
      } catch { /* Diagnostics must not interrupt the app. */ }
    }
    void refresh()
    const interval = setInterval(() => void refresh(), 2000)
    return () => { clearInterval(interval); controller.abort() }
  }, [open])
  return <details className="panel shell" onToggle={event => setOpen(event.currentTarget.open)}>
    <summary>Backend errors (development)</summary>
    {lines.length ? <pre className="whitespace-pre-wrap break-all">{lines.join('\n')}</pre> : <p>No failed requests recorded.</p>}
  </details>
}
