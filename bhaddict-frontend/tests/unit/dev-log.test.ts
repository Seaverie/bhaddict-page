import { afterEach, expect, test, vi } from 'vitest'
import { backendFailures, createApiClient } from '@bhaddict/api-client'

afterEach(() => { vi.restoreAllMocks(); vi.unstubAllEnvs() })

test('terminal and debug panel omit credential echoes and mask phone and email', async () => {
  vi.stubEnv('NODE_ENV', 'development')
  vi.stubEnv('BHADDICT_DEV_API_LOG', '1')
  const output = vi.spyOn(console, 'info').mockImplementation(() => {})
  const password = 'fixture-password-sample'
  const otp = '716905'
  const token = 'fixture-auth-sample'
  const guest = 'fixture-guest-sample'
  const phone = '+85512345678'
  const email = 'fixture@example.test'
  const requestId = 'd0000000-0000-4000-8000-000000000001'
  const api = createApiClient({ baseUrl: 'http://localhost', fetcher: async () => Response.json({
    code: 'INVALID_CHALLENGE', requestId, message: `Rejected ${password} ${otp} ${token} ${guest} ${phone} ${email}`,
    nested: { password, otp, accessToken: token, 'X-Guest-Order': guest },
  }, { status: 400 }) })
  await expect(api.request('verifyPhone', { body: { challengeId: requestId, code: otp, guestSession: guest } }, {
    headers: { Authorization: `Bearer ${token}`, Cookie: `password=${password}` },
  })).rejects.toMatchObject({ code: 'INVALID_CHALLENGE' })
  const [line] = output.mock.calls[0]
  expect(output).toHaveBeenCalledTimes(1)
  expect(backendFailures().at(-1)).toBe(line)
  expect(line).toContain('POST /api/v1/auth/otp/verify 400')
  expect(line).toContain(requestId)
  expect(line).toContain('f***@example.test')
  expect(line).toContain('***678')
  for (const secret of [password, otp, token, guest, phone, email]) expect(String(line).includes(secret)).toBe(false)
})

test('production emits nothing even with the logging flag set', async () => {
  vi.stubEnv('NODE_ENV', 'production')
  vi.stubEnv('BHADDICT_DEV_API_LOG', '1')
  const output = vi.spyOn(console, 'info').mockImplementation(() => {})
  const api = createApiClient({ baseUrl: 'http://localhost', fetcher: async () => Response.json([]) })
  await api.request('locations', {})
  expect(output).not.toHaveBeenCalled()
  expect(backendFailures()).toEqual([])
})
