const hidden = '[redacted]'
const sensitive = /password|passcode|otp|token|cookie|authorization|guest.?order|guest.?cart|guest.?session|secret|proof|credential|bearer/i
const failureBuffer = globalThis as typeof globalThis & { __bhaddictFailures?: string[] }

export function devLoggingEnabled() {
  return process.env.NODE_ENV === 'development' && process.env.BHADDICT_DEV_API_LOG === '1'
}

function collectSecrets(body: unknown, output: string[], depth = 0) {
  if (!body || typeof body !== 'object' || depth > 6) return
  for (const [key, value] of Object.entries(body)) {
    if ((sensitive.test(key) || key === 'code') && typeof value === 'string' && value) output.push(value)
    else collectSecrets(value, output, depth + 1)
  }
}

type LogEntry = {
  method: string; path: string; status: number | 'NETWORK_ERROR'; duration: number
  headers: Headers; requestBody?: unknown; responseBody?: unknown
}

export function formatBackendLog(entry: LogEntry, now = new Date()) {
  const secrets: string[] = []
  collectSecrets(entry.requestBody, secrets)
  for (const [key, value] of entry.headers) {
    if (sensitive.test(key) || key === 'idempotency-key') {
      secrets.push(value, ...value.split(/[\s;=]+/).filter(part => part.length >= 8))
    }
  }
  const scrub = (text: string) => {
    for (const secret of [...new Set(secrets)].sort((a, b) => b.length - a.length)) {
      text = text.replaceAll(secret, hidden)
      try { text = text.replaceAll(encodeURIComponent(secret), hidden) } catch { /* An unpaired Unicode surrogate has no URI encoding. */ }
    }
    return text
      .replace(/\b[A-Z0-9.!#$%&'*+/=?^_`{|}~-]+@([A-Z0-9.-]+\.[A-Z]{2,})\b/gi, (email, domain: string) => `${email[0]}***@${domain}`)
      .replace(/(?<![\w-])\+?\d[\d ().-]{6,}\d(?![\w-])/g, phone => `***${phone.replace(/\D/g, '').slice(-3)}`)
      .replace(/\b\d{6}\b/g, hidden)
      .replace(/\b(?:Bearer\s+[^\s,;]+|eyJ[\w.-]+|[A-Za-z0-9_-]{32,})\b/gi, hidden)
      .replace(/(password|passcode|otp|token|cookie|authorization|x-guest-order|secret)(\s*[:=]\s*)[^\s,;]+/gi, `$1$2${hidden}`)
      // Strip control characters so submitted text cannot forge log lines.
      .replace(/\p{Cc}/gu, ' ')
  }
  function redact(value: unknown, key = '', depth = 0): unknown {
    if (sensitive.test(key) || depth > 6) return hidden
    if (typeof value === 'string') {
      if (key === 'code') return /^[A-Z][A-Z_]{2,60}$/.test(value) ? scrub(value) : hidden
      if (key === 'requestId' && /^[\da-f]{8}(?:-[\da-f]{4}){3}-[\da-f]{12}$/i.test(value)) return secrets.includes(value) ? hidden : value
      if (/email|phone|^message$|^detail$|^title$|^field$/i.test(key)) return scrub(value.slice(0, 500))
      return hidden
    }
    if (Array.isArray(value)) return value.slice(0, 15).map(item => redact(item, key, depth + 1))
    if (value && typeof value === 'object') {
      return Object.fromEntries(Object.entries(value).slice(0, 30).map(([name, item]) =>
        [/^[a-zA-Z][a-zA-Z0-9_-]{0,50}$/.test(name) ? scrub(name) : hidden, redact(item, name, depth + 1)]))
    }
    if (typeof value === 'number' && /phone/i.test(key)) return `***${String(value).slice(-3)}`
    return typeof value === 'number' && /code/i.test(key) ? hidden : value
  }
  const path = entry.path.split(/[?#]/, 1)[0]
  const safePath = path.split('/').map(segment => {
    if (/^[\da-f]{8}(?:-[\da-f]{4}){3}-[\da-f]{12}$/i.test(segment) && !secrets.includes(segment)) return segment
    try { return scrub(decodeURIComponent(segment)) } catch { return hidden }
  }).join('/')
  const prefix = `[backend] ${now.toISOString()} ${entry.method} ${safePath} ${entry.status} ${Math.round(entry.duration)}ms`
  if (typeof entry.status === 'number' && entry.status < 400) return prefix
  const body = redact(entry.responseBody ?? null) as { code?: unknown; message?: unknown; requestId?: unknown } | null
  return `${prefix} code=${body?.code ?? '—'} message=${JSON.stringify(body?.message ?? '—')} requestId=${body?.requestId ?? '—'} body=${JSON.stringify(body)}`
}

export function recordBackendCall(entry: LogEntry) {
  let line: string
  try { line = formatBackendLog(entry) }
  catch { return }
  console.info(line)
  if (entry.status === 'NETWORK_ERROR' || entry.status >= 400) {
    const entries = failureBuffer.__bhaddictFailures ??= []
    entries.push(line)
    if (entries.length > 25) entries.shift()
  }
}

export function backendFailures() {
  return devLoggingEnabled() ? (failureBuffer.__bhaddictFailures ?? []).slice() : []
}
