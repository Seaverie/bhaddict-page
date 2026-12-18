import assert from 'node:assert/strict'
import { randomUUID } from 'node:crypto'
import { createServer } from 'node:http'
import { createRequire } from 'node:module'
import { resolve } from 'node:path'

const app = process.argv[2]
assert.ok(app === 'admin' || app === 'storefront', 'Choose admin or storefront')
const port = app === 'admin' ? 3311 : 3310
const origin = `http://localhost:${port}`
const password = `Fixture-${randomUUID()}`
const email = `fixture-${randomUUID()}@example.test`
let handled = false
const backend = createServer(async (request, response) => {
  let raw = ''
  let message = 'Sign-in rejected'
  for await (const chunk of request) raw += chunk
  if (request.url === '/api/v1/auth/login') {
    const input = JSON.parse(raw)
    handled = input.email === email && input.password === password
    message = `Rejected credentials: ${input.email} ${input.password}`
  }
  response.writeHead(401, { 'Content-Type': 'application/json' }).end(JSON.stringify({ code: 'INVALID_CREDENTIALS', message }))
})
await new Promise(resolve => backend.listen(0, '127.0.0.1', resolve))
process.env.BHADDICT_API_ORIGIN = `http://127.0.0.1:${backend.address().port}`
process.env.TURBOPACK = '1'
process.env.__NEXT_DEV_SERVER = '1'
process.env.NEXT_TELEMETRY_DISABLED = '1'
process.env.BHADDICT_DEV_SECURITY_TEST = '1'
process.env.BHADDICT_DEV_API_LOG = '1'
const require = createRequire(import.meta.url)
const dir = resolve('apps', app)
process.chdir(dir)
const { startServer } = require('next/dist/server/lib/start-server')
const stdout = process.stdout.write.bind(process.stdout)
const stderr = process.stderr.write.bind(process.stderr)
let output = ''
await startServer({ dir, port, hostname: 'localhost', isDev: true })
// Capture both Next's request logs and any application log written during the request.
process.stdout.write = process.stderr.write = chunk => { output += String(chunk); return true }

try {
  const path = app === 'admin' ? '/api/sign-in' : '/api/account'
  const body = app === 'admin' ? { email, password } : ['signIn', { email, password }, false]
  const request = async requestOrigin => fetch(origin + path, {
    method: 'POST',
    headers: { Origin: requestOrigin, 'Content-Type': 'application/json' },
    body: JSON.stringify(body),
  })
  assert.equal((await request('http://example.test')).status, 403)
  assert.equal(handled, false)
  const response = await request(origin)
  assert.equal(response.status, 200)
  assert.equal((await response.json()).ok, false)
  assert.equal(handled, true, 'The credential reached the fixture backend')
  const diagnostics = await fetch(origin + '/api/dev/backend-errors')
  assert.equal(diagnostics.status, 200)
  const trace = await diagnostics.text()
  assert.ok(trace.includes('INVALID_CREDENTIALS'), 'The failed request appeared in the diagnostics')
  assert.ok(!trace.includes(password) && !trace.includes(email), 'The debug panel exposed fixture credentials')
  assert.equal((await fetch(origin + '/favicon.ico')).status, 200)
  assert.equal((await fetch(origin + '/not-a-locale/products')).status, 404)
  assert.ok(!output.includes(password), 'The Next.js server logged the fixture password')
  assert.ok(!output.includes(email), 'The Next.js server logged the fixture email')
  stdout(`${app}: dev log, origin, favicon, and locale checks passed\n`, () => process.exit(0))
} catch (error) {
  // The captured logs may contain credentials if this regression recurs.
  stderr(`${app}: ${error instanceof Error ? error.message : 'Dev security check failed'}\n`, () => process.exit(1))
}
