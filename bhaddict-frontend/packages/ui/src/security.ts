import { NextRequest, NextResponse } from 'next/server'

export function sameOriginPost(request: Request) {
  const origin = request.headers.get('origin')
  // Next's internal request URL can use a different hostname than the browser.
  const host = request.headers.get('x-forwarded-host') ?? request.headers.get('host')
  const scheme = request.headers.get('x-forwarded-proto') ?? new URL(request.url).protocol.slice(0, -1)
  return Boolean(origin && host && origin === `${scheme}://${host}` && request.headers.get('sec-fetch-site') !== 'cross-site')
}

export function privateJson(data: unknown, status = 200) {
  return Response.json(data, { status, headers: { 'Cache-Control': 'no-store' } })
}

export function unsupportedLocale(request: NextRequest) {
  const path = request.nextUrl.pathname
  const [, locale] = path.split('/')
  const asset = path === '/favicon.ico' || path === '/sitemap.xml' || /^\/products\/[^/]+\.(?:png|webp)$/.test(path)
  return locale && !asset && !['en', 'km', 'api'].includes(locale)
    ? new NextResponse('Not found', { status: 404 })
    : undefined
}

export function securePage(request: NextRequest) {
  const nonce = btoa(crypto.randomUUID())
  const development = process.env.NODE_ENV === 'development'
  const policy = [
    "default-src 'self'",
    `script-src 'self' 'nonce-${nonce}' 'strict-dynamic'${development ? " 'unsafe-eval'" : ''}`,
    `style-src 'self' 'nonce-${nonce}'`,
    "img-src 'self' data:", "font-src 'self'", "connect-src 'self'",
    "object-src 'none'", "base-uri 'self'", "form-action 'self'", "frame-ancestors 'none'",
  ].join('; ')
  const requestHeaders = new Headers(request.headers)
  requestHeaders.set('Content-Security-Policy', policy)
  requestHeaders.set('x-bhaddict-nonce', nonce)
  const result = NextResponse.next({ request: { headers: requestHeaders } })
  result.headers.set('Content-Security-Policy', policy)
  result.headers.set('X-Content-Type-Options', 'nosniff')
  result.headers.set('X-Frame-Options', 'DENY')
  result.headers.set('Referrer-Policy', 'strict-origin-when-cross-origin')
  return result
}
