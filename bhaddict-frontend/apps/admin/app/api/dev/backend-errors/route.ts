import { backendFailures, devLoggingEnabled } from '@bhaddict/api-client'

export function GET(request: Request) {
  const host = request.headers.get('host') ?? ''
  if (!devLoggingEnabled() || !/^(?:localhost|127\.0\.0\.1|\[::1\])(?::\d+)?$/i.test(host)
    || request.headers.get('sec-fetch-site') === 'cross-site') return new Response(null, { status: 404 })
  return Response.json(backendFailures(), { headers: { 'Cache-Control': 'no-store' } })
}
